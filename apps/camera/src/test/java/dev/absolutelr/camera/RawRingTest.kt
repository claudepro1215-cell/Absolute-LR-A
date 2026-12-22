package dev.absolutelr.camera

import dev.absolutelr.camera.capture.FrameClock
import dev.absolutelr.camera.capture.RawRing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RawRingTest {
    private val released = ArrayList<String>()
    private fun ring(n: Int) = RawRing<String, Int>(n) { released += it }

    @Test fun keepsOnlyTheNewest() {
        val r = ring(3)
        for (t in 1L..6L) { r.onImage(t, "i$t"); r.onMeta(t, t.toInt()) }
        assertEquals(listOf("i1", "i2", "i3"), released)
        assertEquals(3, r.ready)
    }

    @Test fun pairsWhateverTheOrder() {
        val r = ring(4)
        r.onMeta(10, 1); r.onImage(10, "a")
        r.onImage(20, "b"); assertEquals(1, r.ready); r.onMeta(20, 2)
        assertEquals(2, r.ready)
    }

    @Test fun takesTheFramesNearestToTheTouch() {
        val r = ring(6)
        for (t in listOf(100L, 133L, 166L, 200L, 233L)) { r.onImage(t, "i$t"); r.onMeta(t, 0) }
        assertEquals(listOf(166L, 200L, 133L), r.takeNear(170, 3) { _, _ -> true }.map { it.timestamp })
        assertEquals("lo que se tomó ya no está en el anillo", 2, r.held)
        assertTrue("y no lo libera el anillo sino quien lo usa", released.isEmpty())
    }

    @Test fun rejectedFramesStay() {
        val r = ring(6)
        for (t in 1L..4L) { r.onImage(t, "i$t"); r.onMeta(t, t.toInt()) }
        assertEquals(listOf(4L, 2L), r.takeNear(9, 5) { _, m -> m % 2 == 0 }.map { it.timestamp })
        assertEquals(2, r.held)
    }

    @Test fun framesOfAShotAreNeverDropped() {
        val r = ring(1)
        r.reserve(5)
        r.onImage(5, "disparo")
        for (t in 6L..9L) r.onImage(t, "i$t")
        assertTrue("disparo" !in released)
        assertNull("falta su información", r.takeReserved(5))
        r.onMeta(5, 7)
        assertEquals("disparo", r.takeReserved(5)?.image)
        assertNull(r.takeReserved(5))
    }

    @Test fun clearReleasesEverything() {
        val r = ring(5)
        r.reserve(1)
        for (t in 1L..4L) r.onImage(t, "i$t")
        r.clear()
        assertEquals(4, released.size)
        assertEquals(0, r.held)
    }

    @Test fun clockMeasuresRealFramesAndGaps() {
        val c = FrameClock()
        var t = 1_000L
        for (i in 0L until 60L) { c.onFrame(t, if (i < 30) i else i + 2); t += if (i == 40L) 66_666_666 else 33_333_333 }
        val r = assertNotNull(c.report()).let { c.report()!! }
        assertEquals(29.5f, r.fps, 0.4f)
        assertEquals(2, r.dropped)
        assertEquals(66.7f, r.worstMs, 0.2f)
        assertEquals(33_333_333L, c.medianNs())
    }
}
