package studio.bloodshot.render.worker

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import studio.bloodshot.render.IRenderEvents
import studio.bloodshot.render.IRenderWorker
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/** [code] is one of the contract's failure codes, or `cancelled`. */
class RenderFailed(val code: String, detail: String) : Exception(detail)
data class Segment(val file: File, val sha256: String, val frames: Int)

/** The studio's end of one worker, used from a background thread. One request at a time. */
class RenderWorkerClient(private val ctx: Context, private val slot: Int) {
    private val service = listOf(RenderWorker0::class, RenderWorker1::class, RenderWorker2::class, RenderWorker3::class, RenderWorker4::class, RenderWorker5::class, RenderWorker6::class)[slot].java
    private val lock = Object()
    private var worker: IRenderWorker? = null
    private var bound = false
    @Volatile private var job: CompletableFuture<Pair<String, Int>>? = null
    @Volatile private var onProgress: (Int, Float) -> Unit = { _, _ -> }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, b: IBinder) = synchronized(lock) { worker = IRenderWorker.Stub.asInterface(b); lock.notifyAll() }
        override fun onServiceDisconnected(name: ComponentName) = gone()
        override fun onBindingDied(name: ComponentName) { gone(); release() }
    }
    private val events = object : IRenderEvents.Stub() {
        override fun progress(frame: Int, fps: Float) = onProgress(frame, fps)
        override fun done(index: Int, sha256: String, frames: Int) { job?.complete(sha256 to frames) }
        override fun failed(index: Int, code: String, detail: String) { job?.completeExceptionally(RenderFailed(code, detail)) }
    }

    /** A worker that dies while drawing counts as a lost GPU. */
    private fun gone() { synchronized(lock) { worker = null }; job?.completeExceptionally(RenderFailed("gpu_lost", "the render process ended")) }

    private fun connect(): IRenderWorker = synchronized(lock) {
        if (!bound) bound = ctx.bindService(Intent(ctx, service), Context.BIND_AUTO_CREATE or if (slot == 0) 0 else Context.BIND_IMPORTANT, { it.run() }, connection)
        val end = System.nanoTime() + 20_000_000_000
        while (worker == null) {
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) throw RenderFailed("engine", "the render process didn't start")
            lock.wait(left)
        }
        worker!!
    }

    /** Draws one frame as PNG. */
    @Synchronized
    fun still(dir: File, revision: String, frame: Int, width: Int = 0, height: Int = 0): ByteArray {
        val (mine, theirs) = ParcelFileDescriptor.createPipe()
        val bytes = CompletableFuture.supplyAsync { ParcelFileDescriptor.AutoCloseInputStream(mine).use { it.readBytes() } }
        theirs.use { t -> ask(dir, revision) { it.still(frame, width, height, t) } }
        return bytes.get(20, TimeUnit.SECONDS)
    }

    /** [spec]: codec (h264, hevc or prores), keyframes, videoMbps. */
    @Synchronized
    fun segment(dir: File, revision: String, jobId: String, index: Int, from: Int, to: Int, spec: Bundle, progress: (Int, Float) -> Unit = { _, _ -> }): Segment {
        onProgress = progress
        val (sha, n) = ask(dir, revision) { it.segment(jobId, index, from, to, spec) }
        return Segment(File(dir, "renders/$jobId/$index." + if (spec.getString("codec") == "prores") "mov" else "mp4"), sha, n)
    }

    private fun ask(dir: File, revision: String, f: (IRenderWorker) -> Unit): Pair<String, Int> {
        val w = connect(); val j = CompletableFuture<Pair<String, Int>>()
        try {
            w.prepare(dir.path, revision, Bundle(), events).let { if (!it.getBoolean("ok")) throw RenderFailed(it.getString("code") ?: "engine", it.getString("detail").orEmpty()) }
            job = j
            f(w)
            if (synchronized(lock) { worker !== w }) throw RenderFailed("gpu_lost", "the render process ended")
            return j.get()
        } catch (e: ExecutionException) { throw e.cause ?: e }
        catch (e: android.os.RemoteException) { throw RenderFailed("gpu_lost", "the render process ended") }
        finally { job = null }
    }

    // These may come from any thread while a request runs.
    fun pause() = tell { it.pause() }
    fun resume() = tell { it.resume() }
    fun cancel() = tell { it.cancel() }
    fun trim() = tell { it.trim(1) }
    private fun tell(f: (IRenderWorker) -> Unit) { synchronized(lock) { worker }?.let { runCatching { f(it) } } }

    fun release() { if (synchronized(lock) { bound.also { bound = false; worker = null } }) runCatching { ctx.unbindService(connection) } }
}
