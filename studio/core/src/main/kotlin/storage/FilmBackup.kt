package studio.bloodshot.core.storage

import studio.bloodshot.core.document.Ids
import studio.bloodshot.core.sound.Sounds
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One film in one file: its whole history, settings and added files, without videos and other things that can be made again. */
object FilmBackup {
    private const val MARK = "bloodshot-film.txt"
    private const val SENT = "sent.json"
    private val MADE = Regex("(revision-|ops|check).*\\.json(\\.tmp)?|.*\\.tmp|\\..*")
    private const val MOST_FILES = 20_000
    private const val MOST_BYTES = 20_000_000_000L

    /** [sent]: what was sent to assistants about this film, as JSON, so that their replies still fit. */
    fun write(film: Film, sent: String, to: OutputStream) = synchronized(film) {
        ZipOutputStream(to.buffered()).use { z ->
            fun put(name: String, from: InputStream) { z.putNextEntry(ZipEntry(name)); from.use { it.copyTo(z) }; z.closeEntry() }
            put(MARK, "1 ${film.project.id}\n".byteInputStream()); put(SENT, sent.byteInputStream())
            film.dir.walkTopDown().onEnter { it == film.dir || !(it.parentFile == film.dir && it.name in setOf("renders", "proxies")) && !it.name.startsWith(".") }
                // Sounds are made again from their descriptions.
                .filter { it.isFile && !Sounds.isSound(it.relativeTo(film.dir).invariantSeparatorsPath) && !(it.parentFile == film.dir && MADE.matches(it.name)) }.sortedBy { it.path }
                .forEach { put("film/" + it.relativeTo(film.dir).invariantSeparatorsPath, it.inputStream()) }
        }
    }

    class Restored(val id: String, val sent: String)

    /** Puts a film back under [root]. Returns null if it is already there; that one is never touched. The list must be rebuilt afterwards. */
    fun read(from: InputStream, root: File): Restored? {
        val tmp = File(root, ".new-${Ids.new()}"); var id = ""; var sent = "[]"; var left = MOST_BYTES; var files = 0
        try {
            check(tmp.mkdirs()) { "can't make the film's folder" }
            ZipInputStream(from.buffered()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    if (e.isDirectory) continue
                    require(++files <= MOST_FILES) { "this backup has too many files" }
                    when {
                        files == 1 -> {
                            require(e.name == MARK) { "this isn't a film backup" }
                            val w = z.readNBytes(200).decodeToString().trim().split(" "); require(w.size == 2 && w[0] == "1") { "this backup is from a newer version" }
                            id = w[1]; require(Ids.valid(id)) { "this isn't a film backup" }
                            if (File(root, id).exists()) return null
                        }
                        e.name == SENT -> sent = z.readNBytes(20_000_000).decodeToString()
                        e.name.startsWith("film/") -> {
                            val f = File(tmp, e.name.removePrefix("film/"))
                            require(f.canonicalPath.startsWith(tmp.canonicalPath + File.separator)) { "this backup has a bad file name" }
                            f.parentFile!!.mkdirs()
                            f.outputStream().use { o -> val b = ByteArray(1 shl 16); while (true) { val n = z.read(b); if (n < 0) break; left -= n; require(left >= 0) { "this backup is too big" }; o.write(b, 0, n) } }
                        }
                    }
                }
            }
            require(id.isNotEmpty() && File(tmp, ProjectStore.STUDIO).exists()) { "this isn't a film backup" }
            for (d in ProjectStore.FOLDERS) File(tmp, d).mkdirs()
            check(tmp.renameTo(File(root, id))) { "can't put the film's folder in place" }
            return Restored(id, sent)
        } finally { if (tmp.exists()) tmp.deleteRecursively() }
    }
}
