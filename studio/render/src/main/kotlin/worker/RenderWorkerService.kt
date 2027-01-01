package studio.bloodshot.render.worker

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import android.system.OsConstants
import org.json.JSONObject
import studio.bloodshot.engine.EngineHome
import studio.bloodshot.engine.Native
import studio.bloodshot.engine.descendants
import studio.bloodshot.render.IRenderEvents
import studio.bloodshot.render.IRenderWorker
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Draws films in a process of its own. It only reads the film's folder, writes below its renders folder, and never uses the network. */
abstract class RenderWorkerService : Service() {
    private class Failure(val code: String, message: String) : Exception(message)
    private data class Loaded(val dir: File, val file: File, val events: IRenderEvents)

    private val home by lazy { EngineHome(this, javaClass.simpleName) }
    private val work = Executors.newSingleThreadExecutor()
    private val waiting = AtomicInteger()
    private val socket = "bloodshot.${Process.myPid()}"
    private val gate = Object()
    private var serving = false
    @Volatile private var loaded: Loaded? = null
    @Volatile private var paused = false
    @Volatile private var turn = 0          // goes up with every cancel; work from an earlier turn is dropped
    @Volatile private var endWhenIdle = false

    override fun onBind(intent: Intent?) = object : IRenderWorker.Stub() {
        override fun prepare(projectDir: String, revision: String, config: Bundle, events: IRenderEvents) = answer { load(projectDir, revision, config, events) }

        override fun still(frame: Int, width: Int, height: Int, picture: ParcelFileDescriptor) = queue(-1, { runCatching { picture.close() } }) { film, mine ->
            val png = File(home.tmp, "still.png")
            run(film, mine, null, "still", film.file.name, "--at", "f$frame", "-o", png.path)
            ParcelFileDescriptor.AutoCloseOutputStream(picture).use { o ->
                if (width <= 0 || height <= 0) png.inputStream().use { it.copyTo(o) } else shrink(png, width, height).compress(Bitmap.CompressFormat.PNG, 100, o)
            }
            png.delete()
            film.events.done(-1, "", 1)
        }

        override fun segment(jobId: String, index: Int, from: Int, to: Int, spec: Bundle) = queue(index) { film, mine ->
            if (!SAFE.matches(jobId) || index < 0) throw Failure("engine", "bad job")
            val codec = spec.getString("codec") ?: "h264"
            val (encoder, end) = when (codec) { "h264", "hevc" -> "${codec}_mediacodec" to "mp4"; "prores" -> codec to "mov"; else -> throw Failure("encoder", "unknown codec $codec") }
            val out = File(film.dir, "renders/$jobId/$index.$end").apply { parentFile!!.mkdirs() }
            val more = ArrayList<String>()
            if (codec != "prores") { more += listOf("--keyframes", "${spec.getInt("keyframes", 48)}"); spec.getFloat("videoMbps").let { if (it > 0) more += listOf("--video-mbps", "$it") } }
            // The engine writes under another name and renames the finished file.
            val r = run(film, mine, to - from, "render", film.file.name, "--from", "f$from", "--to", "f$to", "--codec", encoder, "--no-audio", "--hash", "-o", out.path, *more.toTypedArray())
            film.events.done(index, r.optString("sha256"), r.optInt("frames"))
        }

        override fun pause() { synchronized(gate) { paused = true }; signal(OsConstants.SIGSTOP) }
        override fun resume() { synchronized(gate) { paused = false; gate.notifyAll() }; signal(OsConstants.SIGCONT) }
        override fun cancel() { synchronized(gate) { turn++; paused = false; gate.notifyAll() }; signal(OsConstants.SIGKILL) }
        override fun trim(level: Int) { if (level > 0) { endWhenIdle = true; if (waiting.get() == 0) end() } }
    }

    // The engine keeps its graphics memory until its process ends. Android starts the worker again when it's next needed.
    private fun end() = Process.killProcess(Process.myPid())

    private fun answer(f: () -> Unit) = Bundle().apply {
        try { f(); putBoolean("ok", true); putStringArray("codecs", arrayOf("h264", "hevc", "prores")) }
        catch (e: Failure) { putBoolean("ok", false); putString("code", e.code); putString("detail", e.message) }
    }

    @Synchronized
    private fun load(projectDir: String, revision: String, config: Bundle, events: IRenderEvents) {
        val dir = File(projectDir).canonicalFile
        if (!dir.path.startsWith(filesDir.canonicalPath + "/") || !SAFE.matches(revision)) throw Failure("engine", "not a film's folder")
        if (config.getString("path", "gpu") != "gpu") throw Failure("engine", "this engine draws on the GPU only")
        val file = File(dir, "revision-$revision.json")
        if (!file.exists()) throw Failure("engine", "this revision wasn't saved for drawing")
        for ((k, v) in home.env("librender_client.so") + mapOf("BLOODSHOT_RENDER_SOCKET" to socket)) Native.setenv(k, v)
        home.beside(dir)
        if (!serving) serving = Native.serve(socket)
        if (!serving) throw Failure("engine", "the renderer didn't start")
        loaded = Loaded(dir, file, events)
    }

