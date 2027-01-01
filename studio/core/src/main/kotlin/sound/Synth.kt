package studio.bloodshot.core.sound

import kotlinx.serialization.json.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import kotlin.random.Random

/** Stereo sound, a value between -1 and 1 for each side and moment. */
class Sound(val left: FloatArray, val right: FloatArray) {
    val size get() = left.size
    fun peak() = max(left.maxOfOrNull { abs(it) } ?: 0f, right.maxOfOrNull { abs(it) } ?: 0f)

    fun write(to: File) {
        val b = ByteBuffer.allocate(44 + size * 4).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + size * 4).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(RATE).putInt(RATE * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(size * 4)
        for (i in 0 until size) { b.putShort((left[i].coerceIn(-1f, 1f) * 32767).roundToInt().toShort()); b.putShort((right[i].coerceIn(-1f, 1f) * 32767).roundToInt().toShort()) }
        val tmp = File(to.path + ".tmp"); tmp.writeBytes(b.array()); check(tmp.renameTo(to)) { "can't save a sound" }
    }

    companion object {
        const val RATE = 48000
        fun read(f: File): Sound {
            val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN); require(b.capacity() >= 44 && b.getInt(24) == RATE && b.getShort(22).toInt() == 2) { "not one of the studio's sounds" }
            val n = (b.capacity() - 44) / 4
            return Sound(FloatArray(n) { b.getShort(44 + it * 4) / 32768f }, FloatArray(n) { b.getShort(46 + it * 4) / 32768f })
        }
    }
}

class BadSound(message: String, val at: String) : Exception(message)

/**
 * Makes sounds from a short description, so that films have music and effects without any recordings.
 * The same description always gives the same sound.
 */
object Synth {
    private const val R = Sound.RATE
    /** Name, and how long it lasts when nothing is said. Zero: [seconds] must be given. */
    val KINDS = linkedMapOf("wind" to 0.0, "rain" to 0.0, "waves" to 0.0, "fire" to 0.0, "rumble" to 0.0, "hum" to 0.0, "train" to 0.0, "heartbeat" to 0.0, "clock" to 0.0, "footsteps" to 0.0,
        "whoosh" to 1.2, "riser" to 3.0, "boom" to 3.5, "thud" to 0.6, "click" to 0.1, "bell" to 4.0, "sparkle" to 2.0, "horn" to 2.5, "music" to 0.0)
    val INSTRUMENTS = listOf("pad", "strings", "piano", "pluck", "bass", "flute", "bell", "drums")
    private const val LONGEST = 300.0

