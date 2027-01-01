package studio.bloodshot.core.sound

import kotlinx.serialization.json.*
import java.io.File
import kotlin.math.*
import kotlin.test.*

class SynthTest {
    private fun d(s: String) = Json.parseToJsonElement(s).jsonObject
    private val music = """{"type":"music","seconds":8,"bpm":84,"parts":[{"instrument":"pad","notes":"[D3 F3 A3]/4 [Bb2 D3 F3]/4","level":0.5},{"instrument":"piano","notes":"A4/1 F4/1 D5/2 -/1 C5/1 A4/2"},{"instrument":"bass","notes":"D2/4 Bb1/4"},{"instrument":"strings","notes":"D4/8"},{"instrument":"drums","notes":"kick/1 hat/1 snare/1 [hat shaker]/1","start":4},{"instrument":"flute","notes":"D5/2"},{"instrument":"pluck","notes":"D4/0.5"},{"instrument":"bell","notes":"D6/8"}]}"""

    @Test fun `every sound is there, clean and the same each time`() {
        val save = System.getenv("SOUND_OUT")?.let { File(it).apply { mkdirs() } }
        for ((k, usual) in Synth.KINDS) {
            val x = if (k == "music") d(music) else d("""{"type":"$k"${if (usual == 0.0) ",\"seconds\":5" else ""}}""")
            val s = Synth.make(x); save?.let { s.write(File(it, "$k.wav")) }
            assertEquals(((if (k == "music") 8.0 else if (usual == 0.0) 5.0 else usual) * Sound.RATE).roundToInt(), s.size, k)
            assertTrue((s.left + s.right).all { it.isFinite() }, k); assertTrue(s.peak() in 0.4f..0.81f, "$k ${s.peak()}")
            val loud = sqrt(s.left.sumOf { it.toDouble() * it } / s.size); assertTrue(loud > if (k in setOf("clock", "click")) 0.005 else 0.02, /* short ticks are mostly silence */ "$k is nearly silent: $loud")
            assertTrue(abs(s.left.average()) < 0.01, "$k sits off centre"); assertTrue(abs(s.left.last()) < 0.01, k)
            if (k in setOf("wind", "click", "bell")) assertContentEquals(s.left, Synth.make(x).left, k)
        }
    }

    @Test fun `mistakes name their place`() {
        for ((bad, at) in listOf("""{"type":"dog"}""" to "type", """{"type":"wind"}""" to "seconds", """{"type":"boom","loud":1}""" to "loud", """{"type":"bell","note":"H4"}""" to "note",
            """{"type":"music","seconds":4,"parts":[{"instrument":"piano","notes":"C4 X9"}]}""" to "parts[0].notes", """{"type":"wind","seconds":9999}""" to "seconds"))
            assertEquals(at, assertFailsWith<BadSound>(bad) { Synth.make(d(bad)) }.at)
        assertEquals(listOf(listOf("C4") to 1.0, listOf("E4", "G4") to 2.0, emptyList<String>() to 0.5), Synth.notes("C4 | [E4 G4]/2 -/0.5", ""))
        assertEquals(440.0, Synth.pitch("A4", ""), 1e-6); assertEquals(Synth.pitch("C#4", ""), Synth.pitch("Db4", ""))
    }

    @Test fun `the mix follows the clips`() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        try {
            val s = Sounds(dir); val p = s.make(d("""{"type":"hum","seconds":4}""")); assertEquals(p, s.make(d("""{"seconds":4,"type":"hum"}""")))
            val film = d("""{"rate":"24","media":{"a":"$p","b":{"type":"solid"}},"clips":[{"id":"1","src":"a","at":24,"in":0,"duration":48,"gain_db":-6,"fade_in":12,"fade_out":12},{"id":"2","src":"b","at":0,"in":0,"duration":96}]}""")
            val m = s.mix(film, 96)!!; assertEquals(4 * Sound.RATE, m.size)
            fun top(a: Double, b: Double) = (a * Sound.RATE).toInt().until((b * Sound.RATE).toInt()).maxOf { abs(m.left[it]) }
            assertEquals(0f, top(0.0, 0.99)); assertEquals(0f, top(3.01, 4.0)); assertTrue(top(1.5, 2.5) > 0.05); assertTrue(top(1.0, 1.05) < top(1.5, 2.5) / 3)
            File(dir, p).delete(); s.complete(); assertTrue(File(dir, p).exists())
            assertNull(s.mix(d("""{"rate":"24","media":{"b":{"type":"solid"}},"clips":[{"id":"2","src":"b","at":0,"in":0,"duration":96}]}"""), 96))
        } finally { dir.deleteRecursively() }
    }
}
