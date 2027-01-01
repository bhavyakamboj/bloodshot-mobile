package studio.bloodshot.core.document

import kotlin.test.*

class CrowdTest {
    /** [speeds]: work a second with one, two, three workers. */
    private fun run(vararg speeds: Double, room: Boolean = true, hot: Double = 1e9, c: Crowd = Crowd(3)): Crowd {
        var u = 0.0; var t = 0.0
        while (t < 200) { t += 0.25; u += speeds[c.now - 1] * 0.25 * 10; c.look(u.toLong(), t, { room }, { t < hot }) }
        return c
    }
    @Test fun `it keeps only the workers that help`() {
        assertEquals(3, run(10.0, 18.0, 25.0).now); assertEquals(2, run(10.0, 18.0, 18.5).now); assertEquals(1, run(10.0, 10.3, 30.0).now)
        assertEquals(100.0, run(10.0, 9.0, 9.0).speed!!, 1.0)
    }
    @Test fun `heavy mode begins with more, and takes smaller gains`() {
        fun heavy() = Crowd(6, first = 2, gain = 1.03, watch = 8.0)
        assertEquals(2, heavy().now); assertEquals(4, run(10.0, 18.0, 19.0, 20.0, 20.1, 30.0, c = heavy()).now); assertEquals(6, run(10.0, 18.0, 25.0, 30.0, 35.0, 40.0, c = heavy()).now)
        assertEquals(2, run(10.0, 18.0, 17.0, c = heavy()).now); assertEquals(1, Crowd(1, first = 2).now)
    }
    @Test fun `one that runs out of memory costs one worker, not all`() { val c = Crowd(3, first = 3); c.fewer(1.0); assertEquals(2, c.now); c.fewer(2.0); c.fewer(3.0); assertEquals(1, c.now) }
    @Test fun `memory and heat come first`() { assertEquals(1, run(10.0, 18.0, 25.0, room = false).now); assertEquals(1, run(10.0, 18.0, 25.0, hot = 100.0).now) }
}
