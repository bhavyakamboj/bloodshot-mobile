package studio.bloodshot.core.document

import kotlinx.serialization.json.*
import kotlin.math.abs

/** Finds moments that come out black: no background fills the picture, or something black covers it. */
object Coverage {
    /** Ranges of frames inside the film. A film may still start from black and end in it. */
    fun gaps(film: JsonObject, length: Int): List<IntRange> = try { find(film, length) } catch (_: Exception) { emptyList() }

    private fun find(film: JsonObject, length: Int): List<IntRange> {
        val (w, h) = film.getValue("size").jsonArray.map { it.jsonPrimitive.float }
        val media = film["media"]?.jsonObject.orEmpty(); val groups = film["groups"]?.jsonObject.orEmpty()
        val full = IntArray(length) { NONE }; val black = IntArray(length) { NONE }; var any = false
        for (e in film.getValue("clips").jsonArray) {
            val c = e.jsonObject; val m = media[c["src"]?.jsonPrimitive?.content]
            val solid = when {
                m is JsonPrimitive -> !m.content.startsWith("media/sound-") // a film or picture: how it fits isn't known here
                m is JsonObject && m["type"]?.jsonPrimitive?.content in setOf("solid", "gradient") -> listOf("color", "from", "to").all { k -> m[k]?.jsonPrimitive?.content?.let { it.length == 7 || it.uppercase().endsWith("FF") } != false } && Keys.at(m["alpha"], 0f, 1f) > 0.99f
                m is JsonObject -> m["type"]?.jsonPrimitive?.content !in setOf("text", "path", "particles", "adjustment")
                else -> false
            }
            if (!solid || c["blend"]?.jsonPrimitive?.contentOrNull?.let { it != "normal" } == true || c["matte"] is JsonObject) continue
            val track = c["track"]?.jsonPrimitive?.intOrNull ?: 0
            val dark = m is JsonObject && m["type"]?.jsonPrimitive?.content == "solid" && m["color"]?.jsonPrimitive?.content.orEmpty().drop(1).take(6).chunked(2).let { it.size == 3 && it.all { x -> x.toInt(16) < 20 } }
            if (!dark) any = true
            val r = (c["rect"] as? JsonArray)?.map { it.jsonPrimitive.float } ?: listOf(0f, 0f, w, h)
            val at = c.getValue("at").jsonPrimitive.int; val n = c.getValue("duration").jsonPrimitive.int
            val rise = c["fade_in"]?.jsonPrimitive?.intOrNull ?: 0; val fall = c["fade_out"]?.jsonPrimitive?.intOrNull ?: 0
            val parents = generateSequence(c["parent"]?.jsonPrimitive?.contentOrNull) { groups[it]?.jsonObject?.get("parent")?.jsonPrimitive?.contentOrNull }.take(64).map { groups.getValue(it).jsonObject["transform"] }.toList()
            for (f in maxOf(0, at) until minOf(length, at + n)) {
                val t = (f - at).toFloat()
                val seen = Keys.at(c["opacity"], t, 1f) * Keys.at((c["transform"] as? JsonObject)?.get("opacity"), t, 1f) * (if (t < rise) t / rise else 1f) * (if (n - t <= fall) (n - t) / fall else 1f)
                if (seen < if (dark) 0.8f else 0.99f) continue
                var box = floatArrayOf(r[0], r[1], r[0] + r[2], r[1] + r[3]); var ok = true
                fun move(x: JsonElement?, time: Float, midX: Float, midY: Float) {
                    val o = x as? JsonObject ?: return
                    if (abs(Keys.at(o["rotation"], time, 0f)) > 0.01f) { ok = ok && box[2] - box[0] > 1.5f * w && box[3] - box[1] > 1.5f * h }
                    if (x !== c["transform"] && Keys.at(o["opacity"], time, 1f) < 0.99f) ok = false
                    val ax = Keys.at(o["anchor_x"], time, midX); val ay = Keys.at(o["anchor_y"], time, midY); val sx = abs(Keys.at(o["scale_x"], time, 1f)); val sy = abs(Keys.at(o["scale_y"], time, 1f)); val tx = Keys.at(o["tx"], time, 0f); val ty = Keys.at(o["ty"], time, 0f)
                    box = floatArrayOf(ax + (box[0] - ax) * sx + tx, ay + (box[1] - ay) * sy + ty, ax + (box[2] - ax) * sx + tx, ay + (box[3] - ay) * sy + ty)
                }
                move(c["transform"], t, r[0] + r[2] / 2, r[1] + r[3] / 2); for (g in parents) move(g, f.toFloat(), w / 2, h / 2)
                if (ok && box[0] <= 1 && box[1] <= 1 && box[2] >= w - 1 && box[3] >= h - 1) (if (dark) black else full).let { it[f] = maxOf(it[f], track) }
            }
        }
        val lit = BooleanArray(length) { full[it] > black[it] }
        if (!any || lit.none { it }) return emptyList() // black on purpose
        val first = lit.indexOf(true); val last = lit.lastIndexOf(true); val out = ArrayList<IntRange>(); var from = -1
        for (f in first..last) if (!lit[f]) { if (from < 0) from = f } else if (from >= 0) { out += from until f; from = -1 }
        return out
    }

    private const val NONE = Int.MIN_VALUE
}
