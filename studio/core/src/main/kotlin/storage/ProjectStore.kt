package studio.bloodshot.core.storage

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import studio.bloodshot.core.document.*
import studio.bloodshot.core.engine.EngineReply
import studio.bloodshot.core.engine.FilmEngine
import studio.bloodshot.core.sound.Sounds
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** One line of the films list. */
data class ProjectEntry(val id: String, val title: String, val canvas: Canvas, val shots: Int, val changedAt: String)

/** A quick list of films. The folders are the truth, so this can be thrown away and rebuilt at any time. */
interface ProjectIndex {
    fun all(): List<ProjectEntry>
    fun put(entry: ProjectEntry)
    fun remove(id: String)
    fun replaceAll(entries: List<ProjectEntry>)
}

/** An open film: its folder, its settings and its history. */
class Film internal constructor(val dir: File, val log: RevisionLog, project: Project, private val changed: (Film) -> Unit) {
    @Volatile var project: Project = project
        private set

    /** Changes the film's settings, shots, takes or assets. The picture itself changes only through [edit] and [undo]. */
    @Synchronized
    fun update(change: (Project) -> Project): Project {
        val new = change(project)
        require(new.id == project.id && new.headRevision == project.headRevision) { "the ID and the history can't be changed here" }
        require(new.rate == project.rate && new.canvas == project.canvas) { "the rate and the canvas belong to the film itself" }
        val known = layers(log.document)
        for (l in new.locks - project.locks) require(l == Project.KIT || new.shot(l) != null || l in known) { "there is nothing called $l to lock" }
        for (s in new.shots) for (c in s.clipIds) require(c in clips(log.document)) { "shot '${s.title}' uses an unknown clip $c" }
        save(new)
        return new
    }

    @Synchronized
    fun edit(base: String, requestId: String, author: String, summary: String, ops: JsonArray,
             check: (JsonObject, EngineReply) -> EditResult.Refused? = { _, _ -> null }) = settle(log.commit(base, requestId, author, summary, ops, check))

    @Synchronized
    fun undo(revisionId: String, requestId: String, author: String,
             check: (JsonObject, JsonObject, List<IntRange>) -> EditResult.Refused? = { _, _, _ -> null }) = settle(log.undo(revisionId, requestId, author, check))

    /** Saves a fixed copy of one version for a render worker, beside the film so that its files are found. */
    @Synchronized
    fun snapshot(revisionId: String = log.head.id): File? {
        val f = File(dir, "revision-$revisionId.json")
        if (!f.exists()) f.replaceWith((log.documentAt(revisionId) ?: return null).toString())
        return f
    }

    /** Saves a film that isn't part of the history, so that the director can see an edit before accepting it. [name] is the worker's name for it. */
    @Synchronized
    fun snapshot(name: String, film: JsonObject): File = File(dir, "revision-$name.json").also { it.replaceWith(film.toString()) }

    /** Shots whose frames changed go back to review, and clips that are gone leave their shots. */
    private fun settle(r: EditResult): EditResult {
        if (r is EditResult.Done && !r.repeated) {
            val clips = clips(log.document)
            save(project.copy(headRevision = r.revision.id, shots = project.shots.map { s ->
                val kept = s.copy(clipIds = s.clipIds.filter { it in clips })
                if (r.dirty.any { it.first < s.end && it.last >= s.start }) kept.edited() else kept
            }))
        }
        return r
    }

    private fun save(new: Project) {
        File(dir, ProjectStore.STUDIO).replaceWith(json.encodeToString(new) + "\n")
        project = new
        changed(this)
    }

    val length get() = length(log.document)

    companion object {
        /** In frames. */
        fun length(film: JsonObject) = film["clips"]?.jsonArray.orEmpty().maxOfOrNull { val c = it.jsonObject; c.getValue("at").jsonPrimitive.int + c.getValue("duration").jsonPrimitive.int } ?: 0
        internal val json = Json { prettyPrint = true; prettyPrintIndent = "  "; ignoreUnknownKeys = true }
        fun clips(film: JsonObject) = film["clips"]?.jsonArray.orEmpty().mapNotNullTo(LinkedHashSet()) { it.jsonObject["id"]?.jsonPrimitive?.content }
        /** Everything in a film that can be locked by name. */
        fun layers(film: JsonObject) = clips(film) + film["media"]?.jsonObject?.keys.orEmpty() + film["groups"]?.jsonObject?.keys.orEmpty()
    }
}

