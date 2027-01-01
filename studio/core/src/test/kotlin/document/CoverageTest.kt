package studio.bloodshot.core.document

import kotlinx.serialization.json.*
import kotlin.test.*

class CoverageTest {
    private fun gaps(clips: String, groups: String = "{}") = Coverage.gaps(Json.parseToJsonElement("""{"size":[1920,1080],"rate":"24","groups":$groups,"media":{"a":{"type":"gradient","from":"#000000","to":"#112233"},"k":{"type":"solid","color":"#000000"},"t":{"type":"text","text":"x"}},"clips":[$clips]}""").jsonObject, 200)
    private fun c(at: Int, n: Int, more: String = "") = """{"id":"c$at","src":"a","track":0,"at":$at,"in":0,"duration":$n$more}"""

    @Test fun `it finds holes, fades through black and edges that slide into view`() {
        assertEquals(emptyList(), gaps(c(0, 100) + "," + c(100, 100)))
        assertEquals(listOf(100..109), gaps(c(0, 100) + "," + c(110, 90)))
        assertEquals(listOf(91..109), gaps(c(0, 100, ""","fade_out":10""") + "," + c(100, 100, ""","fade_in":10""")))
        assertEquals(emptyList(), gaps(c(0, 110, ""","fade_out":10""") + "," + c(100, 100)))
        assertEquals(emptyList(), gaps(c(5, 190, ""","fade_in":10,"fade_out":10"""))) // from black, and back to it
        val slide = """{"g":{"transform":{"tx":[{"at":50,"value":0},{"at":60,"value":-200},{"at":70,"value":0}]}}}"""
        assertEquals(1, gaps(c(0, 200, ""","parent":"g""""), slide).size)
        assertEquals(emptyList(), gaps(c(0, 200, ""","parent":"g","rect":[-300,0,2520,1080]"""), slide))
        assertEquals(emptyList(), gaps(c(0, 200, ""","transform":{"scale_x":1.1,"scale_y":1.1,"tx":80}""")))
        assertEquals(emptyList(), gaps("""{"id":"t","src":"t","at":0,"in":0,"duration":200}""")) // words on black
    }

    @Test fun `it finds a black sheet over the scenes, but not a black background`() {
        fun sheet(track: Int, more: String) = """{"id":"k","src":"k","track":$track,"at":80,"in":0,"duration":40$more}"""
        val g = gaps(c(0, 200) + "," + sheet(50, ""","fade_in":10,"fade_out":10""")).single(); assertTrue(g.first in 86..90 && g.last in 109..113, "$g")
        assertEquals(1, gaps(c(0, 200) + "," + sheet(50, ""","transform":{"opacity":[{"at":0,"value":0},{"at":20,"value":1},{"at":40,"value":0}]}""")).size)
        assertEquals(emptyList(), gaps(c(0, 200) + "," + sheet(50, ""","opacity":0.4""")))
        assertEquals(emptyList(), gaps("""{"id":"k","src":"k","track":0,"at":0,"in":0,"duration":200}""" + "," + c(0, 200).replace("\"track\":0", "\"track\":1")))
    }
}
