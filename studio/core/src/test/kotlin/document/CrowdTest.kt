package studio.bloodshot.core.document

import kotlin.test.*

class CrowdTest {
    /** [speeds]: work a second with one, two, three workers. */
    private fun run(vararg speeds: Double, room: Boolean = true, hot: Double = 1e9): Crowd {
        val c = Crowd(3); var u = 0.0; var t = 0.0
        while (t < 200) { t += 0.25; u += speeds[c.now - 1] * 0.25 * 10; c.look(u.toLong(), t, { room }, { t < hot }) }
        return c
    }
    @Test fun `it keeps only the workers that help`() {
        assertEquals(3, run(10.0, 18.0, 25.0).now); assertEquals(2, run(10.0, 18.0, 18.5).now); assertEquals(1, run(10.0, 10.3, 30.0).now)
        assertEquals(100.0, run(10.0, 9.0, 9.0).speed!!, 1.0)
    }
    @Test fun `memory and heat come first`() { assertEquals(1, run(10.0, 18.0, 25.0, room = false).now); assertEquals(1, run(10.0, 18.0, 25.0, hot = 100.0).now) }
}
