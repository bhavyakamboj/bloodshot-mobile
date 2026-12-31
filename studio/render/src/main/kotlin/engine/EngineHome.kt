package studio.bloodshot.engine

import android.content.Context
import android.os.Build
import android.system.Os
import java.io.File

/** Where one process keeps the engine's working files. [slot] keeps processes out of each other's way. */
class EngineHome(private val ctx: Context, slot: String) {
    private val libs = File(ctx.applicationInfo.nativeLibraryDir)
    private val root = File(ctx.noBackupFilesDir, "engine/$slot")
    val tmp = File(root, "tmp")
    val timelineTool = File(libs, "libproject.so").path

    init {
        for (d in listOf("fonts", "home", "tmp", "bin")) File(root, d).mkdirs()
        for (name in ctx.assets.list("fonts").orEmpty()) {
            val bytes = ctx.assets.open("fonts/$name").use { it.readBytes() }
            File(root, "fonts/$name").let { if (it.length() != bytes.size.toLong()) it.writeBytes(bytes) }
        }
        linkPrograms(File(root, "bin"))
        File(root, "fonts.conf").writeText("<?xml version=\"1.0\"?><!DOCTYPE fontconfig SYSTEM \"fonts.dtd\"><fontconfig>" +
            "<dir>$root/fonts</dir><cachedir>$tmp/fc</cachedir></fontconfig>")
    }

    /** What the engine needs to know, for a program or, through [Native.setenv], for this process. */
    fun env(renderer: String = "libproject_render.so") = mapOf("HOME" to "$root/home", "TMPDIR" to "$tmp", "XDG_CACHE_HOME" to "$tmp",
        "PATH" to "$root/bin:/system/bin", "FONTCONFIG_FILE" to "$root/fonts.conf", "BLOODSHOT_PROJECT_RENDER" to File(libs, renderer).path)

    /** Intel emulators run our ARM code through a translator and have no video encoder. */
    val emulated = Build.SUPPORTED_ABIS.any { it.startsWith("x86") }

    /** Runs FFmpeg or FFprobe in [dir] and gives its exit code and output. */
    fun run(program: String, dir: File, vararg args: String): Pair<Int, String> {
        val p = ProcessBuilder(File(libs, "lib$program.so").path, *args).directory(dir).redirectErrorStream(true).apply { environment().putAll(env()) }.start()
        p.outputStream.close()
        val text = p.inputStream.bufferedReader().readText()
        return p.waitFor() to text
    }

    /** Intel emulators find the programs only by a short name in the folder the engine works in. Phones don't need this. */
    fun beside(film: File) { if (emulated) linkPrograms(film) }

    // The library folder's path changes with every install, so links are remade each time.
    private fun linkPrograms(dir: File) = listOf("ffmpeg", "ffprobe").forEach {
        val f = File(dir, it); f.delete(); runCatching { Os.symlink(File(libs, "lib$it.so").path, f.path) }
    }
}

/** Every program started by process [root], directly or not. */
fun descendants(root: Int): List<Int> {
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
