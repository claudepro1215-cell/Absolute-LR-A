package dev.absolutelr.camera

import dev.absolutelr.camera.process.ShotSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShotSampleTest {
    private fun check(w: Int, h: Int, frames: Int, ten: Boolean): IntArray {
        val (x, y, cw, ch) = ShotSample.window(w, h, frames, ten)
        assertTrue("inside", x >= 0 && y >= 0 && x + cw <= w && y + ch <= h)
        assertEquals("keeps the colour pattern", 0, (x or y) and 3)
        assertEquals(0, (cw or ch) and 63)
        val bytes = frames * cw.toLong() * ch * (if (ten) 1.25 else 2.0)
        assertTrue("fits in a message: $bytes", bytes <= 21_000_000.0)
        assertTrue("in the middle", Math.abs(x + cw / 2 - w / 2) <= 4 && Math.abs(y + ch / 2 - h / 2) <= 4)
        return intArrayOf(cw, ch)
    }

    @Test fun `a sample fits in a message whatever the burst`() {
        for (frames in listOf(1, 4, 8, 14, 20)) for (ten in listOf(true, false)) check(4080, 3072, frames, ten)
        assertTrue("shows enough texture", check(4080, 3072, 8, true).min() >= 1024)
        assertTrue(check(4080, 3072, 14, true).min() >= 960)
    }

    @Test fun `a burst cropped by the zoom gives what it has`() {
        val (w, h) = check(1200, 900, 6, true)
        assertTrue(w >= 1152 && h >= 896)
        val (w2, h2) = check(4080, 640, 8, true)
        assertTrue("uses the width that is left: $w2×$h2", w2 > 2048 && h2 == 640)
    }
}
