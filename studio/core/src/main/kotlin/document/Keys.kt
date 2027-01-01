package studio.bloodshot.core.document

import kotlinx.serialization.json.*

/** Values that change over time, read the way the engine reads them. */
internal object Keys {
    /** A plain number, or the value of its keys at [t]. */
    fun at(v: JsonElement?, t: Float, default: Float): Float = when (v) { is JsonPrimitive -> v.floatOrNull ?: default; is JsonArray -> if (v.isEmpty()) default else value(v, t); else -> default }

    fun value(keys: JsonArray, t: Float): Float {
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
