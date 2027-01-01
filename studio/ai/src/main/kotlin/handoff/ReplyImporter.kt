package studio.bloodshot.ai.handoff

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.*
import studio.bloodshot.core.document.Coverage
import studio.bloodshot.core.storage.Film
import studio.bloodshot.core.tools.*
import java.security.MessageDigest

/** What a reply from an assistant app turned out to be. Nothing here has changed the film yet. */
sealed interface Reply {
    /** [changes]: what it does, in plain words. [older]: the film changed since it was sent, and the edit still fits. */
    class Ready(val packet: Packet, val requestId: String, val summary: String, val ops: JsonArray, val changes: List<String>, val after: JsonObject, val dirty: List<IntRange>, val older: Boolean,
        /** Something that will look wrong but can be applied, and a message that asks the assistant to repair it. */
        val warning: String? = null, val repair: String? = null) : Reply
    class AlreadyDone(val packet: Packet) : Reply
    /** [correction]: a message to send back to the assistant, or null when that wouldn't help. */
    class Problem(val packet: Packet?, val message: String, val correction: String? = null, val sendAgain: Boolean = false) : Reply
}

class ReplyImporter(private val log: PacketLog, private val tools: (filmId: String) -> Pair<Film, StudioTools>?) {
    /** [openFilm]: the film on screen, used when the reply lost its packet ID. */
    fun read(text: String, openFilm: String? = null): Reply {
        val found = blocks(text)
        val last = log.latest(openFilm)
        if (found.isEmpty()) return if (CUT_OFF.containsMatchIn(text)) Reply.Problem(last, "The edit in this reply is cut off or damaged.", correction(last, "Your edit block was incomplete or not valid JSON."))
            else Reply.Problem(last, "There is no edit in this text. Copy the assistant's whole reply, or only its code block.", correction(last, "Your reply had no edit block."))
        if (found.size > 1) return Reply.Problem(last, "This text has ${found.size} different edits. Copy only the one you want.")
        val b = found.single()
        val id = b.text("packetId")
        val p = if (id == null) last else log.find(id)
        if (p == null || openFilm != null && p.film != openFilm)
            return Reply.Problem(p, if (p == null) "This edit doesn't belong to a film on this device." else "This edit belongs to another film.")
        val (film, tools) = tools(p.film) ?: return Reply.Problem(p, "The film this edit belongs to was deleted.")
        if (b.text("packet")?.let { it != "studio.packet/1" } == true) return Reply.Problem(p, "This edit uses a format the studio doesn't know.")
        val ops = b["ops"] as? JsonArray ?: return Reply.Problem(p, "The edit has no list of operations.", correction(p, "The block needs an `ops` list."))
        // The same packet may bring several edits, when the chat goes on. Each one counts once.
        val request = p.id + ":" + MessageDigest.getInstance("SHA-256").digest(ops.toString().toByteArray()).take(8).joinToString("") { "%02x".format(it) }
        if (film.log.repeated(request) != null) return Reply.AlreadyDone(p)
        val old = film.log.head.id != p.base && film.log.revisions.takeLastWhile { it.id != p.base }.any { !it.requestId.startsWith(p.id) }
        return when (val r = tools.preview(p.app.caller, ops)) {
            is StudioTools.Preview.Ready -> {
                val rate = film.project.rate.toDouble(); fun black(f: JsonObject) = Coverage.gaps(f, Film.length(f))
                val gaps = black(r.after).takeIf { it != black(r.before) }.orEmpty().take(6)
                val times = gaps.joinToString(" and ") { "%.1f to %.1f s".format(java.util.Locale.ROOT, it.first / rate, (it.last + 1) / rate) }
                Reply.Ready(p, request, b.text("summary")?.trim()?.take(200)?.ifEmpty { null } ?: "Edit from ${p.app.label}", ops, Changes.describe(r.before, r.after, r.changes), r.after, r.dirty, old,
                    if (gaps.isEmpty()) null else "The picture is black from $times.",
                    if (gaps.isEmpty()) null else correction(p, "In your edit the picture is black in frames ${gaps.joinToString { "${it.first} to ${it.last}" }} (no background fills it, or something black covers it). Unless I asked for that, let each scene's background start exactly where the last one ends or overlap it, and make moving backgrounds larger than the picture."))
            }
            is StudioTools.Preview.Refused -> {
                val e = r.error; val where = e.at?.let { " ($it)" } ?: ""
                when {
                    e.code == Code.LOCKED -> Reply.Problem(p, "Not possible: ${e.message}.", correction(p, "${e.message}. Leave that as it is and find another way."))
                    old -> Reply.Problem(p, "The film changed after you sent it, and this edit no longer fits: ${e.message}$where.", sendAgain = true)
                    else -> Reply.Problem(p, "The edit has a mistake: ${e.message}$where.", correction(p, "The app refused the edit: ${e.message}$where." + (e.hint?.let { " $it" } ?: "")))
                }
            }
        }
    }

    /** Applies a reply the director accepted, through the same checks as every AI edit. */
    fun accept(r: Reply.Ready): ToolReply {
        val (film, tools) = tools(r.packet.film) ?: error("the film was deleted")
        return tools.call(r.packet.app.caller, "apply_edits", buildJsonObject {
            put("base", film.log.head.id); put("requestId", r.requestId); put("summary", r.summary); put("ops", r.ops)
        })
    }

    private fun correction(p: Packet?, problem: String) = p?.let {
        "$problem Nothing was changed. Please send the complete corrected edit again as exactly one ```bloodshot-edit block of valid JSON, with \"packet\":\"studio.packet/1\", \"packetId\":\"${it.id}\", \"base\":\"${it.base}\", \"summary\" and \"ops\"."
    }

    private fun JsonObject.text(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull

    companion object {
        private val CUT_OFF = Regex("bloodshot-edit|\"packetId\"|\"ops\"")
        @OptIn(ExperimentalSerializationApi::class) private val lenient = Json { allowTrailingComma = true; allowComments = true }

        /** Every different edit in [text], with or without its tag, among any other words. */
        internal fun blocks(text: String): List<JsonObject> {
            val all = LinkedHashSet<JsonObject>()
            var i = text.indexOf('{')
            while (i >= 0) {
                val end = close(text, i)
                val o = if (end < 0) null else parse(text.substring(i, end + 1))
                if (o != null && "ops" in o) all += o
                // Skip what was read, or look inside something that wasn't an edit.
                i = text.indexOf('{', if (o != null && "ops" in o) end + 1 else i + 1)
            }
            return all.toList()
        }

        private fun parse(s: String): JsonObject? {
            fun attempt(t: String) = runCatching { lenient.parseToJsonElement(t) as? JsonObject }.getOrNull()
            // Some keyboards and apps turn straight quotes into curly ones and spaces into no-break spaces.
            return attempt(s) ?: attempt(s.replace('\u00A0', ' ').replace(Regex("[\u201C\u201D\u201E]"), "\""))
        }

        /** The bracket that closes the one at [from], or -1. */
        private fun close(s: String, from: Int): Int {
            var depth = 0; var quoted = false; var i = from
            while (i < s.length) {
                val c = s[i]
                if (quoted) { if (c == '\\') i++ else if (c == '"') quoted = false }
                else when (c) { '"' -> quoted = true; '{' -> depth++; '}' -> if (--depth == 0) return i }
                i++
            }
            return -1
        }
    }
}
