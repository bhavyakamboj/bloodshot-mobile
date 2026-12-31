package studio.bloodshot.render.jobs

import android.os.Bundle
import studio.bloodshot.engine.EngineHome
import studio.bloodshot.render.worker.RenderFailed
import studio.bloodshot.render.worker.RenderWorkerClient
import java.io.File

/** Draws a whole film to one video file, in pieces of about ten seconds, so that a crash costs little and a stopped render can go on later. */
class FilmRenderer(private val home: EngineHome, private val worker: RenderWorkerClient) {
    /** Counts drawn frames of the whole film. [fps] is 0 until known. */
    fun interface Progress { fun at(done: Int, fps: Float) }

    @Volatile private var cancelled = false
    @Volatile var paused = false
        private set

    fun pause() { paused = true; worker.pause() }
    fun resume() { paused = false; worker.resume() }
    fun cancel() { cancelled = true; paused = false; worker.cancel() }

    /** [revision] must have been saved with Film.snapshot. [mbps] is the average rate of the video. Blocks until the video is ready; throws [RenderFailed]. */
    fun render(dir: File, revision: String, frames: Int, mbps: Float, progress: Progress): File {
        if (frames <= 0) throw RenderFailed("engine", "the film is empty")
        val codec = if (home.emulated) "prores" else "h264"
        val end = if (codec == "prores") "mov" else "mp4"
        val job = "$revision-$codec"; val folder = File(dir, "renders/$job").apply { mkdirs() }
        val film = File(folder, "film.$end")
        if (film.exists()) return film
        folder.listFiles().orEmpty().filter { it.name.startsWith(".") }.forEach { it.deleteRecursively() } // half-made pieces of a stopped render
        val pieces = pieces(frames)
        val spec = Bundle().apply { putString("codec", codec); putInt("keyframes", 48); putFloat("videoMbps", mbps) }
        for ((i, r) in pieces.withIndex()) {
            val part = File(folder, "$i.$end")
            // The engine names a piece only when it is finished, so one that is there from an earlier try is good.
            var tries = 0
            while (!part.exists()) {
                if (cancelled) throw RenderFailed("cancelled", "cancelled")
                if (paused) { Thread.sleep(200); continue }
                try { worker.segment(dir, revision, job, i, r.first, r.last + 1, spec) { n, fps -> progress.at(r.first + n, fps) } }
                catch (e: RenderFailed) { if (cancelled) throw RenderFailed("cancelled", "cancelled"); if (e.code in FINAL || ++tries >= 3) throw e }
            }
            progress.at(r.last + 1, 0f)
        }
        val made = File(folder, "joined.$end").apply { delete() }
        File(folder, "pieces.txt").writeText(pieces.indices.joinToString("") { "file '$it.$end'\n" })
        val (code, text) = home.run("ffmpeg", folder, "-hide_banner", "-loglevel", "error", "-nostdin", "-y", "-f", "concat", "-i", "pieces.txt", "-c", "copy", "-movflags", "+faststart", made.name)
        if (code != 0) throw RenderFailed(if ("No space" in text) "disk_full" else "encoder", "joining the pieces failed: ${text.takeLast(400)}")
        val n = home.run("ffprobe", folder, "-v", "error", "-select_streams", "v:0", "-count_packets", "-show_entries", "stream=nb_read_packets", "-of", "csv=p=0", made.name).second.trim().trimEnd(',')
        if (n != "$frames") throw RenderFailed("encoder", "the video has $n frames instead of $frames")
        check(made.renameTo(film))
        pieces.indices.forEach { File(folder, "$it.$end").delete() }
        // Older videos of this film would only take up space; finished ones are in the gallery.
        folder.parentFile!!.listFiles().orEmpty().filter { it != folder }.forEach { it.deleteRecursively() }
        return film
    }

    companion object {
        /** Phone encoders have no quality setting, only a rate. Gradients, grain and moving type need about 0.4 bits a pixel; the engine's own default is 0.12. */
        fun mbps(width: Int, height: Int, rate: Float) = (width.toFloat() * height * rate * 0.4f / 1_000_000).coerceIn(8f, 60f)
        private val FINAL = setOf("missing_media", "disk_full", "gpu_mismatch")
        private const val PIECE = 240
        /** A last piece shorter than half a second would be wasteful, so it joins the one before. */
        internal fun pieces(frames: Int): List<IntRange> {
            val n = ((frames + PIECE - 12) / PIECE).coerceAtLeast(1)
            return List(n) { it * PIECE until if (it == n - 1) frames else (it + 1) * PIECE }
        }
    }
}
