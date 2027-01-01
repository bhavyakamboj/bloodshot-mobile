package studio.bloodshot.core.document

import kotlinx.serialization.json.*
import kotlin.test.*

class MotionBlurTest {
    private fun film(clip: String = "", source: String = """{"type":"solid","color":"#FFFFFF"}""", more: String = "", n: Int = 240) =
        Json.parseToJsonElement("""{"version":1,"size":[1920,1080],"rate":"24","shutter_deg":180,"shutter_samples":8$more,"media":{"a":$source},"clips":[{"id":"a-1","src":"a","track":0,"at":0,"in":0,"duration":$n$clip}]}""").jsonObject
    private fun move(from: Int, to: Int, px: Int, ease: String = "linear") = ""","transform":{"tx":[{"at":$from,"value":0,"ease":"$ease"},{"at":$to,"value":$px}]}"""

    @Test fun `only fast parts are drawn more than once`() {
        assertEquals(listOf(RenderPiece(0, 240, 1)), MotionBlur.pieces(film(), 240, 240))
        assertEquals(listOf(RenderPiece(0, 240, 1)), MotionBlur.pieces(film(move(0, 240, 300)), 240, 240)) // a slow drift
        val p = MotionBlur.pieces(film(move(100, 140, 1600)), 240, 240)
        assertEquals(listOf(1, 8, 1), p.map { it.samples }); assertTrue(p[1].from <= 100 && p[1].until >= 140, "$p")
        assertEquals(4, MotionBlur.pieces(film(move(100, 140, 1600)), 240, 240, most = 4).maxOf { it.samples })
    }

    @Test fun `groups count from the start of the film, and holds are jumps`() {
        val g = film(""","parent":"g"""", more = ""","groups":{"g":{"transform":{"ty":[{"at":200,"value":0},{"at":230,"value":900}]}}}""")
        val s = MotionBlur.samples(g, 240); assertEquals(1, s[100]); assertEquals(8, s[215])
        assertTrue(MotionBlur.samples(film(move(0, 10, 0, "hold")), 240).all { it == 1 })
    }

    @Test fun `text, particles and things it doesn't know`() {
        val t = MotionBlur.samples(film(source = """{"type":"text","text":"Hi","size":200,"animator":{"ty":400,"selector":{"shape":"ramp_up","end":0.3,"offset":[{"at":0,"value":-0.3},{"at":20,"value":1}]}}}"""), 240)
        assertTrue(t[10] > 1); assertEquals(1, t[60])
        assertEquals(1, MotionBlur.samples(film(source = """{"type":"particles","speed":26}"""), 240)[5])
        assertEquals(8, MotionBlur.samples(film(source = """{"type":"particles","speed":1750}"""), 240)[5])
        assertTrue(MotionBlur.samples(film(source = """{"type":"comp","path":"x.json"}"""), 240).all { it == 8 })
    }

    @Test fun `pieces cover the film once, and a film without blur keeps none`() {
        for (longest in listOf(48, 240)) for (n in listOf(1, 30, 47, 241, 1000)) {
            val p = MotionBlur.pieces(film(move(20, 26, 900), n = n), n, longest)
            assertEquals((0 until n).toList(), p.flatMap { it.from until it.until }); assertTrue(p.all { it.frames in 1..longest })
        }
        val plain = JsonObject(film() - "shutter_deg" - "shutter_samples"); assertEquals(plain, MotionBlur.with(plain, 4))
        assertEquals(4, MotionBlur.with(film(), 4)["shutter_samples"]!!.jsonPrimitive.int)
    }
}
