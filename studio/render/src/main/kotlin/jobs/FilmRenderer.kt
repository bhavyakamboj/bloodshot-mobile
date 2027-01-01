package studio.bloodshot.render.jobs

import android.app.ActivityManager
import android.content.Context
import android.os.Bundle
import android.os.PowerManager
import studio.bloodshot.core.document.Crowd
import studio.bloodshot.core.document.RenderPiece
import studio.bloodshot.engine.EngineHome
import studio.bloodshot.render.worker.RenderFailed
import studio.bloodshot.render.worker.RenderWorkerClient
import java.io.File
import java.util.concurrent.atomic.AtomicIntegerArray
import kotlin.concurrent.thread

/**
 * Draws a whole film to one video file, in pieces, so that a crash costs little and a stopped render can go on later.
 * With more than one of [workers] it tries how many at once are fastest on this phone and stays with that.
 * [heavy] begins with more of them and adds another for a smaller gain.
 */
class FilmRenderer(private val ctx: Context, private val home: EngineHome, private val workers: List<RenderWorkerClient>, private val heavy: Boolean = false) {
    /** Counts drawn frames of the whole film. [left]: seconds, or null until known. */
    fun interface Progress { fun at(done: Int, left: Int?) }

    @Volatile private var cancelled = false
    @Volatile var paused = false
        private set
    /** How many workers drew at once, at the end. */
    @Volatile var used = 1
        private set

    @Volatile var peak = 1
        private set

    fun pause() { paused = true; workers.forEach { it.pause() } }
    fun resume() { paused = false; workers.forEach { it.resume() } }
    fun cancel() { cancelled = true; paused = false; workers.forEach { it.cancel() } }

    /** [snapshot] names the saved film for a number of blur samples. [sound] writes the film's sound to a WAV file, or returns false if it has none. Blocks until the video is ready; throws [RenderFailed]. */
    fun render(dir: File, name: String, pieces: List<RenderPiece>, snapshot: (Int) -> String, sound: (File) -> Boolean = { false }, progress: Progress): File {
        if (pieces.isEmpty()) throw RenderFailed("engine", "the film is empty")
        val frames = pieces.last().until
        val codec = if (home.emulated) "prores" else "h264"
        val end = if (codec == "prores") "mov" else "mp4"
        // Pieces of an earlier try only fit if the film is cut the same way.
        val job = "$name-${Integer.toHexString(pieces.hashCode())}"; val folder = File(dir, "renders/$job").apply { mkdirs() }
        val film = File(folder, "film.$end")
        if (film.exists()) return film
        folder.listFiles().orEmpty().filter { it.name.startsWith(".") }.forEach { it.deleteRecursively() } // half-made pieces of a stopped render
        draw(dir, job, folder, end, pieces, Bundle().apply { putString("codec", codec); putInt("keyframes", 48) }, snapshot, progress)

        val made = File(folder, "joined.$end").apply { delete() }
        File(folder, "pieces.txt").writeText(pieces.indices.joinToString("") { "file '$it.$end'\n" })
        val wav = File(folder, "sound.wav"); val heard = sound(wav)
        val with = if (heard) arrayOf("-i", wav.name, "-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac", "-b:a", "192k") else arrayOf("-c", "copy")
        val (code, text) = home.run("ffmpeg", folder, "-hide_banner", "-loglevel", "error", "-nostdin", "-y", "-f", "concat", "-i", "pieces.txt", *with, "-movflags", "+faststart", made.name)
        wav.delete()
        if (code != 0) throw RenderFailed(if ("No space" in text) "disk_full" else "encoder", "joining the pieces failed: ${text.takeLast(400)}")
        val n = home.run("ffprobe", folder, "-v", "error", "-select_streams", "v:0", "-count_packets", "-show_entries", "stream=nb_read_packets", "-of", "csv=p=0", made.name).second.trim().trimEnd(',')
        if (n != "$frames") throw RenderFailed("encoder", "the video has $n frames instead of $frames")
        check(made.renameTo(film))
        pieces.indices.forEach { File(folder, "$it.$end").delete() }
        // Older videos of this film would only take up space; finished ones are in the gallery.
        folder.parentFile!!.listFiles().orEmpty().filter { it != folder }.forEach { it.deleteRecursively() }
        return film
    }

