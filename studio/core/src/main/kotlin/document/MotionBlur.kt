package studio.bloodshot.core.document

import kotlinx.serialization.json.*
import kotlin.math.*

/** Part of a film that is drawn in one go. [samples]: how often each frame is drawn for its motion blur. */
data class RenderPiece(val from: Int, val until: Int, val samples: Int) { val frames get() = until - from }

/**
 * The engine draws every frame `shutter_samples` times for motion blur, whether anything moves or not, so eight samples take
 * about eight times as long. Most frames move by about a pixel or less while the shutter is open and look the same drawn once.
 * This finds how many samples each part needs.
 */
object MotionBlur {
    private const val SHORTEST = 24

    fun pieces(film: JsonObject, length: Int, longest: Int, most: Int = 16): List<RenderPiece> {
        require(length > 0 && longest >= SHORTEST)
        val need = samples(film, length, most)
        // Runs of one level. Short ones join a neighbour and take the higher level, so blur is never lost.
        val runs = ArrayList<RenderPiece>()
        for (f in 0 until length) { val l = runs.lastOrNull(); if (l != null && l.samples == need[f]) runs[runs.size - 1] = l.copy(until = f + 1) else runs += RenderPiece(f, f + 1, need[f]) }
        while (runs.size > 1) {
            val i = runs.indices.minBy { runs[it].frames }; if (runs[i].frames >= SHORTEST) break
            val j = if (i == 0) 1 else if (i == runs.size - 1) i - 1 else if (abs(runs[i - 1].samples - runs[i].samples) <= abs(runs[i + 1].samples - runs[i].samples)) i - 1 else i + 1
            val a = min(i, j); val b = max(i, j)
            runs[a] = RenderPiece(runs[a].from, runs[b].until, max(runs[a].samples, runs[b].samples)); runs.removeAt(b)
            if (a > 0 && runs[a - 1].samples == runs[a].samples) { runs[a - 1] = runs[a - 1].copy(until = runs[a].until); runs.removeAt(a) }
            else if (a + 1 < runs.size && runs[a + 1].samples == runs[a].samples) { runs[a] = runs[a].copy(until = runs[a + 1].until); runs.removeAt(a + 1) }
        }
        return runs.flatMap { r ->
            val n = (r.frames + longest - 1) / longest
            List(n) { RenderPiece(r.from + r.frames * it / n, r.from + r.frames * (it + 1) / n, r.samples) }
        }
    }

    /** The film drawn with [samples] instead of its own number. */
    fun with(film: JsonObject, samples: Int): JsonObject = if ("shutter_samples" !in film) film else JsonObject(film + ("shutter_samples" to JsonPrimitive(samples)))

    /** For each frame, 1 or a power of two, never more than the film asks for or [most]. */
    fun samples(film: JsonObject, length: Int, most: Int = 16): IntArray {
        val own = min(film["shutter_samples"]?.jsonPrimitive?.intOrNull ?: 1, most); val open = (film["shutter_deg"]?.jsonPrimitive?.floatOrNull ?: 0f) / 360f
        if (own <= 1 || open <= 0f) return IntArray(length) { 1 }
        val pixels = FloatArray(length)
        try { speeds(film, pixels) } catch (_: Exception) { return IntArray(length) { own } } // not understood, so nothing is saved
        return IntArray(length) { f ->
            val blur = pixels[f] * open
            val wanted = if (blur < 1.5f) 1 else ceil(blur / 3).toInt() + 1
            var n = 1; while (n < wanted && n < own) n *= 2
            min(n, own)
        }
    }

    /** The fastest movement in each frame, in pixels a frame. Where it can only be estimated, the estimate is high. */
    private fun speeds(film: JsonObject, out: FloatArray) {
        val (w, h) = film.getValue("size").jsonArray.map { it.jsonPrimitive.float }; val reach = hypot(w, h) / 2
        val rate = film.getValue("rate").jsonPrimitive.content.split("/").let { it[0].toFloat() / (it.getOrNull(1)?.toFloat() ?: 1f) }
        val media = film["media"]?.jsonObject.orEmpty(); val groups = film["groups"]?.jsonObject.orEmpty()
        for (e in film.getValue("clips").jsonArray) {
            val c = e.jsonObject; val at = c.getValue("at").jsonPrimitive.int; val n = c.getValue("duration").jsonPrimitive.int
            if (c["pin"] is JsonObject || c["ramp"] is JsonObject) throw IllegalArgumentException("moves with footage")
            val first = c["in"]?.jsonPrimitive?.intOrNull ?: 0
            val source = media[c["src"]?.jsonPrimitive?.content] as? JsonObject
            val parents = generateSequence(c["parent"]?.jsonPrimitive?.contentOrNull) { groups[it]?.jsonObject?.get("parent")?.jsonPrimitive?.contentOrNull }.take(64).map { groups.getValue(it).jsonObject }.toList()
            for (f in max(0, at) until min(out.size, at + n)) {
                val t = (f - at).toFloat()
                var v = move(c["transform"], t, reach) + source(source, t + first, rate, reach)
                for (x in c["effects"] as? JsonArray ?: JsonArray(emptyList())) for (k in x.jsonObject.values) v += change(k, t)
                for (g in parents) v += move(g["transform"], f.toFloat(), reach)
                out[f] = max(out[f], v)
            }
        }
    }

