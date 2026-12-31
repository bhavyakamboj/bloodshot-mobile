package studio.bloodshot.core.document

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import studio.bloodshot.core.engine.EngineReply
import studio.bloodshot.core.engine.FilmEngine
import studio.bloodshot.core.storage.*
import java.io.File
import java.io.RandomAccessFile
import java.time.Instant

/** One change to a film. */
@Serializable
data class Revision(
    val id: String,
    val parentId: String?,
    /** `user`, `ai:<connectionId>` or `import`. */
    val author: String,
    /** What changed, in plain words. */
    val summary: String,
    /** The engine's edit operations, and the engine's own operations that take them back. */
    val ops: JsonArray,
    val undoOps: JsonArray,
    /** Unique in the film. Sending the same one again changes nothing. */
    val requestId: String,
    val createdAt: String,
    /** The engine's fingerprint of the film after this change, and the SHA-256 of project.json. */
    val film: String,
    val file: String,
) {
    init {
        require(author == "user" || author == "import" || Regex("ai:.+").matches(author)) { "unknown author" }
        require(summary.isNotBlank() && summary.length <= 200) { "a summary needs 1 to 200 characters" }
        require(requestId.isNotBlank() && requestId.length <= 100) { "a request ID needs 1 to 100 characters" }
    }
}

/** What happened to an edit. */
sealed interface EditResult {
    /** [repeated]: this request was already done, and nothing changed now. [dirty]: frames whose picture or sound changed. */
    data class Done(val revision: Revision, val repeated: Boolean = false, val dirty: List<IntRange> = emptyList()) : EditResult
    /** The film changed after the editor last read it. */
    data class Stale(val head: String) : EditResult
    data class Refused(val code: String, val message: String, val at: String? = null) : EditResult
}

/**
 * A film's edit history: `revisions.jsonl` only ever grows, and `project.json` is the film after the last line.
 * An edit is saved in three steps (new film beside the old one, line in the log, new film over the old one), and
 * [open] finishes or drops an edit that was cut off between them.
 */
class RevisionLog private constructor(private val dir: File, private val engine: FilmEngine, private val all: MutableList<Revision>) {
    private val film = File(dir, FILM)
    private val next = File(dir, "$FILM.next")
    private val log = File(dir, LOG)

    val revisions: List<Revision> @Synchronized get() = all.toList()
    val head: Revision @Synchronized get() = all.last()
    val document: JsonObject @Synchronized get() = Json.parseToJsonElement(film.readText()).jsonObject

    @Synchronized
    fun repeated(requestId: String) = all.firstOrNull { it.requestId == requestId }?.let { EditResult.Done(it, repeated = true) }

    /**
     * Applies [ops] if the film is still at [base]. All of them succeed or none do.
     * [allow] sees the accepted result before it is saved and can still refuse it.
     */
    @Synchronized
    fun commit(base: String, requestId: String, author: String, summary: String, ops: JsonArray,
               allow: (before: JsonObject, reply: EngineReply) -> EditResult.Refused? = { _, _ -> null }): EditResult {
        repeated(requestId)?.let { return it }
        if (base != head.id) return EditResult.Stale(head.id)
        return when (val t = attempt(ops, allow)) {
            is Attempt.No -> t.why
            is Attempt.Yes -> save(t.reply.film, revision(author, summary, ops, t.reply.undo, requestId, t.reply.revision), t.reply.dirty)
        }
    }

    sealed interface Attempt { class Yes(val reply: EngineReply) : Attempt; class No(val why: EditResult.Refused) : Attempt }

    /** What [ops] would do to the film as it is now. Saves nothing. */
    @Synchronized
    fun attempt(ops: JsonArray, allow: (before: JsonObject, reply: EngineReply) -> EditResult.Refused? = { _, _ -> null }): Attempt {
        if (ops.isEmpty()) return Attempt.No(EditResult.Refused("invalid", "there is nothing to change", "ops"))
        // The engine's undo starts with a guard on an exact film; from an editor that would be a second, hidden base.
        ops.forEachIndexed { i, op -> if ((op as? JsonObject)?.get("op") == JsonPrimitive("guard")) return Attempt.No(EditResult.Refused("invalid", "guard isn't an edit", "ops[$i].op")) }
        val r = engine.tryEdit(film, ops)
        if (!r.ok) return Attempt.No(refused(r))
        allow(document, r)?.let { return Attempt.No(it) }
        return Attempt.Yes(r)
    }

    /** Takes back [revisionId] and everything after it, as one new revision. Undoing that revision brings it all back. */
    @Synchronized
    fun undo(revisionId: String, requestId: String, author: String,
             allow: (before: JsonObject, after: JsonObject, dirty: List<IntRange>) -> EditResult.Refused? = { _, _, _ -> null }): EditResult {
        repeated(requestId)?.let { return it }
        val i = all.indexOfFirst { it.id == revisionId }
        if (i < 0) return EditResult.Refused("invalid", "there is no such revision", "revision")
        if (i == 0) return EditResult.Refused("invalid", "the first revision can't be undone", "revision")
        val ops = wayBackTo(i - 1)
        val r = engine.tryEdit(film, ops)
        if (!r.ok) return refused(r)
        check(r.revision == all[i - 1].film) { "undo didn't restore the earlier film" }
        allow(document, r.film, r.dirty)?.let { return it }
        val what = if (i == all.lastIndex) all[i].summary else "${all.size - i} changes"
        return save(r.film, revision(author, "Undo: $what".take(200), ops, r.undo, requestId, r.revision), r.dirty)
    }