    fun make(d: JsonObject): Sound {
        val type = (d["type"] as? JsonPrimitive)?.contentOrNull ?: throw BadSound("give the sound a type", "type")
        val usual = KINDS[type] ?: throw BadSound("there is no sound called $type. There are: ${KINDS.keys.joinToString()}", "type")
        for (k in d.keys) if (k !in setOf("type", "seconds", "strength", "note", "bpm", "space", "seed", "parts")) throw BadSound("a sound has no $k", k)
        val seconds = num(d, "seconds", usual, 0.05, LONGEST); if (seconds <= 0) throw BadSound("say how many seconds it lasts", "seconds")
        val n = (seconds * R).roundToInt(); val force = num(d, "strength", 0.5, 0.0, 1.0); val rnd = Random(num(d, "seed", 1.0, 0.0, 1e9).toLong())
        val bpm = num(d, "bpm", when (type) { "heartbeat" -> 65.0; "clock" -> 60.0; "footsteps" -> 105.0; "train" -> 70.0; else -> 90.0 }, 20.0, 300.0)
        val note = (d["note"] as? JsonPrimitive)?.contentOrNull
        val out = Sound(FloatArray(n), FloatArray(n))
        when (type) {
            "wind" -> both(out) { side -> val a = Random(rnd.nextLong()); val f = Filter(); val g = Filter(); val w = Wander(a, 0.35); val w2 = Wander(a, 0.13)
                each { _ -> val x = noise(a); val s = w.next(); f.band(x, 250 + 700 * s * (0.4 + force), 1.6) * (0.25 + 0.9 * s) + g.band(x, 900 + 900 * w2.next() * force, 6.0) * 0.25 * force * s } }
            "rain" -> both(out) { _ -> val a = Random(rnd.nextLong()); val f = Filter(); val drop = Filter(); var hit = 0.0
                each { _ -> if (a.nextDouble() < (0.0006 + 0.004 * force)) hit = a.nextDouble(0.3, 1.0); hit *= 0.995; f.high(noise(a), 1800.0) * (0.15 + 0.3 * force) + drop.band(noise(a) * hit, 3200.0, 2.0) * 1.3 } }
            "waves" -> both(out) { side -> val a = Random(rnd.nextLong()); val f = Filter(); val off = side * 0.06
                each { t -> val s = (0.5 - 0.5 * cos(2 * PI * (t / 7.5 + off))).pow(2.2); f.low(noise(a), 350 + 3200 * s * (0.4 + force)) * (0.12 + s) } }
            "fire" -> both(out) { _ -> val a = Random(rnd.nextLong()); val f = Filter(); val c = Filter(); val w = Wander(a, 1.5); var hit = 0.0
                each { _ -> if (a.nextDouble() < 0.0002 + 0.0005 * force) hit = a.nextDouble(0.4, 1.0); hit *= 0.985; f.low(noise(a), 420.0) * (0.5 + 0.7 * w.next()) + c.band(noise(a) * hit, 2400.0, 1.2) * 2.5 } }
            "rumble" -> both(out) { _ -> val a = Random(rnd.nextLong()); val f = Filter(); val w = Wander(a, 0.5); { _ -> f.low(noise(a), 55 + 90 * force) * 3 * (0.5 + 0.6 * w.next()) } }
            "hum" -> { val f = pitch(note ?: "A1", "note"); both(out) { side -> val w = Wander(Random(rnd.nextLong()), 0.2); val p = DoubleArray(5)
                each { _ -> var s = 0.0; for (k in p.indices) { p[k] += f * (k + 1) * (1 + 0.0012 * (side * 2 - 1) * k) / R; s += sin(2 * PI * p[k]) / (k + 1.0).pow(1.6 - force * 0.7) }; s * (0.6 + 0.4 * w.next()) } } }
            "train" -> { // two bogies over each rail joint, over the rolling of the wheels
                both(out) { _ -> val a = Random(rnd.nextLong()); val f = Filter(); val g = Filter(); val w = Wander(a, 0.6); { _ -> f.low(noise(a), 130.0) * 1.3 * (0.7 + 0.4 * w.next()) + g.band(noise(a), 900.0, 1.0) * 0.12 * (0.3 + force) } }
                val beat = 60 / bpm; var t = 0.2; while (t < seconds) { for ((d2, v) in listOf(0.0 to 1.0, 0.16 to 0.75, 0.42 * beat / 0.86 to 0.9, 0.42 * beat / 0.86 + 0.16 to 0.65)) clack(out, t + d2, v * (0.5 + 0.5 * force), rnd); t += beat * 1.5 } }
            "heartbeat" -> beats(seconds, 60 / bpm) { t -> drum(out, t, 62.0, 42.0, 0.16, 1.0); drum(out, t + 0.28, 56.0, 40.0, 0.13, 0.7) }
            "clock" -> { var k = 0; beats(seconds, 60 / bpm) { t -> tick(out, t, if (k++ % 2 == 0) 2600.0 else 2100.0, 0.8, rnd) } }
            "footsteps" -> { var k = 0; beats(seconds, 60 / bpm) { t -> val v = rnd.nextDouble(0.75, 1.0); drum(out, t, 110.0, 70.0, 0.06, 0.6 * v); burst(out, t + 0.01, 0.09, 500 + 1500 * force, 0.5 * v, rnd, if (k++ % 2 == 0) 0.4 else 0.6) } }
            "whoosh" -> both(out) { side -> val a = Random(rnd.nextLong()); val f = Filter(); val peak = 0.55
                each { t -> val x = t / seconds; val e = if (x < peak) (x / peak).pow(2.5) else ((1 - x) / (1 - peak)).pow(1.8); val pan = if (side == 0) 1 - 0.6 * x else 0.4 + 0.6 * x; f.band(noise(a), 250 + (1400 + 2600 * force) * e, 1.3) * e * pan * 1.6 } }
            "riser" -> both(out) { side -> val a = Random(rnd.nextLong()); val f = Filter(); var p = side * 0.3
                each { t -> val x = t / seconds; p += 110 * 2.0.pow(x * 2) / R; (f.band(noise(a), 300 + 5000 * x * x, 2.0) * 0.9 + saw(p, 110 * 2.0.pow(x * 2)) * 0.22 * force) * x.pow(2.2) * min(1.0, (seconds - t) / 0.03) } }
            "boom" -> { drum(out, 0.0, 95 + 40 * force, 30.0, min(1.1, seconds / 3), 1.0); burst(out, 0.0, 0.05, 1500.0, 0.5 * force, rnd); both(out, add = true) { _ -> val a = Random(rnd.nextLong()); val f = Filter(); { t -> f.low(noise(a), 220 * exp(-t * 1.5) + 40) * exp(-t * 2.2) * 1.2 * (0.3 + force) } } }
            "thud" -> { drum(out, 0.0, 120.0, 55.0, 0.09 + 0.08 * force, 1.0); burst(out, 0.0, 0.03, 900.0, 0.4, rnd) }
            "click" -> tick(out, 0.0, 2400.0, 1.0, rnd)
            "bell" -> tone(out, 0.0, seconds, pitch(note ?: "C5", "note"), "bell", 1.0, 0.5)
            "sparkle" -> { val root = pitch(note ?: "C6", "note"); val steps = listOf(0, 2, 4, 7, 9, 12, 14, 16); val k = 6 + (12 * force).toInt(); repeat(k) { val at = seconds * 0.6 * it / k; tone(out, at, seconds - at, root * 2.0.pow(steps.random(rnd) / 12.0), "bell", 0.35, rnd.nextDouble(0.15, 0.85)) } }
            "horn" -> for ((k, s) in listOf(0, 3, 7, 10).withIndex()) tone(out, 0.0, seconds, pitch(note ?: "D4", "note") * 2.0.pow(s / 12.0), "horn", 0.6, 0.35 + 0.1 * k)
            "music" -> music(out, d, seconds, bpm, rnd)
        }
        val space = num(d, "space", when (type) { "boom", "bell", "sparkle", "horn", "riser" -> 0.45; "music" -> 0.35; "whoosh", "thud", "clock", "train" -> 0.15; else -> 0.0 }, 0.0, 1.0)
        if (space > 0) room(out, space)
        // Long sounds meet silence softly; short ones keep their attack.
        val soft = if (usual == 0.0 && type !in setOf("heartbeat", "clock", "footsteps", "music")) min(n / 4, R / 5) else 0; val end = min(n / 4, R / 50)
        for (i in 0 until soft) { val g = i / soft.toFloat(); out.left[i] *= g; out.right[i] *= g }
        for (i in 0 until end) { val g = i / end.toFloat(); out.left[n - 1 - i] *= g; out.right[n - 1 - i] *= g }
        val level = when (type) { "wind", "rain", "waves", "fire", "rumble", "hum", "train" -> 0.5f; "click", "clock", "footsteps" -> 0.6f; else -> 0.8f }
        val p = out.peak(); if (p > 0) { val g = level / p; for (i in 0 until n) { out.left[i] *= g; out.right[i] *= g } }
        return out
    }

