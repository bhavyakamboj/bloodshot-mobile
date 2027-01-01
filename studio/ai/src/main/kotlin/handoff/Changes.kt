package studio.bloodshot.ai.handoff

import kotlinx.serialization.json.*
import studio.bloodshot.core.sound.Sounds

/** The engine's list of changes, in words a director reads. */
object Changes {
    fun describe(before: JsonObject, after: JsonObject, changes: JsonObject): List<String> {
        val rate = before["rate"]?.jsonPrimitive?.content?.split("/")?.let { it[0].toDouble() / (it.getOrNull(1)?.toDouble() ?: 1.0) } ?: 24.0
        fun time(frames: Int) = "%.1f s".format(java.util.Locale.ROOT, frames / rate)
        val media = before["media"]?.jsonObject.orEmpty()
        val now = media + after["media"]?.jsonObject.orEmpty()
        val clips = before.clips(); val newClips = after.clips()
        fun name(src: String?) = src?.let { source(now[it], it) } ?: "a clip"
        val out = ArrayList<String>()
        val shown = HashSet<String>()

        for (id in changes.ids("added")) {
            val c = newClips[id] ?: continue
            val at = c.int("at") ?: 0
            c.str("src")?.let(shown::add)
            out += "Adds ${name(c.str("src"))} from ${time(at)} to ${time(at + (c.int("duration") ?: 0))}"
        }
        for (id in changes.ids("removed")) out += "Removes ${clips[id]?.str("src")?.let { source(media[it], it) } ?: "a clip"}"
        for ((id, m) in changes["media"]?.jsonObject.orEmpty()) {
            val (a, b) = (m as? JsonArray)?.let { it.getOrNull(0) to it.getOrNull(1) } ?: continue
            if (a == null || a is JsonNull) { if (id !in shown) out += "Prepares ${source(b, id)}, which isn't on screen yet"; continue }
            if (b == null || b is JsonNull) { out += "Drops ${source(a, id)} from the film's list"; continue }
            if (a is JsonObject && b is JsonObject && a["type"] == b["type"]) for (k in (a.keys + b.keys)) if (a[k] != b[k]) out += "${capital(source(a, id))}: ${field(k)} ${was(a[k], b[k])}"
            else Unit else if (source(a, id) == source(b, id)) out += "${capital(source(a, id))}: made again" else out += "Replaces ${source(a, id)} with ${source(b, id)}"
        }
        for ((id, f) in changes["changed"]?.jsonObject.orEmpty()) {
            val clip = capital(name(clips[id]?.str("src")))
            for ((k, v) in (f as? JsonObject).orEmpty()) {
                val a = (v as? JsonArray)?.getOrNull(0); val b = (v as? JsonArray)?.getOrNull(1)
                fun t(e: JsonElement?) = (e as? JsonPrimitive)?.intOrNull?.let(::time) ?: "?"
                out += when (k) {
                    "at" -> "$clip: starts at ${t(b)} instead of ${t(a)}"
                    "duration" -> "$clip: lasts ${t(b)} instead of ${t(a)}"
                    "src" -> "$clip: becomes ${name((b as? JsonPrimitive)?.contentOrNull)}"
                    else -> "$clip: ${field(k)} ${was(a, b)}"
                }
            }
        }
        for (k in changes["project"]?.jsonObject.orEmpty().keys) out += "Whole film: ${field(k)} changes"
        return out.distinct()
    }

    private fun source(m: JsonElement?, id: String): String {
        if (m !is JsonObject) return if ((m as? JsonPrimitive)?.content?.let(Sounds::isSound) == true) "the sound “$id”" else "the file “$id”"
        return when (m.str("type")) {
            "text" -> "the text “${(m.str("text") ?: "").replace('\n', ' ').let { if (it.length > 40) it.take(39) + "…" else it }}”"
            "solid" -> "a ${m.str("color") ?: "coloured"} shape"
            "gradient" -> "a gradient from ${m.str("from")} to ${m.str("to")}"
            "particles" -> "particles"
            "path" -> "a drawn shape"
            "adjustment" -> "a look over the picture"
            else -> "“$id”"
        }
    }

    private fun field(k: String) = when (k) {
        "text" -> "words"; "from", "to" -> "gradient colour ($k)"; "transform" -> "movement"; "animator" -> "letter animation"; "rect" -> "position and size"
        "fade_in" -> "fade in"; "fade_out" -> "fade out"; "color" -> "colour"; "in" -> "starting point"; "optical_glow" -> "glow"; else -> k.replace('_', ' ')
    }

    private fun was(a: JsonElement?, b: JsonElement?): String {
        fun short(e: JsonElement?) = (e as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.takeIf { it.length <= 60 }
        val x = short(a); val y = short(b)
        return when { b == null || b is JsonNull -> "removed"; y == null -> "changes"; x == null -> "set to $y"; else -> "$x → $y" }
    }

    private fun capital(s: String) = s.replaceFirstChar { it.uppercase() }
    private fun JsonObject.clips() = this["clips"]?.jsonArray.orEmpty().associate { it.jsonObject.str("id") to it.jsonObject }
    private fun JsonObject.ids(k: String) = this[k]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }
    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.intOrNull
}
