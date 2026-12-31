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

    data class Result(val code: Int, val ms: Long, val text: String, val cores: Double, val why: String = "") {
        val ok get() = code == 0
        /** The engine's own answer, or the last lines of output. */
        val brief get() = why.ifEmpty { text.lines().lastOrNull { it.startsWith("{") } ?: text.takeLast(700) }.take(1800)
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

    /**
     * The engine can't be stopped from here. If a run takes longer than [IN_APP_LIMIT_S], this ends the programs it
     * started, which may free it, and reports what every thread was waiting for. After that this process can't draw again.
     */
    private fun runInApp(args: List<String>): Result {
        check(!stuck) { "an earlier film is still stuck in this app; close the app and open it again" }
        for ((k, v) in env("librender_client.so") + mapOf("BLOODSHOT_RENDER_SOCKET" to SOCKET, "BLOODSHOT_CWD" to films.path)) Native.setenv(k, v)
        if (!serving) serving = Native.serve(SOCKET)
        val log = File(root, "tmp/in-app.txt")
        val cpu = CpuMeter(self = true)
        cpu.sample()
        val t0 = System.nanoTime()
        val code = java.util.concurrent.atomic.AtomicInteger(-999)
        val t = thread { code.set(Native.run(0, args.toTypedArray(), log.path)) }
        val limit = IN_APP_LIMIT_S * (if (translated) 20 else 1)
        fun waited() = (System.nanoTime() - t0) / 1_000_000_000
        while (t.isAlive && waited() < limit) { t.join(250); cpu.sample() }
        var why = ""
        if (t.isAlive) {
            why = "stuck after ${limit}s\n" + waits()
            descendants(android.os.Process.myPid()).forEach(android.os.Process::killProcess)
            t.join(10_000)
            stuck = t.isAlive
            why += if (stuck) "\nstill stuck after ending FFmpeg" else "\nended once FFmpeg was ended"
        }
        val ms = (System.nanoTime() - t0) / 1_000_000
        val text = runCatching { log.readText() }.getOrDefault("")
        return if (why.isEmpty()) Result(code.get(), ms, text, cpu.seconds() * 1000 / ms.coerceAtLeast(1))
        else Result(-999, ms, why + "\n" + text.takeLast(300), cpu.seconds() * 1000 / ms.coerceAtLeast(1), why)
    }

    /** What the engine's threads, and the programs it started, are waiting for. */
    private fun waits(): String {
        fun state(d: File) = runCatching {
            val stat = File(d, "stat").readText()
            stat.substringAfter('(').substringBeforeLast(')') + ":" + stat.substringAfterLast(") ").take(1) + ":" +
                runCatching { File(d, "syscall").readText().substringBefore(' ').trim() }.getOrDefault("?") + ":" +
                runCatching { File(d, "wchan").readText().trim() }.getOrDefault("?")
        }.getOrDefault("gone")
        val mine = File("/proc/self/task").listFiles().orEmpty().map(::state).groupingBy { it }.eachCount().map { "${it.value}x ${it.key}" }
        val theirs = descendants(android.os.Process.myPid()).map { state(File("/proc/$it")) }
        return "programs: $theirs\nthreads: $mine"
    }

    /** What this app holds now. A number that keeps growing over a long test is a leak. */
    fun held(): Array<Pair<String, Any?>> {
        val status = runCatching { File("/proc/self/status").readLines() }.getOrDefault(emptyList())
        fun field(n: String) = status.firstOrNull { it.startsWith("$n:") }?.filter(Char::isDigit)?.toLongOrNull()
        val mem = android.os.Debug.MemoryInfo().also(android.os.Debug::getMemoryInfo)
        return arrayOf("memoryMB" to field("VmRSS")?.div(1024), "graphicsMB" to mem.getMemoryStat("summary.graphics")?.toLongOrNull()?.div(1024),
            "threads" to field("Threads"), "files" to File("/proc/self/fd").list()?.size)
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
            val started = pidOf(p)?.let(::descendants).orEmpty()
            p.destroyForcibly(); started.forEach(android.os.Process::killProcess)
            p.waitFor(10, TimeUnit.SECONDS)
        }
        val ms = (System.nanoTime() - t0) / 1_000_000
        reader.join(3000)
        val s = synchronized(text) { text.toString() }
        return Result(if (done) p.exitValue() else -999, ms, if (done) s else "timed out after ${timeoutS}s\n$s", cpu.seconds() * 1000 / ms.coerceAtLeast(1))
    }

    /** Java hides the process number on Android, so it is read from the text. */
    private fun pidOf(p: Process) = Regex("pid=(\\d+)").find(p.toString())?.groupValues?.get(1)?.toIntOrNull()

    /** Every program started by [root], directly or not. */
    private fun descendants(root: Int): List<Int> {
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

    companion object {
        private val SOCKET = "studio.bloodshot.m0.${android.os.Process.myPid()}"
        private const val IN_APP_LIMIT_S = 90L  // the slowest sample film takes 5 to 8 seconds on a phone
        @Volatile private var serving = false
        @Volatile var stuck = false
            private set
    }
}