    private fun queue(index: Int, always: () -> Unit = {}, f: (Loaded, Int) -> Unit) {
        val film = loaded; val mine = turn
        if (film == null) { always(); return }
        waiting.incrementAndGet()
        work.execute {
            try { if (mine != turn) throw Failure("cancelled", "cancelled"); f(film, mine) }
            catch (e: Throwable) {
                val x = e as? Failure ?: Failure("engine", e.toString())
                runCatching { film.events.failed(index, if (mine != turn) "cancelled" else x.code, x.message.orEmpty().take(1500)) }
            }
            always()
            if (waiting.decrementAndGet() == 0 && endWhenIdle) end()
        }
    }

    /** Runs the engine in this process and watches it, so that pause and cancel also reach an FFmpeg that starts later. */
    private fun run(film: Loaded, mine: Int, frames: Int?, vararg args: String): JSONObject {
        synchronized(gate) { while (paused) gate.wait() }
        if (mine != turn) throw Failure("cancelled", "cancelled")
        Native.setenv("BLOODSHOT_CWD", film.dir.path)
        val log = File(home.tmp, "log.txt").apply { delete() }
        var code = -1
        // The timeline tool holds its progress back until the end, so it is read from the renderer's own messages.
        val drawn = File(home.tmp, "drawn.txt").apply { delete() }
        Native.setenv("BLOODSHOT_RENDER_LOG", drawn.path)
        // Without --replace the engine publishes with a hard link, which Android forbids for apps.
        val t = thread { code = Native.run(0, arrayOf(*args, "--engine", "vulkan", "--replace"), log.path) }
        val t0 = System.nanoTime(); var told = 0
        while (t.isAlive) {
            t.join(150)
            if (mine != turn) signal(OsConstants.SIGKILL) else if (paused) signal(OsConstants.SIGSTOP)
            if (frames != null) {
                val n = runCatching { FRAME.findAll(drawn.readText()).lastOrNull()?.groupValues?.get(1)?.toInt() }.getOrNull() ?: 0
                if (n > told) { told = n; film.events.progress(n, n * 1e9f / (System.nanoTime() - t0)) }
            }
        }
        val r = lines(log).lastOrNull { it.has("ok") }
        if (mine != turn) throw Failure("cancelled", "cancelled")
        if (code != 0 || r?.optBoolean("ok") != true) {
            val why = r?.let { "${it.optString("code")}: ${it.optString("message")}" } ?: runCatching { log.readText().takeLast(1000) }.getOrDefault("")
            throw Failure(kind(why), why)
        }
        return r
    }

    private fun lines(log: File) = runCatching { log.readLines() }.getOrDefault(emptyList()).filter { it.startsWith("{") }.mapNotNull { runCatching { JSONObject(it) }.getOrNull() }

    private fun signal(s: Int) = descendants(Process.myPid()).forEach { runCatching { Os.kill(it, s) } }

    private fun shrink(png: File, w: Int, h: Int): Bitmap {
        val b = BitmapFactory.decodeFile(png.path) ?: throw Failure("engine", "the picture can't be read")
        val f = minOf(w.toFloat() / b.width, h.toFloat() / b.height)
        return if (f >= 1) b else Bitmap.createScaledBitmap(b, (b.width * f).toInt().coerceAtLeast(1), (b.height * f).toInt().coerceAtLeast(1), true)
    }

    companion object {
        private val FRAME = Regex("render: frame (\\d+)/")
        private val SAFE = Regex("[A-Za-z0-9-]{1,64}")

        /** The contract's failure code for the engine's own words. */
        internal fun kind(why: String) = why.lowercase().let { w ->
            when {
                "source_missing" in w -> "missing_media"
                "no space left" in w -> "disk_full"
                "out of memory" in w || "outofmemory" in w || "out_of_memory" in w -> "out_of_memory"
                "device lost" in w || "device_lost" in w || "devicelost" in w -> "gpu_lost"
                "ffmpeg" in w || "encoder" in w || "mediacodec" in w -> "encoder"
                else -> "engine"
            }
        }
    }
}

class RenderWorker0 : RenderWorkerService()
class RenderWorker1 : RenderWorkerService()
class RenderWorker2 : RenderWorkerService()
class RenderWorker3 : RenderWorkerService()
class RenderWorker4 : RenderWorkerService()
class RenderWorker5 : RenderWorkerService()
class RenderWorker6 : RenderWorkerService()
