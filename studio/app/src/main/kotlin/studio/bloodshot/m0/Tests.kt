package studio.bloodshot.m0

import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import java.io.File
import kotlin.concurrent.thread

private val FILMS = listOf("01-type-shapes", "02-video-caption", "03-particles-music")

class Tests(private val ctx: Context) {
    private val e = Engine(ctx)
    /** The emulator test splits the films over several emulators by naming one in this file. Normally all run. */
    private val films = File(ctx.filesDir, "only-film").takeIf { it.exists() }?.readText()?.trim().let { only -> FILMS.filter { only == null || it == only } }
    private fun note(s: String) { Report.running = s }

    /** S1, S2 and S4: about 2 to 5 minutes. */
    fun quick() {
        val s = "quick"
        Report.begin(s)
        e.prepare()
        note("Starting the timeline tool")
        e.project("schema", "--index").let { Report.add(s, "S1 timeline tool starts", it.ok, "ms" to it.ms, "detail" to if (it.ok) "" else it.brief) }
        for (f in films) {
            note("Still: $f")
            val png = File(e.out, "$f.png").apply { delete() }
            val r = e.project("still", "$f.json", "--engine", "vulkan", "--at", "f48", "-o", png.path)
            val psnr = if (r.ok) psnr(png.path, File(e.refs, "$f-f48.png").path) else null
            Report.add(s, "S1 still $f matches reference", r.ok && (psnr ?: 0.0) >= 40,
                "ms" to r.ms, "psnr" to psnr, "cores" to r.cores, "detail" to r.brief)
        }
        // The first run of each film also pays for shader compiling, so whole films come after the stills.
        // This FFmpeg has no software H.264 encoder (those are GPL), so ProRes measures drawing without the hardware one.
        val hwWorks = HashMap<String, Boolean>()
        for (f in films) for (hw in listOf(false, true)) hwWorks[f] = film(f, hw, false)
        if (FILMS[0] in films) join()
        Report.add(s, "S2 GPU load readable by apps", true, "detail" to listOf(
            "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage", "/sys/kernel/gpu/gpu_busy", "/sys/class/kgsl/kgsl-3d0/gpu_model", "/sys/kernel/gpu/gpu_model")
            .joinToString { p -> p.substringAfterLast('/') + "=" + runCatching { File(p).readText().trim() }.getOrDefault("no access") })
        // Last, because a graphics crash in here would take the whole app with it.
        for (f in films) film(f, hwWorks[f] == true, true)
    }

    private fun film(f: String, hw: Boolean, inApp: Boolean): Boolean {
        val how = (if (hw) "hardware encoder" else "ProRes") + if (inApp) ", inside the app" else ""
        note("Film: $f ($how)")
        val o = File(e.out, "$f-${if (inApp) "app" else if (hw) "hw" else "sw"}.${if (hw) "mp4" else "mov"}").apply { delete() }
        val r = e.project("render", "$f.json", "--engine", "vulkan", "--codec", if (hw) "h264_mediacodec" else "prores", "-o", o.path, inApp = inApp)
        val frames = if (r.ok) frames(o) else 0
        val sound = if (r.ok) e.ffprobe("-v", "error", "-select_streams", "a:0", "-show_entries", "stream=duration", "-of", "csv=p=0", o.path).text.trim().trimEnd(',') else ""
        val ok = r.ok && frames == 96 && (f != FILMS[2] || (sound.toDoubleOrNull() ?: 0.0) in 3.9..4.1)
        Report.add("quick", (if (inApp) "S3" else "S2") + " film $f, $how", ok, "ms" to r.ms, "fps" to frames * 1000.0 / r.ms, "cores" to r.cores,
            "frames" to frames, "soundSeconds" to sound, "bytes" to o.length(), "detail" to if (ok) "" else r.brief)
        return ok
    }

