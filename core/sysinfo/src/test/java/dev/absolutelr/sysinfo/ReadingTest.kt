package dev.absolutelr.sysinfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingTest {

    @Test fun measuredIsAvailable() = assertTrue(Reading.measured(42).isAvailable)

    @Test fun estimatedIsAvailable() {
        val r = Reading.estimated(1.5f, "V × I")
        assertTrue(r.isAvailable)
        assertEquals(Quality.ESTIMATED, r.quality)
        assertEquals("V × I", r.note)
    }

    @Test fun unavailableHasNoValueButHasReason() {
        val r = Reading.unavailable<Int>("SELinux")
        assertFalse(r.isAvailable)
        assertNull(r.value)
        assertEquals("SELinux", r.note)
    }

    /** A value tagged UNAVAILABLE must never render as a number. */
    @Test fun valueWithUnavailableQualityIsNotAvailable() =
        assertFalse(Reading(7, Quality.UNAVAILABLE, "stale").isAvailable)
}