    // Music: parts of notes, each part repeated until the piece ends.

    private fun music(out: Sound, d: JsonObject, seconds: Double, bpm: Double, rnd: Random) {
        val parts = (d["parts"] as? JsonArray)?.takeIf { it.isNotEmpty() } ?: throw BadSound("music needs parts", "parts")
        if (parts.size > 8) throw BadSound("use up to 8 parts", "parts")
        val beat = 60 / bpm
        for ((i, e) in parts.withIndex()) {
            val at = "parts[$i]"; val p = e as? JsonObject ?: throw BadSound("a part is an instrument and notes", at)
            val instrument = (p["instrument"] as? JsonPrimitive)?.contentOrNull ?: "pad"; if (instrument !in INSTRUMENTS) throw BadSound("there is no $instrument. There are: ${INSTRUMENTS.joinToString()}", "$at.instrument")
            val level = num(p, "level", 0.6, 0.0, 1.0, at); val from = num(p, "start", 0.0, 0.0, 4000.0, at) * beat
            val notes = notes((p["notes"] as? JsonPrimitive)?.contentOrNull ?: throw BadSound("this part has no notes", "$at.notes"), "$at.notes", instrument == "drums")
            val side = 0.5 + (if (i % 2 == 0) -1 else 1) * 0.12 * (i + 1) / 2
            val loop = (p["repeat"] as? JsonPrimitive)?.booleanOrNull ?: true
            var t = from; var made = 0
            do for ((keys, beats) in notes) {
                if (t >= seconds) break
                if (++made > 6000) throw BadSound("this part has too many notes", "$at.notes")
                for (k in keys) if (instrument == "drums") hit(out, t, k, level, rnd) else tone(out, t, min(beats * beat, seconds - t), pitch(k, "$at.notes"), instrument, level / sqrt(keys.size.toDouble()), side)
                t += beats * beat
            } while (loop && t < seconds)
        }
    }

