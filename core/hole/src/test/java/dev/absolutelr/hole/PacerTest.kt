package dev.absolutelr.hole

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PacerTest {
    /** Which refreshes get a frame, with the small differences that real ones have. */
    private fun run(display: Double, fps: Int, refreshes: Int = 240): List<Int> {
        val p = Pacer(); val beat = 1e9 / display
        return (0 until refreshes).filter { i -> p.turn((1e9 + i * beat + if (i % 3 == 0) 40_000 else -40_000).toLong(), beat.toLong(), fps) }
    }
    private fun gaps(l: List<Int>) = l.zipWithNext { a, b -> b - a }.toSet()

    @Test fun `as fast as the display when it can`() {
        assertEquals(setOf(1), gaps(run(120.0, 120))); assertEquals(setOf(1), gaps(run(90.0, 120))); assertEquals(setOf(1), gaps(run(60.0, 120)))
    }

    @Test fun `every frame lasts the same`() {
        assertEquals(setOf(2), gaps(run(120.0, 60))); assertEquals(setOf(4), gaps(run(120.0, 30))); assertEquals(setOf(3), gaps(run(90.0, 30)))
        assertEquals(setOf(2), gaps(run(60.0, 30))); assertEquals(setOf(1), gaps(run(60.0, 60)))
        // 60 does not fit in 90 a whole number of times: better one of each than two and one
        assertEquals(setOf(1), gaps(run(90.0, 60)))
    }

    @Test fun `the display changes its rate and no frame is left waiting`() {
        val p = Pacer(); var t = 1_000_000_000L; val slow = 16_666_667L; val fast = 8_333_333L
        repeat(10) { assertTrue(p.turn(t, slow, 120)); t += slow }
        repeat(10) { assertTrue(p.turn(t, fast, 120)); t += fast }
        // and from 60 to 120 of our own
        p.turn(t, fast, 60); t += fast
        assertFalse(p.turn(t, fast, 60)); assertTrue(p.turn(t, fast, 120))
    }

    @Test fun `late is a refresh that went by empty`() {
        val p = Pacer(); val beat = 8_333_333L
        p.turn(1_000_000_000L, beat, 60)
        assertFalse(p.late(2 * beat, beat)); assertTrue(p.late(3 * beat, beat))
    }
}

class MeterTest {
    @Test fun `counts what happened and nothing else`() {
        val m = Meter(100)
        assertEquals(0, m.read().frames)
        repeat(250) { m.frame(8.3f, false, 0.5f) }
        m.frame(25f, true, 0.5f)
        val r = m.read()
        assertEquals(100, r.frames); assertEquals(1, r.late); assertEquals(8.3f, r.median, 0f); assertEquals(25f, r.worst, 0f); assertEquals(0.5f, r.cpu, 0.01f)
        assertEquals(0f, r.gpu, 0f)
        m.gpu(2f); assertEquals(2f, m.read().gpu, 0f)
    }
}
