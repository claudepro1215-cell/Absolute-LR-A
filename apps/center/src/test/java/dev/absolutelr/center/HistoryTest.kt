package dev.absolutelr.center

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTest {

    @Test fun missingReadingsBecomeNaN() {
        val h = History().append(currentMa = 500f, batteryTempC = null, headroom = 0.4f, primeCoreMhz = null)
        assertEquals(listOf(500f), h.currentMa)
        assertTrue(h.batteryTempC.single().isNaN())
        assertTrue(h.primeCoreMhz.single().isNaN())
    }

    @Test fun seriesStayAligned() {
        var h = History()
        repeat(10) { i -> h = h.append(i.toFloat(), null, i.toFloat(), null) }
        assertEquals(10, h.currentMa.size)
        assertEquals(10, h.batteryTempC.size)
        assertEquals(10, h.headroom.size)
        assertEquals(10, h.primeCoreMhz.size)
    }

    @Test fun capsAtMaxSamplesKeepingNewest() {
        var h = History()
        repeat(History.MAX_SAMPLES + 25) { i -> h = h.append(i.toFloat(), null, null, null) }
        assertEquals(History.MAX_SAMPLES, h.currentMa.size)
        assertEquals((History.MAX_SAMPLES + 24).toFloat(), h.currentMa.last())
        assertEquals(25f, h.currentMa.first())
    }
}