    /** The film as it was after [revisionId], for rendering a fixed version. Null if there is no such revision. */
    @Synchronized
    fun documentAt(revisionId: String): JsonObject? {
        val i = all.indexOfFirst { it.id == revisionId }
        if (i < 0) return null
        if (i == all.lastIndex) return document
        val r = engine.tryEdit(film, wayBackTo(i))
        check(r.ok && r.revision == all[i].film) { "can't go back to an earlier version: ${if (r.ok) "the result differs" else r.message}" }
        return r.film
    }

    /** The engine's opinion of the film, or of an earlier version of it. Null if there is no such revision. */
    @Synchronized
    fun validate(revisionId: String = head.id): EngineReply? {
        val doc = documentAt(revisionId) ?: return null
        if (revisionId == head.id) return engine.validate(film)
        val f = File.createTempFile("check", ".json", dir) // beside the film, so that its files are found
        try { f.writeText(format(doc)); return engine.validate(f) } finally { f.delete() }
    }

    /** Operations that turn the newest film into the one after revision [i]. The engine allows its guard only at the start. */
    private fun wayBackTo(i: Int) = JsonArray(all.drop(i + 1).asReversed().flatMap { it.undoOps }
        .filterIndexed { n, op -> n == 0 || op.jsonObject["op"] != JsonPrimitive("guard") })

    private fun revision(author: String, summary: String, ops: JsonArray, undo: JsonArray, requestId: String, print: String) =
        Revision(Ids.new(), head.id, author, summary, ops, undo, requestId, Instant.now().toString(), print, "")

    private fun save(after: JsonObject, r: Revision, dirty: List<IntRange>): EditResult {
        val text = format(after)
        val done = r.copy(file = sha256(text.toByteArray()))
        next.writeSafely(text)
        log.writeSafely(Json.encodeToString(done) + "\n", append = true)
        next.moveOver(film)
        all += done
        return EditResult.Done(done, dirty = dirty)
    }

    private fun refused(r: EngineReply): EditResult.Refused {
        // The engine names the faulty operation at the start of its message.
        val at = Regex("^(ops\\[\\d+])").find(r.message)?.value ?: r.field
        return EditResult.Refused(r.code, r.message.removePrefix("$at: "), at)
    }

    companion object {
        const val FILM = "project.json"
        const val LOG = "revisions.jsonl"
        private val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }
        private fun format(film: JsonObject) = pretty.encodeToString(film) + "\n"

        /** Starts the history of a new film in the empty folder [dir]. */
        fun create(dir: File, engine: FilmEngine, film: JsonObject, author: String, summary: String): RevisionLog {
            val f = File(dir, FILM)
            check(!f.exists()) { "there is already a film in this folder" }
            f.writeSafely(format(film))
            val r = engine.validate(f)
            if (!r.ok) { f.delete(); throw IllegalArgumentException("the engine refused the new film: ${r.message}") }
            val id = Ids.new()
            val first = Revision(id, null, author, summary, JsonArray(emptyList()), JsonArray(emptyList()), id, Instant.now().toString(), r.revision, sha256(f.readBytes()))
            File(dir, LOG).writeSafely(Json.encodeToString(first) + "\n")
            return RevisionLog(dir, engine, mutableListOf(first))
        }

        fun open(dir: File, engine: FilmEngine): RevisionLog {
            val all = readLog(File(dir, LOG))
            val film = File(dir, FILM); val next = File(dir, "$FILM.next")
            fun File.holds(r: Revision) = exists() && sha256(readBytes()) == r.file
            if (!film.holds(all.last())) {
                if (next.holds(all.last())) next.moveOver(film)
                else throw DamagedFilm("project.json was changed outside the studio, or is damaged")
            }
            next.delete()
            return RevisionLog(dir, engine, all)
        }

        private fun readLog(log: File): MutableList<Revision> {
            val text = log.readText()
            // Only the last line can be cut off, when the app stopped while writing it. Its film was never put in place.
            val whole = text.substring(0, text.lastIndexOf('\n') + 1)
            val all = whole.lines().filter { it.isNotEmpty() }.mapIndexedTo(mutableListOf()) { i, line ->
                runCatching { Json.decodeFromString<Revision>(line) }.getOrElse { throw DamagedFilm("line ${i + 1} of the edit history can't be read") }
            }
            if (all.isEmpty()) throw DamagedFilm("the edit history is empty")
            all.zipWithNext { a, b -> if (b.parentId != a.id) throw DamagedFilm("the edit history has a gap") }
            if (whole.length < text.length) RandomAccessFile(log, "rw").use { it.setLength(whole.toByteArray().size.toLong()); it.fd.sync() }
            return all
        }
    }
}

class DamagedFilm(message: String) : Exception(message)