    /** S4: two halves encoded at the same time by the hardware encoder, then joined without re-encoding. */
    private fun join() {
        val src = "testsrc2=size=1920x1080:rate=24:duration=4"
        for (codec in listOf("h264", "hevc")) {
            note("Joining $codec segments")
            val parts = listOf(0 to 48, 48 to 96)
            val results = arrayOfNulls<Engine.Result>(2)
            parts.mapIndexed { i, (a, b) -> thread {
                results[i] = e.ffmpeg("-loglevel", "warning", "-f", "lavfi", "-i", src, "-vf", "trim=start_frame=$a:end_frame=$b,setpts=PTS-STARTPTS,format=nv12",
                    "-c:v", "${codec}_mediacodec", "-b:v", "16M", "-g", "24", File(e.out, "$codec-$i.mp4").path, timeoutS = 90)
            } }.forEach { it.join() }
            val bad = results.firstOrNull { it?.ok != true }
            if (bad != null || results.any { it == null }) {
                Report.add("quick", "S4 join $codec segments", false, "detail" to "encoding failed: ${bad?.brief}"); continue
            }
            val made = parts.indices.map { frames(File(e.out, "$codec-$it.mp4")) }
            if (made != listOf(48, 48)) {
                Report.add("quick", "S4 join $codec segments", false, "segmentFrames" to made.toString(), "detail" to "the encoder lost frames: ${results[0]?.brief}"); continue
            }
            val list = File(e.out, "$codec.txt").apply { writeText("file '${e.out}/$codec-0.mp4'\nfile '${e.out}/$codec-1.mp4'\n") }
            val joined = File(e.out, "$codec-joined.mp4").apply { delete() }
            val r = e.ffmpeg("-loglevel", "error", "-f", "concat", "-safe", "0", "-i", list.path, "-i", "music.wav",
                "-map", "0:v", "-map", "1:a", "-c:v", "copy", "-c:a", "aac", joined.path)
            val n = if (r.ok) frames(joined) else 0
            // Per-frame match against the source: a lost, repeated or damaged frame at the join shows up as a dip.
            val cmp = e.ffmpeg("-loglevel", "error", "-i", joined.path, "-f", "lavfi", "-i", src, "-lavfi",
                "[0:v]settb=1/24,setpts=N,format=yuv420p[a];[1:v]settb=1/24,setpts=N,format=yuv420p[b];[a][b]ssim=stats_file=-", "-an", "-f", "null", "-")
            val all = Regex("All:([0-9.]+)").findAll(cmp.text).map { it.groupValues[1].toDouble() }.toList()
            val min = all.minOrNull() ?: 0.0
            val times = e.ffprobe("-v", "error", "-show_entries", "stream=codec_type,duration", "-of", "csv=p=0", joined.path)
            Report.add("quick", "S4 join $codec segments", n == 96 && min >= 0.9, "ms" to results.maxOf { it!!.ms }, "frames" to n,
                "ssim" to min, "seam" to all.drop(46).take(4).joinToString(), "durations" to times.text.trim().replace("\n", " "),
                "detail" to if (n == 96 && min >= 0.9) "" else r.brief + " " + cmp.brief)
        }
    }

