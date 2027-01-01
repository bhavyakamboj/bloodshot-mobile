package studio.bloodshot

import android.app.ActivityManager
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import studio.bloodshot.core.document.*
import studio.bloodshot.core.sound.Synth
import studio.bloodshot.core.security.Redactor
import studio.bloodshot.core.security.SecretStore
import studio.bloodshot.data.DeviceKey
import studio.bloodshot.data.RoomIndex
import studio.bloodshot.render.jobs.FilmRenderer
import studio.bloodshot.render.worker.RenderFailed
import java.io.File
import kotlin.concurrent.thread

/** What only a real Android system can show: the Keystore, Room, and the worker process. Drawing is slow on an emulator, so films stay tiny. */
@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as StudioApp
    private val s = app.studio
    private fun renderer() = app.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty().firstOrNull { it.processName.endsWith(":render0") }?.pid
    private fun failure(f: () -> Unit) = try { f(); null } catch (e: RenderFailed) { e.code }

    @Test fun keysAreSavedWithTheDevicesKey() {
        val f = File(app.noBackupFilesDir, "test-secrets.json").apply { delete() }
        fun store() = SecretStore(f, DeviceKey::get, Redactor())
        store().put("c1", studio.bloodshot.core.security.Secret("my-private-key-123"))
        assertEquals("my-private-key-123", store().get("c1")!!.reveal()); assertFalse(f.readText().contains("private"))
        assertNull(DeviceKey.get().encoded) // the key itself can't be read
        f.delete()
    }

    @Test fun theListIsTheSameAfterRebuilding() {
        val f = s.create("Listed", Canvas(1080, 1080))
        val before = s.films.list(); assertTrue(before.any { it.id == f.project.id && it.shots == 1 })
        assertEquals(emptyMap<String, String>(), s.films.rebuild()); assertEquals(before, s.films.list())
        RoomIndex.open(app).remove(f.project.id); s.films.rebuild(); assertEquals(before, s.films.list())
        s.films.delete(f.project.id); assertTrue(s.films.list().none { it.id == f.project.id })
    }

    @Test fun aWorkerDrawsAndADeadWorkerIsReportedAndReplaced() {
        val f = s.create("Drawn", Canvas(1920, 1080))
        // Long enough that a fast phone is still drawing when it is paused, cancelled or killed.
        val longer = kotlinx.serialization.json.Json.parseToJsonElement("""[{"op":"set","id":"backdrop-1","fields":{"duration":$FRAMES}},{"op":"set","id":"title-1","fields":{"duration":$FRAMES}}]""")
        assertTrue(f.edit(f.log.head.id, "longer", "user", "Longer", longer as kotlinx.serialization.json.JsonArray) is EditResult.Done)
        val rev = f.log.head.id; f.snapshot(rev)
        val png = s.worker.still(f.dir, rev, 48, 480, 480); val b = BitmapFactory.decodeByteArray(png, 0, png.size)
        assertEquals(480 to 270, b.width to b.height)
        assertTrue("white words on a dark background", (0 until 480).any { x -> (0 until 270).any { y -> b.getPixel(x, y) and 0xFFFFFF > 0xF0F0F0 } })
        assertNotEquals(Process.myPid(), renderer())
        assertEquals("engine", failure { s.worker.still(f.dir, "nope", 0) })
        assertEquals("engine", failure { s.worker.still(File("/data/local/tmp"), rev, 0) })

        val spec = Bundle().apply { putString("codec", "prores") }; val job = Ids.new()
        val seg = s.worker.segment(f.dir, rev, job, 0, 0, 3, spec)
        assertEquals(3, seg.frames); assertTrue(seg.file.length() > 0 && seg.sha256.length == 64)
        assertEquals(listOf(seg.file.name), seg.file.parentFile!!.list()!!.toList()) // nothing unfinished is left

        // Paused, a render stays alive and makes no progress; cancelled, it ends with that reason.
        var frames = 0; var code: String? = null
        val t = thread { code = failure { s.worker.segment(f.dir, rev, job, 1, 0, FRAMES, spec) { n, _ -> frames = n } } }
        until { frames > 0 }; s.worker.pause(); Thread.sleep(15_000); val at = frames; Thread.sleep(15_000)
        assertTrue("still going: $code", t.isAlive && at < FRAMES); assertEquals("frames while paused", at, frames)
        s.worker.resume(); until { frames > at }; s.worker.cancel(); t.join(60_000); assertEquals("cancelled", code)

        frames = 0; code = null
        val u = thread { code = failure { s.worker.segment(f.dir, rev, job, 2, 0, FRAMES, spec) { n, _ -> frames = n } } }
        until { frames > 0 }; val old = renderer()!!; Process.killProcess(old); u.join(60_000); assertEquals("gpu_lost", code)
        assertTrue(s.worker.still(f.dir, rev, 0, 64, 64).isNotEmpty()); assertNotEquals(old, renderer())
        s.films.delete(f.project.id)
    }

    @Test fun aWholeFilmBecomesOneVideo() {
        val f = s.create("Video", Canvas(1080, 1080)); val n = 264 // two pieces
        val longer = kotlinx.serialization.json.Json.parseToJsonElement("""[{"op":"set","id":"backdrop-1","fields":{"duration":$n}},{"op":"set","id":"title-1","fields":{"duration":$n}}]""")
        f.edit(f.log.head.id, "longer", "user", "Longer", longer as kotlinx.serialization.json.JsonArray)
        val rev = f.log.head.id; f.snapshot(rev); val seen = ArrayList<Int>()
        val pieces = MotionBlur.pieces(f.log.document, n, 48); assertEquals(6, pieces.size)
        val video = FilmRenderer(app, s.home, s.renderWorkers, heavy = true).render(f.dir, rev, pieces, { rev }, { Synth.make(kotlinx.serialization.json.buildJsonObject { put("type", kotlinx.serialization.json.JsonPrimitive("wind")); put("seconds", kotlinx.serialization.json.JsonPrimitive(11)) }).write(it); true }) { done, _ -> seen += done }
        assertEquals("video,audio", s.home.run("ffprobe", video.parentFile!!, "-v", "error", "-show_entries", "stream=codec_type", "-of", "csv=p=0", video.name).second.trim().lines().joinToString(",") { it.trim().trimEnd(',') })
        assertTrue(video.length() > 0); assertEquals(n, seen.last()); assertEquals(seen.sorted(), seen)
        assertEquals(setOf(video.name, "pieces.txt"), video.parentFile!!.list()!!.toSet())
        s.renderWorkers.forEach { it.trim() }; s.films.delete(f.project.id)
    }

    @Test fun everyFilmHasACopyOutsideTheApp() {
        val f = s.create("Copied", Canvas(1080, 1080)); s.backups.sync()
        fun uri() = app.getSharedPreferences("backups", 0).getString(f.project.id, null)?.substringAfter(' ')?.let(android.net.Uri::parse)
        val u = uri()!!; val bytes = app.contentResolver.openInputStream(u)!!.use { it.readBytes() }
        val to = File(app.cacheDir, "restore-test").apply { deleteRecursively(); mkdirs() }
        assertEquals(f.project.id, studio.bloodshot.core.storage.FilmBackup.read(bytes.inputStream(), to)!!.id); to.deleteRecursively()
        s.films.delete(f.project.id); s.backups.sync(); assertNull(uri())
        assertTrue(runCatching { app.contentResolver.openInputStream(u)!!.close() }.isFailure)
    }

    private companion object { const val FRAMES = 2400 }
    private fun until(what: () -> Boolean) { val end = System.nanoTime() + 240_000_000_000; while (!what()) { check(System.nanoTime() < end) { "took too long" }; Thread.sleep(200) } }

    /** The graphs in the settings. What the graphics chip tells depends on the phone. */
    @Test fun thePhoneCanBeWatched() {
        val m = s.monitor; val seen = java.util.Collections.synchronizedList(ArrayList<studio.bloodshot.export.Load>()); val stop = m.watch { seen += it }
        val end = System.nanoTime() + 4_500_000_000; var x = 1.0; while (System.nanoTime() < end) x = kotlin.math.sin(x) + 1
        stop(); val n = seen.size; assertTrue("$n looks", n in 2..5)
        assertTrue("$seen", seen.any { it.cpu * m.cores > .5f }); for (l in seen) { assertTrue("$l", l.memory in 1 until l.memoryTotal && l.studioMemory in 1 until l.memory); l.gpu?.let { assertTrue("$l", it in 0f..1f) } }
        Thread.sleep(2500); assertEquals(n, seen.size)
        android.util.Log.i("bloodshot", "load: ${seen.last()} on ${m.cores} cores")
    }
}