    /** `C4/2` is C4 for two beats, `[C4 E4 G4]/4` a chord and `-/1` a rest. Without a length a note lasts one beat. */
    internal fun notes(s: String, at: String, drums: Boolean = false): List<Pair<List<String>, Double>> {
        val all = Regex("\\[([^\\]]*)](?:/([0-9.]+))?|([^\\s\\[\\]/|]+)(?:/([0-9.]+))?").findAll(s).map { m ->
            val keys = if (m.groups[1] != null) m.groupValues[1].trim().split(Regex("[\\s,]+")) else listOf(m.groupValues[3])
            val beats = (m.groupValues[2] + m.groupValues[4]).ifEmpty { "1" }.toDoubleOrNull() ?: throw BadSound("'${m.value}' has a wrong length", at)
            if (beats <= 0 || beats > 64) throw BadSound("'${m.value}' must last up to 64 beats", at)
            val real = keys.filter { it != "-" && it.isNotEmpty() }
            for (k in real) if (drums) { if (k !in DRUMS) throw BadSound("there is no drum called $k. There are: ${DRUMS.joinToString()}", at) } else pitch(k, at)
            real to beats
        }.toList()
        if (all.isEmpty()) throw BadSound("there are no notes", at)
        return all
    }
    private val DRUMS = listOf("kick", "snare", "hat", "tom", "boom", "shaker")