/** All films, one folder each under [root]. */
class ProjectStore(private val root: File, private val engine: FilmEngine, private val index: ProjectIndex) {
    private val open = ConcurrentHashMap<String, Film>()

    fun list() = index.all()

    fun create(title: String, rate: Int = 24, canvas: Canvas = Canvas(1920, 1080), film: JsonObject? = null): Film {
        val id = Ids.new()
        // Built under a hidden name first, so that a half-made film never shows up in the list.
        val tmp = File(root, ".new-$id")
        try {
            for (d in FOLDERS) check(File(tmp, d).mkdirs()) { "can't make the film's folder" }
            val doc = film ?: buildJsonObject {
                put("version", 1); putJsonArray("size") { add(canvas.width); add(canvas.height) }; put("rate", rate.toString())
                putJsonObject("media") {}; putJsonArray("clips") {}
            }
            require(doc["size"]?.jsonArray?.map { it.jsonPrimitive.int } == listOf(canvas.width, canvas.height) && doc["rate"]?.jsonPrimitive?.content == "$rate") { "the film's size or rate doesn't match" }
            val log = RevisionLog.create(tmp, engine, doc, if (film == null) "user" else "import", "New film")
            File(tmp, STUDIO).replaceWith(Film.json.encodeToString(Project(id, title, rate, canvas, log.head.id)) + "\n")
            check(tmp.renameTo(File(root, id))) { "can't put the film's folder in place" }
        } finally { if (tmp.exists()) tmp.deleteRecursively() }
        return open(id).also(::note)
    }

    fun open(id: String): Film {
        require(Ids.valid(id)) { "bad project ID" }
        return open.computeIfAbsent(id) {
            val dir = File(root, id)
            // Left behind by an earlier run of the app. Workers end with the app, so nothing uses them.
            dir.listFiles().orEmpty().filter { Regex("(revision-|ops|check).*\\.json(\\.tmp)?").matches(it.name) }.forEach { it.delete() }
            Sounds(dir).complete()
            val log = RevisionLog.open(dir, engine)
            val p = runCatching { Film.json.decodeFromString<Project>(File(dir, STUDIO).readText()) }.getOrElse { throw DamagedFilm("studio.json can't be read") }
            // The history is written first, so it wins if the app stopped in between.
            Film(dir, log, p.copy(headRevision = log.head.id), ::note)
        }
    }

    /** Only the director deletes a film; no AI tool reaches this. */
    fun delete(id: String) {
        require(Ids.valid(id)) { "bad project ID" }
        index.remove(id)
        open.remove(id)
        val gone = File(root, ".gone-$id")
        if (File(root, id).renameTo(gone)) gone.deleteRecursively()
    }

    /** Makes the list again from the folders. Returns the films that can't be opened, with the reason. */
    fun rebuild(): Map<String, String> {
        root.listFiles().orEmpty().filter { it.name.startsWith(".gone-") || it.name.startsWith(".new-") }.forEach { it.deleteRecursively() }
        val bad = LinkedHashMap<String, String>()
        index.replaceAll(root.listFiles().orEmpty().filter { it.isDirectory && Ids.valid(it.name) }.sortedBy { it.name }.mapNotNull { d ->
            runCatching { entry(open(d.name)) }.getOrElse { bad[d.name] = it.message ?: "unknown"; null }
        })
        return bad
    }

    private fun note(f: Film) = index.put(entry(f))
    private fun entry(f: Film) = ProjectEntry(f.project.id, f.project.title, f.project.canvas, f.project.shots.size, f.log.head.createdAt)

    companion object {
        const val STUDIO = "studio.json"
        internal val FOLDERS = listOf("media", "proxies", "takes", "renders")
    }
}
