package studio.bloodshot.m0

import android.content.Context
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Runs the bundled engine and FFmpeg as separate programs and measures them. */
class Engine(private val ctx: Context) {
    private val libs = File(ctx.applicationInfo.nativeLibraryDir)
    private val root = File(ctx.filesDir, "m0")
    val films = File(root, "films")
    val refs = File(root, "refs")
    val out = File(root, "out")

    data class Result(val code: Int, val ms: Long, val text: String, val cores: Double) {
        val ok get() = code == 0
        /** The engine's own answer, or the last lines of output. */
        val brief get() = (text.lines().lastOrNull { it.startsWith("{") } ?: text.takeLast(700)).take(900)
    }

    fun prepare() {
        for (dir in listOf("films", "refs", "fonts")) {
            File(root, dir).mkdirs()
            for (name in ctx.assets.list(dir).orEmpty())
                ctx.assets.open("$dir/$name").use { i -> File(root, "$dir/$name").outputStream().use { i.copyTo(it) } }
        }
        for (d in listOf("out", "home", "tmp", "bin-sw", "bin-hw")) File(root, d).mkdirs()
        link("bin-sw/ffmpeg", "libffmpeg.so"); link("bin-hw/ffmpeg", "libffmpeg_mc.so")
        link("bin-sw/ffprobe", "libffprobe.so"); link("bin-hw/ffprobe", "libffprobe.so")
        File(root, "fonts.conf").writeText(
            "<?xml version=\"1.0\"?><!DOCTYPE fontconfig SYSTEM \"fonts.dtd\"><fontconfig>" +
                "<dir>$root/fonts</dir><cachedir>$root/tmp/fc</cachedir></fontconfig>")
    }

    // The library folder's path changes with every install, so links are always remade.
    private fun link(name: String, target: String) {
        val f = File(root, name)
        f.delete()
        Os.symlink(File(libs, target).path, f.path)
    }

    fun project(vararg args: String, hw: Boolean = false, timeoutS: Long = 600) =
        run("libproject.so", args.toList(), hw, timeoutS)
    fun ffmpeg(vararg args: String, timeoutS: Long = 300) =
        run("libffmpeg.so", listOf("-hide_banner", "-nostdin", "-y") + args, false, timeoutS)
    fun ffprobe(vararg args: String) = run("libffprobe.so", args.toList(), false, 120)

    private fun run(program: String, args: List<String>, hw: Boolean, timeoutS: Long): Result {
        val pb = ProcessBuilder(listOf(File(libs, program).path) + args).directory(films).redirectErrorStream(true)
        pb.environment().apply {
            remove("LD_PRELOAD"); remove("LD_LIBRARY_PATH")
            put("HOME", "$root/home"); put("TMPDIR", "$root/tmp"); put("XDG_CACHE_HOME", "$root/tmp")
            put("PATH", "$root/${if (hw) "bin-hw" else "bin-sw"}:/system/bin")
            put("FONTCONFIG_FILE", "$root/fonts.conf")
            put("BLOODSHOT_PROJECT_RENDER", File(libs, "libproject_render.so").path)
            put("REAL_FFMPEG", File(libs, "libffmpeg.so").path)
        }
        val t0 = System.nanoTime()
        val p = pb.start()
        val text = StringBuilder()
        val reader = thread { runCatching { p.inputStream.bufferedReader().forEachLine { synchronized(text) { text.appendLine(it) } } } }
        val cpu = CpuMeter()
        var done = false
        while (!done && System.nanoTime() - t0 < timeoutS * 1_000_000_000) {
            done = p.waitFor(250, TimeUnit.MILLISECONDS)
            cpu.sample()
        }
        if (!done) { p.destroyForcibly(); p.waitFor() }
        val ms = (System.nanoTime() - t0) / 1_000_000
        reader.join(3000)
        val s = synchronized(text) { text.toString() }
        return Result(if (done) p.exitValue() else -999, ms, if (done) s else "timed out after ${timeoutS}s\n$s", cpu.seconds() * 1000 / ms.coerceAtLeast(1))
    }

    /** CPU time used by our child programs, sampled from /proc. Slightly low for very short runs. */
    private class CpuMeter {
        private val me = android.os.Process.myPid()
        private val hz = Os.sysconf(OsConstants._SC_CLK_TCK).toDouble()
        private val first = HashMap<Int, Long>()
        private val last = HashMap<Int, Long>()
        fun sample() {
            for (d in File("/proc").listFiles().orEmpty()) {
                val pid = d.name.toIntOrNull() ?: continue
                if (pid == me) continue
                val f = runCatching { File(d, "stat").readText().substringAfterLast(") ").split(' ') }.getOrNull() ?: continue
                val ticks = (f.getOrNull(11)?.toLongOrNull() ?: continue) + (f.getOrNull(12)?.toLongOrNull() ?: continue)
                first.putIfAbsent(pid, 0); last[pid] = ticks
            }
        }
        fun seconds() = last.entries.sumOf { it.value - (first[it.key] ?: 0) } / hz
    }
}
