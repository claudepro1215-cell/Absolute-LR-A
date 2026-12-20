package dev.absolutelr.cameraprobe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpticsTest {
    @Test fun equivalentFocal() {
        // 9.6 × 7.2 mm sensor → 12 mm diagonal; 5.6 mm lens ≈ 20 mm equivalent
        assertEquals(20.19f, Optics.equivalentFocal35(5.6f, 9.6f, 7.2f)!!, 0.01f)
    }

    @Test fun equivalentFocal_invalid() = assertNull(Optics.equivalentFocal35(0f, 9.6f, 7.2f))

    @Test fun minFocus() {
        assertEquals(10f, Optics.minFocusCm(10f)!!, 0.001f)
        assertNull(Optics.minFocusCm(0f))
    }

    @Test fun exposure() {
        assertEquals("1/8000 s", Optics.exposureLabel(125_000L))
        assertEquals("2.0 s", Optics.exposureLabel(2_000_000_000L))
    }
}