    private fun draw(dir: File, job: String, folder: File, end: String, pieces: List<RenderPiece>, spec: Bundle, snapshot: (Int) -> String, progress: Progress) {
        // The engine names a piece only when it is finished, so one that is there from an earlier try is good.
        fun ready(i: Int) = File(folder, "$i.$end").exists()
        val drawn = AtomicIntegerArray(pieces.size); val tries = IntArray(pieces.size)
        pieces.indices.filter(::ready).forEach { drawn.set(it, pieces[it].frames) }
        // The costly pieces first, so that the speed is measured on real work and no long piece is left for the end.
        val waiting = ArrayDeque(pieces.indices.filterNot(::ready).sortedByDescending { pieces[it].frames * pieces[it].samples })
        val gate = Object(); var busy = 0; var problem: RenderFailed? = null
        val crowd = if (heavy) Crowd(workers.size, first = 2, gain = 1.03, watch = 8.0) else Crowd(workers.size)
        used = crowd.now; var active = 0L
        fun stopped() = cancelled || problem != null

        fun work(slot: Int) {
            while (true) {
                val i = synchronized(gate) {
                    while (!stopped() && !(waiting.isEmpty() && busy == 0) && (paused || slot >= crowd.now || waiting.isEmpty())) gate.wait(200)
                    if (stopped() || waiting.isEmpty()) { gate.notifyAll(); return }
                    busy++; waiting.removeFirst()
                }
                val p = pieces[i]
                val failed = try { workers[slot].segment(dir, snapshot(p.samples), job, i, p.from, p.until, spec) { n, _ -> drawn.set(i, n) }; null }
                    catch (e: RenderFailed) { e } catch (e: Exception) { RenderFailed("engine", e.toString()) }
                synchronized(gate) {
                    busy--
                    if (failed == null) drawn.set(i, p.frames)
                    else if (!cancelled) {
                        drawn.set(i, 0); waiting.addFirst(i)
                        // Several at once may be too much for the graphics memory; that isn't the piece's fault.
                        if (crowd.now > 1 && failed.code !in FINAL) { if (slot < crowd.now) crowd.fewer(active / 1e9) }
                        else if (failed.code in FINAL || ++tries[i] >= 3) { if (problem == null) problem = failed }
                    }
                    gate.notifyAll()
                }
            }
        }

        val total = pieces.sumOf { it.frames.toLong() * it.samples }
        fun units() = pieces.indices.sumOf { drawn.get(it).toLong() * pieces[it].samples }
        val threads = workers.indices.map { thread(name = "render-$it") { work(it) } }
        val from = units(); var clock = System.nanoTime(); var free = memory().availMem; var most = 0L
        while (threads.any { it.isAlive }) {
            Thread.sleep(250)
            val t = System.nanoTime(); if (!paused) active += t - clock; clock = t
            if (problem != null || cancelled) workers.forEach { it.cancel() }
            val u = units(); val spent = active / 1e9
            synchronized(gate) { crowd.look(u, spent, cool = ::cool, room = {
                // What the last worker took tells what the next one needs.
                val m = memory(); most = maxOf(most, (free - m.availMem) / maxOf(1, if (most == 0L) crowd.now else 1)); free = m.availMem
                !m.lowMemory && m.availMem - m.threshold > (most * 5 / 4).coerceIn(500_000_000, 1_500_000_000)
            }) }
            if (crowd.now < used) workers.drop(crowd.now).forEach { it.trim() } // gives their memory back
            used = crowd.now; peak = maxOf(peak, used)
            val speed = crowd.speed ?: if (spent > 5 && u > from) (u - from) / spent else null
            progress.at(pieces.indices.sumOf { drawn.get(it) }, speed?.let { ((total - u) / it).toInt() + 1 })
        }
        if (cancelled) throw RenderFailed("cancelled", "cancelled")
        problem?.let { throw it }
    }

    private fun memory() = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    private fun cool() = ctx.getSystemService(PowerManager::class.java).currentThermalStatus < PowerManager.THERMAL_STATUS_SEVERE

    companion object { private val FINAL = setOf("missing_media", "disk_full", "gpu_mismatch") }
}
