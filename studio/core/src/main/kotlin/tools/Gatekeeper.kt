package studio.bloodshot.core.tools

import kotlinx.serialization.json.*
import studio.bloodshot.core.document.*
import studio.bloodshot.core.sound.BadSound
import studio.bloodshot.core.sound.Sounds
import studio.bloodshot.core.storage.Film
import studio.bloodshot.core.storage.sha256

enum class Tier { FULL, REDUCED }

/** The AI behind a tool call. The app fills this in from the connection's settings, never from the call itself. */
data class Caller(
    val connectionId: String,
    val tier: Tier = Tier.FULL,
    /** What it sees leaves the device. */
    val cloud: Boolean = true,
    /** It reaches the studio from outside, through a Live Session. */
    val connector: Boolean = false,
) { val author get() = "ai:$connectionId" }

/** The error codes of contracts/studio-tools.md. */
enum class Code { STALE_BASE, INVALID_OP, UNSUPPORTED, LOCKED, MISSING_ASSET, NEEDS_CONFIRMATION, DECLINED, LIMIT_REACHED, STUDIO_OFFLINE;
    val text = name.lowercase()
}

class ToolError(val code: Code, message: String, val at: String? = null, val hint: String? = null) : Exception(message) {
    fun json() = buildJsonObject {
        put("ok", false); put("code", code.text); put("message", message); at?.let { put("at", it) }; hint?.let { put("hint", it) }
    }
}

/** Questions only the director can answer. The app's screens call [pending] and [answer]; no tool does. */
class Confirmations {
    data class Question(val id: String, val caller: Caller, val tool: String, val args: JsonObject)
    private enum class Answer { WAITING, YES, NO }
    private class Entry(val question: Question, var answer: Answer)
    private val all = LinkedHashMap<String, Entry>()

    @Synchronized fun pending() = all.values.filter { it.answer == Answer.WAITING }.map { it.question }
    @Synchronized fun answer(id: String, yes: Boolean) {
        val e = all.values.firstOrNull { it.question.id == id && it.answer == Answer.WAITING } ?: error("this question was already answered")
        e.answer = if (yes) Answer.YES else Answer.NO
    }

    /** Passes only if the director said yes to exactly this, for this [version] of the film. One yes covers one use. */
    @Synchronized
    internal fun require(caller: Caller, tool: String, args: JsonObject, version: String = "") {
        val key = sha256("${caller.connectionId}\n$tool\n$version\n${sorted(args)}".toByteArray())
        when (all.getOrPut(key) { Entry(Question(Ids.new(), caller, tool, args), Answer.WAITING) }.answer) {
            Answer.YES -> all.remove(key)
            Answer.NO -> throw ToolError(Code.DECLINED, "the director said no", hint = "Don't ask again unless you change the request.")
            Answer.WAITING -> throw ToolError(Code.NEEDS_CONFIRMATION, "waiting for the director to answer on the device", hint = "Send the same call again after they answer.")
        }
    }

    /** The director asked for something new, so an earlier no doesn't stand any more. */
    @Synchronized internal fun forgetNo() { all.values.removeIf { it.answer == Answer.NO } }

    private fun sorted(v: JsonElement): JsonElement = when (v) {
        is JsonObject -> JsonObject(v.toSortedMap().mapValues { sorted(it.value) })
        is JsonArray -> JsonArray(v.map(::sorted))
        else -> v
    }
}

/**
 * Stands between every AI and the film, on the device. Nothing the AI sends can turn a check off.
 * [unsupported] holds what this device's engine can't do: an operation, generator or effect name, and why.
 */