    private val STEP = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)
    internal fun pitch(name: String, at: String): Double {
        val m = Regex("([A-G])([#b]?)([0-8])").matchEntire(name) ?: throw BadSound("'$name' isn't a note, such as C4, F#3 or Bb2", at)
        val k = STEP.getValue(m.groupValues[1][0]) + (when (m.groupValues[2]) { "#" -> 1; "b" -> -1; else -> 0 }) + 12 * (m.groupValues[3].toInt() + 1)
        return 440 * 2.0.pow((k - 69) / 12.0)
    }

    private fun tone(out: Sound, at: Double, seconds: Double, f: Double, kind: String, level: Double, side: Double) {
        val from = (at * R).toInt(); if (seconds <= 0) return
        val tail = when (kind) { "pad", "strings" -> 0.9; "piano" -> 0.5; "bell" -> 2.5; "pluck" -> 0.35; "flute", "horn" -> 0.25; else -> 0.12 }
        val rise = when (kind) { "pad" -> min(0.7, seconds * 0.5); "strings" -> min(0.35, seconds * 0.4); "flute" -> 0.06; "horn" -> 0.12; else -> 0.004 }
        val n = min(((seconds + tail) * R).toInt(), out.size - from); val l = sqrt(1 - side).toFloat(); val r = sqrt(side).toFloat()
        val p = DoubleArray(6); val low = Filter(); val low2 = Filter()
        for (i in 0 until n) {
            val t = i / R.toDouble(); val hold = (t / rise).coerceAtMost(1.0) * if (t > seconds) exp(-(t - seconds) * 5 / tail) else 1.0
            fun sine(k: Int, x: Double): Double { p[k] += f * x / R; return sin(2 * PI * p[k]) }
            fun rough(k: Int, x: Double): Double { p[k] += f * x / R; return saw(p[k], f * x) }
            val s = when (kind) {
                "pad" -> low.low(rough(0, 1.0) + rough(1, 1.004) + rough(2, 0.996) + sine(3, 0.5), min(6000.0, f * 2.5 + 250 * sin(2 * PI * 0.13 * t))) * 0.28
                "strings" -> { val v = 1 + 0.003 * sin(2 * PI * 5.2 * t) * min(1.0, t); low2.low(low.low(rough(0, v) + rough(1, v * 1.006) + rough(2, v * 0.995), f * 5 + 500), 5200.0) * 0.3 }
                "piano" -> { var x = 0.0; for (k in 0 until 6) x += sine(k, (k + 1) * (1 + 0.0004 * k * k)) * exp(-t * (0.9 + f / 500) * (1 + k * 0.7)) / (k + 1.0).pow(1.3); x * 0.55 }
                "pluck" -> low.low(rough(0, 1.0) + 0.5 * rough(1, 2.0), f + 5200 * exp(-t * 11)) * exp(-t * 4.5) * 0.6
                "bass" -> low.low(rough(0, 1.0) * 0.6 + sine(1, 1.0), 180 + f * 2 + 500 * exp(-t * 7)) * 0.8
                "flute" -> { val v = 1 + 0.005 * sin(2 * PI * 5 * t) * min(1.0, t * 2); (sine(0, v) + 0.22 * sine(1, 2 * v) + 0.06 * sine(2, 3 * v)) * 0.6 }
                "horn" -> low.low(rough(0, 1.0) + 0.6 * rough(1, 1.003), 350 + f * 3) * 0.4
                else -> { var x = 0.0; for ((k, h) in BELL.withIndex()) x += sine(k, h) * exp(-t * (1.1 + k * 1.3)) / (k + 1); x * 0.5 }
            } * hold * level
            out.left[from + i] += (s * l).toFloat(); out.right[from + i] += (s * r).toFloat()
        }
    }
    private val BELL = doubleArrayOf(1.0, 2.76, 5.4, 8.93, 0.5, 2.0)

    private fun hit(out: Sound, t: Double, drum: String, v: Double, rnd: Random) = when (drum) {
        "kick" -> drum(out, t, 130.0, 46.0, 0.13, v); "boom" -> drum(out, t, 80.0, 32.0, 0.6, v); "tom" -> drum(out, t, 170.0, 95.0, 0.18, v * 0.8)
        "snare" -> { drum(out, t, 210.0, 170.0, 0.06, v * 0.5); burst(out, t, 0.16, 3500.0, v * 0.6, rnd) }
        "hat" -> burst(out, t, 0.04, 9000.0, v * 0.35, rnd, 0.6); else -> burst(out, t, 0.08, 6500.0, v * 0.25, rnd, 0.35)
    }

    // The pieces that sounds are made of.

    private fun each(f: (Double) -> Double) = f
    private fun both(out: Sound, add: Boolean = false, f: (Int) -> (Double) -> Double) = listOf(out.left, out.right).forEachIndexed { side, b ->
        val g = f(side); for (i in b.indices) { val x = g(i / R.toDouble()).toFloat(); if (add) b[i] += x else b[i] = x }
    }
    private fun beats(seconds: Double, every: Double, f: (Double) -> Unit) { var t = 0.02; while (t < seconds) { f(t); t += every } }
    private inline fun put(out: Sound, at: Double, seconds: Double, side: Double, f: (Double) -> Double) {
        val from = (at * R).toInt(); val l = sqrt(2 * (1 - side)).toFloat(); val r = sqrt(2 * side).toFloat()
        for (i in 0 until min((seconds * R).toInt(), out.size - from)) { val s = f(i / R.toDouble()).toFloat(); out.left[from + i] += s * l; out.right[from + i] += s * r }
    }
    private fun drum(out: Sound, at: Double, high: Double, low: Double, fall: Double, v: Double) { var p = 0.0; put(out, at, fall * 7, 0.5) { t -> p += (low + (high - low) * exp(-t * 28)) / R; sin(2 * PI * p) * exp(-t / fall) * min(1.0, t * 800) * v } }
    private fun burst(out: Sound, at: Double, seconds: Double, tone: Double, v: Double, rnd: Random, side: Double = 0.5) { val f = Filter(); put(out, at, seconds * 2, side) { t -> f.band(noise(rnd), tone, 0.9) * exp(-t * 5 / seconds) * v * 1.6 } }
    private fun tick(out: Sound, at: Double, tone: Double, v: Double, rnd: Random) { var p = 0.0; put(out, at, 0.06, 0.5) { t -> p += tone / R; (sin(2 * PI * p) * exp(-t * 130) + noise(rnd) * exp(-t * 700) * 0.6) * v } }
    private fun clack(out: Sound, at: Double, v: Double, rnd: Random) { if (at * R >= out.size) return; drum(out, at, 190.0, 105.0, 0.035, v); burst(out, at, 0.05, 1900.0, v * 0.45, rnd); var p = 0.0; put(out, at, 0.2, 0.45) { t -> p += 1240.0 / R; sin(2 * PI * p) * exp(-t * 28) * v * 0.09 } }

    private fun noise(r: Random) = r.nextDouble() * 2 - 1
    /** A saw wave with its sharp corner rounded, so that high notes don't ring falsely. */
    private fun saw(p: Double, f: Double): Double {
        val x = p - floor(p); val d = min(0.5, abs(f) / R); var s = 2 * x - 1
        if (x < d) { val t = x / d; s -= t + t - t * t - 1 } else if (x > 1 - d) { val t = (x - 1) / d; s -= t * t + t + t + 1 }
        return s
    }
    private class Wander(private val r: Random, private val speed: Double) {
        private var a = r.nextDouble(); private var b = r.nextDouble(); private var x = 0.0
        fun next(): Double { x += speed / R; if (x >= 1) { x -= 1; a = b; b = r.nextDouble() }; val s = x * x * (3 - 2 * x); return a + (b - a) * s }
    }
    private class Filter {
        private var a = 0.0; private var b = 0.0; private var h = 0.0
        private fun run(x: Double, f: Double, q: Double) { val g = tan(PI * f.coerceIn(10.0, R * 0.45) / R); val k = 1 / q; h = (x - (k + g) * a - b) / (1 + g * (g + k)); val v = g * h; val m = v + a; a = v + m; val w = g * m; val l = w + b; b = w + l; band = m; low = l }
        private var band = 0.0; private var low = 0.0
        fun low(x: Double, f: Double): Double { run(x, f, 0.707); return low }
        fun band(x: Double, f: Double, q: Double): Double { run(x, f, q); return band }
        fun high(x: Double, f: Double): Double { run(x, f, 0.707); return h }
    }
    /** A simple echoing room. */
    private fun room(s: Sound, amount: Double) {
        for ((side, b) in listOf(s.left, s.right).withIndex()) {
            val wet = FloatArray(b.size); val back = (0.72 + 0.2 * amount).toFloat()
            for (d0 in intArrayOf(1687, 1601, 2053, 2251, 2399)) { val d = d0 + side * 37; val line = FloatArray(d); var damp = 0f
                for (i in b.indices) { val k = i % d; val y = line[k]; damp += (y - damp) * 0.45f; line[k] = b[i] + damp * back; wet[i] += y * 0.2f } }
            for (d0 in intArrayOf(347, 113)) { val d = d0 + side * 11; val line = FloatArray(d)
                for (i in b.indices) { val k = i % d; val y = line[k]; val x = wet[i] + y * 0.6f; line[k] = x; wet[i] = y - x * 0.6f } }
            for (i in b.indices) b[i] = (b[i] * (1 - 0.35 * amount) + wet[i] * amount).toFloat()
        }
    }

    private fun num(d: JsonObject, k: String, default: Double, low: Double, high: Double, at: String = ""): Double {
        val v = d[k] ?: return default; val where = if (at.isEmpty()) k else "$at.$k"
        val x = (v as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull ?: throw BadSound("$k must be a number", where)
        if (x < low || x > high) throw BadSound("$k must be between ${low.toBigDecimal().stripTrailingZeros().toPlainString()} and ${high.toBigDecimal().stripTrailingZeros().toPlainString()}", where)
        return x
    }
}
