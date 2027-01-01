package studio.bloodshot.core.sound

import kotlinx.serialization.json.*
import studio.bloodshot.core.storage.sha256
import java.io.File
import kotlin.math.*

/** The sounds of one film. Each is a WAV file for the engine, with its description beside it, from which it can be made again. */
class Sounds(private val dir: File) {
    /** Makes the sound unless it is there, and returns its path inside the film. */
    fun make(description: JsonObject): String {
        val path = "media/$MARK${sha256(JsonObject(description.toSortedMap()).toString().toByteArray()).take(16)}.wav"; val f = File(dir, path)
        if (!f.exists()) { f.parentFile!!.mkdirs(); val s = Synth.make(description); File(dir, path.removeSuffix(".wav") + ".json").writeText(description.toString()); s.write(f) }
        return path
    }

    /** What a sound file is made from, or null for any other file. */
    fun description(path: String): JsonObject? = if (!isSound(path)) null else runCatching { Json.parseToJsonElement(File(dir, path.removeSuffix(".wav") + ".json").readText()).jsonObject }.getOrNull()

    /** After a backup only the descriptions are there. */
    fun complete() { File(dir, "media").listFiles().orEmpty().filter { it.name.startsWith(MARK) && it.extension == "json" && !File(it.path.removeSuffix(".json") + ".wav").exists() }.forEach { f -> runCatching { Synth.make(Json.parseToJsonElement(f.readText()).jsonObject).write(File(f.path.removeSuffix(".json") + ".wav")) } } }

    /** The whole film's sound, or null if it has none. Follows the engine's rules: gain in dB, and equal-power fades. */
    fun mix(film: JsonObject, frames: Int): Sound? {
        val media = film["media"]?.jsonObject.orEmpty(); val clips = clips(film)
        if (clips.isEmpty()) return null
        val rate = film.getValue("rate").jsonPrimitive.content.split("/").let { it[0].toDouble() / (it.getOrNull(1)?.toDouble() ?: 1.0) }
        fun at(frame: Int) = (frame * Sound.RATE / rate).roundToInt()
        val out = Sound(FloatArray(at(frames)), FloatArray(at(frames)))
        for (c in clips) {
            fun n(k: String) = c[k]?.jsonPrimitive?.intOrNull ?: 0
            val s = Sound.read(File(dir, media.getValue(c.getValue("src").jsonPrimitive.content).jsonPrimitive.content))
            val from = at(n("at")); val skip = at(n("in")); val len = min(at(n("at") + n("duration")), out.size) - from
            val gain = 10.0.pow((c["gain_db"]?.jsonPrimitive?.doubleOrNull ?: 0.0) / 20); val rise = at(n("fade_in")); val fall = at(n("fade_out"))
            for (i in 0 until min(len, s.size - skip)) {
                var g = gain; if (i < rise) g *= sin(PI / 2 * i / rise); if (len - i < fall) g *= sin(PI / 2 * (len - i) / fall)
                out.left[from + i] += (s.left[skip + i] * g).toFloat(); out.right[from + i] += (s.right[skip + i] * g).toFloat()
            }
        }
        // Loud moments are rounded off instead of cut.
        for (b in listOf(out.left, out.right)) for (i in b.indices) { val x = abs(b[i]); if (x > 0.7f) b[i] = sign(b[i]) * (0.7f + 0.28f * tanh((x - 0.7f) / 0.28f)) }
        return out
    }

    companion object {
        /** The clips that are heard. */
        fun clips(film: JsonObject): List<JsonObject> { val media = film["media"]?.jsonObject.orEmpty()
            return film["clips"]?.jsonArray.orEmpty().map { it.jsonObject }.filter { c -> (media[c["src"]?.jsonPrimitive?.content] as? JsonPrimitive)?.content?.let(::isSound) == true && c["audio"]?.jsonPrimitive?.booleanOrNull != false } }
        const val MARK = "sound-"
        fun isSound(path: String) = Regex("media/$MARK[0-9a-f]{16}\\.wav").matches(path)
    }
}