    /** S3: draws one film after another inside the app for 20 minutes. Meant to be run with the screen off. */
    fun long(minutes: Int = 20) {
        val s = "long"
        Report.begin(s)
        e.prepare()
        val pm = ctx.getSystemService(PowerManager::class.java)
        val f = FILMS[2]
        val mp4 = File(e.out, "long.mp4").apply { delete() }
        val hw = e.project("render", "$f.json", "--engine", "vulkan", "--codec", "h264_mediacodec", "-o", mp4.path).ok && frames(mp4) == 96
        val out = if (hw) mp4 else File(e.out, "long.mov")
        val start = SystemClock.elapsedRealtime()
        var n = 0; var fails = 0; var off = 0; var last: Engine.Result? = null
        val speeds = ArrayList<Double>()
        while (SystemClock.elapsedRealtime() - start < minutes * 60_000L) {
            val min = (SystemClock.elapsedRealtime() - start) / 60_000
            note("Long test: minute $min of $minutes, $n films, $fails failed. Keep the screen off.")
            out.delete()
            Report.mark(s, "started film ${n + 1} in minute $min", *e.held())  // stays in the report if the app is closed here
            val r = e.project("render", "$f.json", "--engine", "vulkan", "--codec", if (hw) "h264_mediacodec" else "prores", "-o", out.path, inApp = true)
            last = r; n++
            if (!pm.isInteractive) off++
            if (r.ok) speeds += 96_000.0 / r.ms else { fails++; Report.add(s, "film $n failed", false, "minute" to min, "detail" to r.brief) }
            if (n % 10 == 1) Report.add(s, "minute $min", r.ok, "fps" to (96_000.0 / r.ms).takeIf { r.ok }, "cores" to r.cores,
                "thermal" to pm.currentThermalStatus, "batteryC" to batteryC(), "screenOff" to !pm.isInteractive, *e.held())
            if (fails >= 5 || Engine.stuck) break
        }
        val ran = (SystemClock.elapsedRealtime() - start) / 60_000.0
        val offShare = if (n > 0) off.toDouble() / n else 0.0
        Report.add(s, "S3 $minutes minutes, screen off", fails == 0 && ran >= minutes && offShare >= 0.9, "films" to n, "failed" to fails,
            "minutes" to ran, "screenOffShare" to offShare, "hardwareEncoder" to hw,
            "fps" to speeds.average().takeIf { !it.isNaN() }, "firstFps" to speeds.take(5).average().takeIf { !it.isNaN() },
            "lastFps" to speeds.takeLast(5).average().takeIf { !it.isNaN() },
            "detail" to if (offShare < 0.9) "The screen was on for part of the test." else last?.takeIf { !it.ok }?.brief)
    }

    /** S5: checks an edited film that came back from an assistant app. */
    fun reply(app: String, text: String) {
        e.prepare()
        val block = Regex("```[\\w-]*\\s*(\\{.*?\\})\\s*```", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)
            ?: text.substring(text.indexOf('{').coerceAtLeast(0), (text.lastIndexOf('}') + 1).coerceAtLeast(text.indexOf('{').coerceAtLeast(0)))
        val file = File(e.films, "reply.json").apply { writeText(block) }
        val v = e.project("validate", file.path)
        val png = File(e.out, "reply.png").apply { delete() }
        val r = if (v.ok) e.project("still", file.path, "--engine", "vulkan", "--at", "f48", "-o", png.path) else v
        val changed = block.contains(PACKET_TITLE)
        Report.add("assistant", "S5 reply from $app", r.ok && changed, "titleChanged" to changed, "chars" to text.length, "detail" to if (r.ok && changed) "" else r.brief)
    }

    fun packetText() = "You are the editor of a short film stored as JSON. The attached image is the frame at 2 seconds.\n" +
        "Change the title text to \"$PACKET_TITLE\", make it 120 in size, and make the background a deep blue gradient.\n" +
        "Keep every other field. Reply with the complete updated JSON in one code block tagged bloodshot-edit, and nothing else.\n\n" +
        File(e.films, "01-type-shapes.json").readText()

    fun packetImage() = File(e.out, "01-type-shapes.png").takeIf { it.exists() } ?: File(e.refs, "01-type-shapes-f48.png")
    fun prepare() = e.prepare()

    private fun frames(f: File) = e.ffprobe("-v", "error", "-select_streams", "v:0", "-count_frames", "-show_entries", "stream=nb_read_frames", "-of", "csv=p=0", f.path)
        .text.trim().trimEnd(',').toIntOrNull() ?: 0
    /** 40 dB or more looks the same. SSIM isn't used: on flat colours it marks down differences nobody can see. */
    private fun psnr(a: String, b: String) = Regex("average:([0-9.]+|inf)").find(e.ffmpeg("-i", a, "-i", b, "-lavfi", "[0]format=rgb24[a];[1]format=rgb24[b];[a][b]psnr", "-f", "null", "-").text)
        ?.groupValues?.get(1)?.let { if (it == "inf") 100.0 else it.toDoubleOrNull() }
    private fun batteryC() = (ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0

    companion object { const val PACKET_TITLE = "Made on my phone" }
}