class Gatekeeper(
    val film: Film,
    val confirmations: Confirmations = Confirmations(),
    private val unsupported: Map<String, String> = emptyMap(),
    /** After its first look, how many corrections an AI may look at for one request of the director's. */
    private val corrections: Int = 3,
    private val liveSession: () -> Boolean = { false },
) {
    private val looked = HashSet<String>()

    /** The director sent a new message, so the correction limit starts again. */
    @Synchronized fun newRequest() { looked.clear(); confirmations.forgetNo() }

    /** The checks that don't depend on what the tool does. */
    fun admit(caller: Caller, tool: String, args: JsonObject) {
        if (caller.connector && !liveSession()) throw ToolError(Code.STUDIO_OFFLINE, "the Live Session is off", hint = "Ask the director to turn it on in the studio.")
        val t = Schema.tools[tool] ?: throw ToolError(Code.INVALID_OP, "there is no such tool", "tool")
        if (caller.tier == Tier.REDUCED && t.getValue("tier") != JsonPrimitive("reduced")) throw ToolError(Code.UNSUPPORTED, "this tool isn't open to this AI", "tool")
        t["later"]?.let { throw ToolError(Code.UNSUPPORTED, "this tool isn't part of this version of the studio", "tool") }
        Schema.inputs.getValue(tool).check(args)?.let { throw ToolError(Code.INVALID_OP, it.message, it.at.ifEmpty { null }) }
    }

    /** Looking again at the same revision isn't a new correction. */
    @Synchronized fun look(revision: String) {
        if (revision !in looked && looked.size > corrections) throw ToolError(Code.LIMIT_REACHED, "that was the last correction for this request", hint = "Tell the director what still needs work.")
        looked += revision
    }

    fun asset(handle: String, at: String): Asset {
        val a = film.project.asset(handle) ?: throw ToolError(Code.MISSING_ASSET, "there is no file called @$handle", at, "Use list_assets.")
        if (a.state != AssetState.READY) throw ToolError(Code.MISSING_ASSET, "@$handle isn't ready to use", at)
        return a
    }

    /** Checks operations from an AI and puts real files in place of their handles. */
    fun operations(caller: Caller, ops: JsonArray) = JsonArray(ops.mapIndexed { i, e ->
        val op = e.jsonObject; val name = op.getValue("op").jsonPrimitive.content; val at = "ops[$i]"
        if (name !in OPS) throw ToolError(Code.INVALID_OP, "there is no such operation", "$at.op")
        if (caller.tier == Tier.REDUCED) simple(name, op, at)
        if (name == "sound") return@mapIndexed sound(op, at)
        if (name == "media") {
            if ("path" !in op) throw ToolError(Code.UNSUPPORTED, "only files from the film's list can be used", at, "Give path as asset:@handle.")
            if ((op["path"] as? JsonPrimitive)?.content?.startsWith(ASSET) != true) throw notAFile("$at.path")
        }
        translate(op, null, at) as JsonObject
    })

    /** `sound` is the studio's own operation: it makes the sound and gives the engine the file. */
    private fun sound(op: JsonObject, at: String): JsonObject {
        val id = (op["id"] as? JsonPrimitive)?.contentOrNull ?: throw ToolError(Code.INVALID_OP, "give the sound an id", "$at.id")
        val d = op["sound"] as? JsonObject ?: throw ToolError(Code.INVALID_OP, "describe the sound", "$at.sound")
        for (k in op.keys - setOf("op", "id", "sound")) throw ToolError(Code.INVALID_OP, "this operation has no $k", "$at.$k", "Add a clip with the sound's id as src to play it.")
        val path = try { Sounds(film.dir).make(d) } catch (e: BadSound) { throw ToolError(Code.INVALID_OP, e.message!!, "$at.sound.${e.at}") }
        return buildJsonObject { put("op", "media"); put("id", id); put("path", path) }
    }

    private fun translate(v: JsonElement, key: String?, at: String): JsonElement = when (v) {
        is JsonObject -> JsonObject(v.mapValues { (k, x) -> translate(x, k.substringAfterLast('.'), "$at.$k") })
        is JsonArray -> JsonArray(v.mapIndexed { i, x -> translate(x, key, "$at[$i]") })
        is JsonPrimitive -> if (!v.isString || key == "text") v else {
            val s = v.content
            if (key == "op" || key == "type") unsupported[s]?.let { throw ToolError(Code.UNSUPPORTED, "this device can't do $s: $it", at) }
            if (s.startsWith(ASSET)) JsonPrimitive(asset(s.removePrefix(ASSET), at).also {
                if ((key == "font") != (it.kind == AssetKind.FONT)) throw ToolError(Code.INVALID_OP, "@${it.handle} is the wrong kind of file for this", at)
                if (key != "font" && key != "path") throw ToolError(Code.INVALID_OP, "a file can't be used here", at)
            }.source)
            else if (looksLikeAFile(s) || key in FILE_KEYS && key != "font") throw notAFile(at)
            else v
        }
    }

    private fun notAFile(at: String) = ToolError(Code.INVALID_OP, "paths and addresses aren't accepted", at, "Use a file from list_assets, as asset:@handle.")

    /** What a small local model may change: text, timing, colour, order, captions and template values. */
    private fun simple(name: String, op: JsonObject, at: String) {
        fun no(where: String): Nothing = throw ToolError(Code.UNSUPPORTED, "this AI may only change text, timing, colour and order", where)
        when (name) {
            "patch" -> (op["props"] as? JsonObject)?.keys?.forEach { if (it !in SIMPLE_PROPS) no("$at.props.$it") }
            "set" -> (op["fields"] as? JsonObject)?.keys?.forEach { if (it !in SIMPLE_FIELDS) no("$at.fields.$it") }
            !in SIMPLE_OPS -> no("$at.op")
        }
    }

    /** Looks at the film an AI's edit would give. Runs before anything is saved. Undo goes through here too. */
    fun allow(before: JsonObject, after: JsonObject, dirty: List<IntRange>): EditResult.Refused? {
        val p = film.project
        val known = files(before) + p.assets.map { it.source } + files(after).filter { Sounds(film.dir).description(it) != null }
        for (f in files(after)) if (f !in known) return refuse(Code.MISSING_ASSET, "the edit uses a file that isn't on the film's list")
        for (l in p.locks) {
            if (l == Project.KIT) {
                if (brand(after).any { (k, v) -> brand(before)[k] != v }) return refuse(Code.LOCKED, "the director locked the film's colours and fonts")
                continue
            }
            val s = p.shot(l)
            if (s != null && dirty.any { it.first < s.end && it.last >= s.start }) return refuse(Code.LOCKED, "the director locked shot '${s.title}'")
            for (name in listOf(l) + s?.clipIds.orEmpty()) if (layer(before, name) != layer(after, name))
                return refuse(Code.LOCKED, "the director locked ${if (s != null) "shot '${s.title}'" else "'$l'"}")
        }
        return null
    }

    private fun refuse(c: Code, why: String) = EditResult.Refused(c.text, why)

    /** Everything that decides how the thing called [name] looks: itself, its sources and the groups around it. */
    private fun layer(film: JsonObject, name: String): JsonElement {
        val media = film["media"]?.jsonObject.orEmpty(); val groups = film["groups"]?.jsonObject.orEmpty(); val clips = film["clips"]?.jsonArray.orEmpty()
        val seen = LinkedHashMap<String, JsonElement>()
        fun add(kind: String, id: String, v: JsonElement?) {
            if (v == null || seen.put("$kind $id", v) != null) return
            // Follow every name it mentions, such as a clip's source, a text's guide path or a parent group.
            fun walk(x: JsonElement) { when (x) {
                is JsonObject -> x.values.forEach(::walk)
                is JsonArray -> x.forEach(::walk)
                is JsonPrimitive -> if (x.isString) { add("media", x.content, media[x.content]); add("group", x.content, groups[x.content]) }
            } }
            walk(v)
        }
        clips.firstOrNull { it.jsonObject["id"] == JsonPrimitive(name) }?.let { add("clip", name, it) }
        add("media", name, media[name])
        if (name in groups) {
            add("group", name, groups[name])
            clips.filter { mentions(it, name) }.forEach { add("clip", it.jsonObject.getValue("id").jsonPrimitive.content, it) }
        }
        return JsonObject(seen)
    }

    private fun mentions(v: JsonElement, name: String): Boolean = when (v) {
        is JsonObject -> v.values.any { mentions(it, name) }
        is JsonArray -> v.any { mentions(it, name) }
        is JsonPrimitive -> v.isString && v.content == name
    }

    companion object {
        const val ASSET = "asset:@"
        private val OPS = setOf("add", "duplicate", "insert", "lift", "set", "patch", "remove", "split", "trim", "roll", "transition", "slide", "slip",
            "sound", "shift_keys", "scale_keys", "scale_values", "group", "ungroup", "media", "generate", "unmedia", "marker", "unmarker", "shutter", "optical_glow")
        private val SIMPLE_OPS = setOf("trim", "roll", "slide", "slip", "split", "duplicate", "remove")
        private val SIMPLE_PROPS = setOf("text", "color", "from", "to", "size", "weight", "align", "alpha", "opacity")
        private val SIMPLE_FIELDS = setOf("at", "in", "duration", "track", "opacity")
        private val FILE_KEYS = setOf("path", "font", "file", "files", "pattern", "manifest")
        private val COLOR = Regex("#[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?")

        internal fun looksLikeAFile(s: String) = s.startsWith("~") || '\\' in s || "://" in s || ".." in s ||
            '/' in s && !Regex("-?\\d+/\\d+").matches(s) || Regex(".*\\.(ttf|otf|ttc|otc|json|mp4|mov|png|jpe?g|wav|exr|cube|svg)", RegexOption.IGNORE_CASE).matches(s)

        /** Every file a film reads. A file on its own is a plain string in the film's media; fonts and others sit inside. */
        internal fun files(film: JsonObject): Set<String> {
            val all = LinkedHashSet<String>()
            fun walk(v: JsonElement, key: String?) { when (v) {
                is JsonObject -> v.forEach { (k, x) -> walk(x, k) }
                is JsonArray -> v.forEach { walk(it, key) }
                is JsonPrimitive -> if (v.isString && key in FILE_KEYS && (key != "font" || looksLikeAFile(v.content))) all += v.content
            } }
            for ((_, m) in film["media"]?.jsonObject.orEmpty()) if (m is JsonPrimitive) all += m.content else walk(m, null)
            walk(film["clips"] ?: JsonNull, null)
            return all
        }

        /** Colours and fonts, by where they are used. */
        private fun brand(film: JsonObject): Map<String, String> {
            val all = LinkedHashMap<String, String>()
            fun walk(v: JsonElement, at: String) { when (v) {
                is JsonObject -> v.forEach { (k, x) -> walk(x, "$at.$k") }
                is JsonArray -> v.forEachIndexed { i, x -> walk(x, "$at[$i]") }
                is JsonPrimitive -> if (v.isString && (at.endsWith(".font") || !at.endsWith(".text") && COLOR.matches(v.content))) all[at] = v.content
            } }
            walk(film["media"] ?: JsonNull, "")
            return all
        }
    }
}
