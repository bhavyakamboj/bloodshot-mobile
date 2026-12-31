package studio.bloodshot.m0

import android.content.Context
import android.os.Build
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.util.concurrent.TimeUnit
import studio.bloodshot.engine.Native
import kotlin.concurrent.thread

/** Runs the bundled engine, as separate programs or inside this process, and FFmpeg, and measures them. */
class Engine(private val ctx: Context) {
    private val libs = File(ctx.applicationInfo.nativeLibraryDir)
    private val root = File(ctx.filesDir, "m0")
    val films = File(root, "films")
    val refs = File(root, "refs")
    val out = File(root, "out")

    /** True on an Intel emulator, where Android translates our ARM programs. */
    private val translated = Build.SUPPORTED_ABIS.any { it.startsWith("x86") }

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
        for (d in listOf("out", "home", "tmp", "bin")) File(root, d).mkdirs()
        link("bin/ffmpeg", "libffmpeg.so"); link("bin/ffprobe", "libffprobe.so")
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

    /** Runs the timeline tool. With [inApp], everything but FFmpeg runs in this process. */
    fun project(vararg args: String, inApp: Boolean = false, timeoutS: Long = 600): Result {
        // Without --replace the engine publishes a finished file with a hard link, which Android forbids
        // for apps. With it, the engine renames the file into place instead.
        val writes = args.first() == "still" || args.first() == "render"
        val all = args.toList() + if (writes) listOf("--replace") else emptyList()
        // The translator looks programs up by the short name the engine starts them with, relative to the
        // working folder. Real devices don't need this.
        if (translated) { link("films/ffmpeg", "libffmpeg.so"); link("films/ffprobe", "libffprobe.so") }
        // Intel emulators draw without a GPU and can need several seconds a frame.
        return if (inApp) runInApp(all) else run("libproject.so", all, if (translated) timeoutS * 4 else timeoutS)
    }
    fun ffmpeg(vararg args: String, timeoutS: Long = 300) =
        run("libffmpeg.so", listOf("-hide_banner", "-nostdin", "-y") + args, timeoutS)
    fun ffprobe(vararg args: String) = run("libffprobe.so", args.toList(), 120)

    private fun env(renderer: String) = mapOf(
        "HOME" to "$root/home", "TMPDIR" to "$root/tmp", "XDG_CACHE_HOME" to "$root/tmp", "PATH" to "$root/bin:/system/bin",
        "FONTCONFIG_FILE" to "$root/fonts.conf", "BLOODSHOT_PROJECT_RENDER" to File(libs, renderer).path)

    /** The engine can't be stopped from here, so there is no time limit. */
    private fun runInApp(args: List<String>): Result {
        for ((k, v) in env("librender_client.so") + mapOf("BLOODSHOT_RENDER_SOCKET" to SOCKET, "BLOODSHOT_CWD" to films.path)) Os.setenv(k, v, true)
        if (!serving) serving = Native.serve(SOCKET)
        val log = File(root, "tmp/in-app.txt")
        val cpu = CpuMeter(self = true)
        cpu.sample()
        val t0 = System.nanoTime()
        var code = 0
        val t = thread { code = Native.run(0, args.toTypedArray(), log.path) }
        while (t.isAlive) { t.join(250); cpu.sample() }
        val ms = (System.nanoTime() - t0) / 1_000_000
        return Result(code, ms, log.readText(), cpu.seconds() * 1000 / ms.coerceAtLeast(1))
    }

    private fun run(program: String, args: List<String>, timeoutS: Long): Result {
        val pb = ProcessBuilder(listOf(File(libs, program).path) + args).directory(films).redirectErrorStream(true)
        pb.environment().apply {
            remove("LD_PRELOAD"); remove("LD_LIBRARY_PATH"); remove("BLOODSHOT_RENDER_SOCKET"); remove("BLOODSHOT_CWD")
            putAll(env("libproject_render.so"))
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
        // A stuck encoder can leave a program that even a forced stop doesn't end; never wait on it forever.
        if (!done) {
            // Stopping the timeline tool alone would leave the renderer and encoder it started running.
            val started = descendants(p)
            p.destroyForcibly(); started.forEach(android.os.Process::killProcess)
            p.waitFor(10, TimeUnit.SECONDS)
        }
        val ms = (System.nanoTime() - t0) / 1_000_000
        reader.join(3000)
        val s = synchronized(text) { text.toString() }
        return Result(if (done) p.exitValue() else -999, ms, if (done) s else "timed out after ${timeoutS}s\n$s", cpu.seconds() * 1000 / ms.coerceAtLeast(1))
    }

    /** Every program started by [p], directly or not. Java hides the process number on Android, so it is read from the text. */
    private fun descendants(p: Process): List<Int> {
        val root = Regex("pid=(\\d+)").find(p.toString())?.groupValues?.get(1)?.toIntOrNull() ?: return emptyList()
        val parent = HashMap<Int, Int>()
        for (d in File("/proc").listFiles().orEmpty()) {
            val pid = d.name.toIntOrNull() ?: continue
            parent[pid] = runCatching { File(d, "stat").readText().substringAfterLast(") ").split(' ')[1].toInt() }.getOrNull() ?: continue
        }
        val found = mutableListOf(root)
        var i = 0
        while (i < found.size) { val at = found[i++]; found += parent.filter { it.value == at }.keys }
        return found.drop(1)
    }

    /** CPU time used by our child programs, and with [self] by this app, sampled from /proc. Slightly low for very short runs. */
    private class CpuMeter(private val self: Boolean = false) {
        private val me = android.os.Process.myPid()
        private val hz = Os.sysconf(OsConstants._SC_CLK_TCK).toDouble()
        private val first = HashMap<Int, Long>()
        private val last = HashMap<Int, Long>()
        fun sample() {
            for (d in File("/proc").listFiles().orEmpty()) {
                val pid = d.name.toIntOrNull() ?: continue
                if (pid == me && !self) continue
                val f = runCatching { File(d, "stat").readText().substringAfterLast(") ").split(' ') }.getOrNull() ?: continue
                val ticks = (f.getOrNull(11)?.toLongOrNull() ?: continue) + (f.getOrNull(12)?.toLongOrNull() ?: continue)
                first.putIfAbsent(pid, if (pid == me) ticks else 0); last[pid] = ticks
            }
        }
        fun seconds() = last.entries.sumOf { it.value - (first[it.key] ?: 0) } / hz
    }

    private companion object {
        val SOCKET = "studio.bloodshot.m0.${android.os.Process.myPid()}"
        @Volatile var serving = false
    }
}