    private fun move(t: JsonElement?, at: Float, reach: Float): Float {
        val o = t as? JsonObject ?: return 0f
        return hypot(change(o["tx"], at), change(o["ty"], at)) + hypot(change(o["scale_x"], at), change(o["scale_y"], at)) * reach + change(o["rotation"], at) * (PI.toFloat() / 180) * reach
    }

    private fun source(s: JsonObject?, t: Float, rate: Float, reach: Float): Float {
        s ?: return 0f
        return when (s["type"]?.jsonPrimitive?.content) {
            "particles" -> {
                val life = (s["life_ms"]?.jsonPrimitive?.floatOrNull ?: 1500f) / 1000
                fun pull(a: String) = (s[a] as? JsonArray)?.let { hypot(it[0].jsonPrimitive.float, it[1].jsonPrimitive.float) } ?: 0f
                val push = pull("gravity") + listOf("gravity_x", "gravity_y", "wind_x", "wind_y").sumOf { highest(s[it], 0f).toDouble() }.toFloat()
                (highest(s["speed"], 120f) * (1 + (s["speed_random"]?.jsonPrimitive?.floatOrNull ?: 0f)) + pull("emitter_velocity") + push * life) / rate
            }
            "text" -> {
                val a = s["animator"] as? JsonObject; val pick = a?.get("selector") as? JsonObject; val size = s["size"]?.jsonPrimitive?.floatOrNull ?: 64f
                var v = change(s["path_offset"], t) + change(s["path_progress"], t) / 100 * 4 * reach
                if (a != null) {
                    fun far(k: String, rest: Float) = highest(a[k], rest, rest)
                    val travel = hypot(far("tx", 0f), far("ty", 0f)) + (far("scale_x", 1f) + far("scale_y", 1f) + far("rotation", 0f) * (PI.toFloat() / 180)) * size
                    val width = (pick?.get("end")?.jsonPrimitive?.floatOrNull ?: 1f) - (pick?.get("start")?.jsonPrimitive?.floatOrNull ?: 0f)
                    v += travel * min(1f, change(pick?.get("offset"), t) / max(width, 0.01f) + change(pick?.get("amount"), t))
                    v += hypot(change(a["tx"], t), change(a["ty"], t)) + (change(a["scale_x"], t) + change(a["scale_y"], t) + change(a["rotation"], t) * (PI.toFloat() / 180)) * size
                }
                v
            }
            "path" -> {
                if ((s["commands"] as? JsonArray)?.firstOrNull() is JsonObject) throw IllegalArgumentException("changes shape")
                (change(s["trim_start"], t) + change(s["trim_end"], t)) / 100 * 4 * reach
            }
            "text_path", "solid", "gradient", "adjustment", null -> 0f
            else -> throw IllegalArgumentException("unknown source")
        }
    }

    private fun highest(v: JsonElement?, default: Float, from: Float = 0f): Float = when (v) {
        is JsonPrimitive -> abs((v.floatOrNull ?: default) - from)
        is JsonArray -> v.maxOf { abs(it.jsonObject.getValue("value").jsonPrimitive.float - from) }
        else -> abs(default - from)
    }

    /** How far a keyed value goes in the frame around [t]. Plain numbers stand still. */
    private fun change(v: JsonElement?, t: Float): Float {
        val keys = v as? JsonArray ?: return 0f
        if ((keys.firstOrNull() as? JsonObject)?.get("at") == null || (keys[0].jsonObject["value"] as? JsonPrimitive)?.floatOrNull == null) return 0f
        return abs(value(keys, t + 0.5f) - value(keys, t - 0.5f))
    }

    private fun value(keys: JsonArray, t: Float): Float {
        fun at(i: Int) = keys[i].jsonObject.getValue("at").jsonPrimitive.float
        fun v(i: Int) = keys[i].jsonObject.getValue("value").jsonPrimitive.float
        if (t <= at(0)) return v(0)
        val i = (keys.size - 1 downTo 0).first { at(it) <= t }
        if (i == keys.size - 1) return v(i)
        val x = (t - at(i)) / (at(i + 1) - at(i)); val k = keys[i].jsonObject
        val y = when (k["ease"]?.jsonPrimitive?.content) {
            "hold" -> 0f
            "smooth" -> x * x * (3 - 2 * x)
            "bezier" -> { val b = k.getValue("bezier").jsonArray.map { it.jsonPrimitive.float }; bezier(x, b) }
            else -> x
        }
        return v(i) + (v(i + 1) - v(i)) * y
    }

    private fun bezier(x: Float, b: List<Float>): Float {
        fun p(s: Float, a: Float, c: Float) = 3 * (1 - s) * (1 - s) * s * a + 3 * (1 - s) * s * s * c + s * s * s
        var lo = 0f; var hi = 1f
        repeat(20) { val m = (lo + hi) / 2; if (p(m, b[0], b[2]) < x) lo = m else hi = m }
        return p(lo, b[1], b[3])
    }
}
