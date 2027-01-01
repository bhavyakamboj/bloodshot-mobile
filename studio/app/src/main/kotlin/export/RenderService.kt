package studio.bloodshot.export

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import studio.bloodshot.MainActivity
import studio.bloodshot.R
import studio.bloodshot.StudioApp
import studio.bloodshot.core.document.MotionBlur
import studio.bloodshot.core.sound.Sounds
import studio.bloodshot.render.jobs.FilmRenderer
import studio.bloodshot.render.worker.RenderFailed
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/** The render in hand or the last one. [left]: seconds, once the speed is known. */
data class RenderStatus(val film: String, val revision: String, val title: String, val step: Step, val done: Int = 0, val total: Int, val left: Int? = null, val saved: Uri? = null, val why: String? = null, val heavy: Boolean = false, val took: Int = 0) {
    enum class Step { DRAWING, PAUSED, FINISHING, DONE, FAILED, CANCELLED }
    val running get() = step <= Step.FINISHING
}

/** Renders one film at a time to the gallery, also with the screen off. */
class RenderService : Service() {
    private var renderer: FilmRenderer? = null
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Rendering", NotificationManager.IMPORTANCE_LOW))
        when (intent?.action) {
            PAUSE -> renderer?.let { it.pause(); update { copy(step = RenderStatus.Step.PAUSED, left = null) } }
            RESUME -> renderer?.let { it.resume(); update { copy(step = RenderStatus.Step.DRAWING) } }
            CANCEL -> renderer?.cancel()
            else -> if (intent != null && renderer == null) start(intent)
        }
        if (renderer == null) stopSelf()
        return START_NOT_STICKY
    }

    private fun start(i: Intent) {
        val id = i.getStringExtra("film")!!; val studio = (application as StudioApp).studio; val heavy = studio.heavy.value
        val r = FilmRenderer(this, studio.home, if (heavy) studio.renderWorkers else studio.renderWorkers.take(1), heavy); renderer = r
        val film = studio.open(id); val revision = film.log.head.id; val frames = film.length
        status.value = RenderStatus(id, revision, film.project.title, RenderStatus.Step.DRAWING, total = frames, heavy = heavy)
        val n = notification(status.value!!)
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        thread(name = "render") {
            val lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bloodshot:render").apply { acquire(6 * 3600_000L) }
            val loads = java.util.Collections.synchronizedList(ArrayList<Load>()); val stop = studio.monitor.watch { if (status.value?.step == RenderStatus.Step.DRAWING) loads += it }
            try {
                val doc = film.log.documentAt(revision)!!; val began = System.nanoTime()
                val pieces = if (frames == 0) emptyList() else MotionBlur.pieces(doc, frames, longest = if (heavy) 48 else 240, most = if (heavy) 4 else 16)
                val drawn = pieces.map { it.samples }.toSet().associateWith { n -> "$revision-b$n".also { film.snapshot(it, MotionBlur.with(doc, n)) } }
                val video = r.render(film.dir, revision, pieces, drawn::getValue, { to -> Sounds(film.dir).mix(doc, frames)?.write(to) != null }) { done, left ->
                    update { copy(done = maxOf(this.done, done), left = left.takeIf { step == RenderStatus.Step.DRAWING }, took = ((System.nanoTime() - began) / 1_000_000_000).toInt()) }
                }
                update { copy(step = RenderStatus.Step.FINISHING, done = frames, left = null) }; val seen = synchronized(loads) { loads.toList() }
                val uri = Exporter.save(this, video, film.project.title)
                video.parentFile!!.deleteRecursively() // the gallery has it now
                update { copy(step = RenderStatus.Step.DONE, saved = uri) }
                fun mean(of: List<Float>) = if (of.isEmpty()) "unknown" else "${(of.average() * 100).roundToInt()}%"
                studio.setLastRender("$frames frames in ${time(status.value!!.took)}${if (heavy) " in Heavy mode, with up to ${r.peak} parts at once and ${r.used} at the end" else ""}. " +
                    "On average: CPU ${mean(seen.map { it.cpu })}, GPU ${mean(seen.mapNotNull { it.gpu })}, memory ${mean(seen.map { it.memoryShare })}.")
            } catch (e: Throwable) {
                val stopped = (e as? RenderFailed)?.code == "cancelled"
                update { copy(step = if (stopped) RenderStatus.Step.CANCELLED else RenderStatus.Step.FAILED, left = null, why = (e as? RenderFailed)?.let { x -> "${WHY[x.code] ?: "The renderer failed"} (${x.code}). ${x.message.orEmpty().take(300)}" } ?: e.message) }
            } finally {
                stop(); lock.release(); studio.renderWorkers.forEach { it.trim(); it.release() } // gives the graphics memory back
                renderer = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                status.value?.takeIf { it.step != RenderStatus.Step.CANCELLED }?.let { getSystemService(NotificationManager::class.java).notify(2, notification(it)) }
                stopSelf()
            }
        }
    }

    private fun update(f: RenderStatus.() -> RenderStatus) {
        val new = synchronized(status) { status.value!!.f().also { status.value = it } }
        if (new.running) getSystemService(NotificationManager::class.java).notify(1, notification(new))
    }

    private fun notification(s: RenderStatus): Notification {
        fun action(name: String, label: String) = Notification.Action.Builder(null, label,
            PendingIntent.getService(this, name.hashCode(), Intent(this, RenderService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)).build()
        val open = if (s.saved != null) Exporter.play(s.saved) else Intent(this, MainActivity::class.java)
        val b = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_film).setContentTitle(s.title).setContentText(words(s)).setOngoing(s.running).setOnlyAlertOnce(true).setAutoCancel(!s.running)
            .setContentIntent(PendingIntent.getActivity(this, if (s.saved != null) 1 else 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        if (s.running) b.setProgress(s.total, s.done, false)
        if (s.step == RenderStatus.Step.DRAWING) b.addAction(action(PAUSE, "Pause"))
        if (s.step == RenderStatus.Step.PAUSED) b.addAction(action(RESUME, "Resume"))
        if (s.running && s.step != RenderStatus.Step.FINISHING) b.addAction(action(CANCEL, "Cancel"))
        return b.build()
    }

    companion object {
        private const val CHANNEL = "render"
        const val PAUSE = "pause"; const val RESUME = "resume"; const val CANCEL = "cancel"
        private val status = MutableStateFlow<RenderStatus?>(null)
        val state: StateFlow<RenderStatus?> = status
        private val WHY = mapOf("gpu_lost" to "The graphics chip stopped responding", "encoder" to "The video encoder failed", "disk_full" to "There is no space left", "out_of_memory" to "There isn't enough memory", "missing_media" to "A file of the film is missing")

        fun start(ctx: Context, film: String) { ctx.startForegroundService(Intent(ctx, RenderService::class.java).putExtra("film", film)) }
        fun tell(ctx: Context, what: String) { ctx.startService(Intent(ctx, RenderService::class.java).setAction(what)) }

        private fun time(s: Int) = if (s < 60) "$s seconds" else "${s / 60} min ${s % 60} s"
        fun words(s: RenderStatus) = when (s.step) {
            RenderStatus.Step.DRAWING -> "Rendering${if (s.heavy) " in Heavy mode" else ""}, ${100 * s.done / s.total}%" + (s.left?.let { if (it < 60) ", about $it seconds left" else ", about ${(it + 30) / 60} min left" } ?: "")
            RenderStatus.Step.PAUSED -> "Paused at ${100 * s.done / s.total}%"
            RenderStatus.Step.FINISHING -> "Saving to your gallery"
            RenderStatus.Step.DONE -> "Saved to your gallery, in Movies/Bloodshot Studio. It took ${time(s.took)}"
            RenderStatus.Step.FAILED -> s.why ?: "The render failed"
            RenderStatus.Step.CANCELLED -> "Cancelled"
        }
    }
}
