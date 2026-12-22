package dev.absolutelr.camera

import dev.absolutelr.camera.preview.PreviewMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewMeterTest {
    private fun grey(v: Int) = 0xFF shl 24 or (v shl 16) or (v shl 8) or v

    @Test fun flatGreyReadsItsOwnLuminance() {
        assertEquals(0.2140f, PreviewMeter.key(IntArray(120 * 160) { grey(127) }, 120, 160), 0.004f)
        assertEquals(1f, PreviewMeter.key(IntArray(120 * 160) { grey(255) }, 120, 160), 1e-3f)
    }

    @Test fun theCentreWeighsMore() {
        val w = 120
        val h = 160
        val centre = IntArray(w * h) { val x = it % w - w / 2; val y = it / w - h / 2; if (x * x + y * y < 900) grey(230) else grey(60) }
        val edge = IntArray(w * h) { if (it < 2827) grey(230) else grey(60) }  // same number of bright pixels, at the top
        assertTrue(PreviewMeter.key(centre, w, h) > PreviewMeter.key(edge, w, h) * 1.1f)
    }

    @Test fun histogramCountsBurntPixels() {
        val h = PreviewMeter.histogram(IntArray(1000) { if (it < 100) grey(255) else grey(100) })
        assertEquals(10f, h.clippedPct, 0.01f)
        assertEquals(1f, h.bins[100 shr 2], 1e-6f)
    }

    @Test fun assistsMarkWhatTheyShould() {
        val w = 40
        val h = 40
        val img = IntArray(w * h) { if (it % w < 20) grey(255) else if (it % w == 30) grey(200) else grey(40) }
        val out = IntArray(w * h)
        PreviewMeter.assist(img, w, h, zebra = true, peaking = true, phase = 0, out = out)
        val row = out.copyOfRange(20 * w, 21 * w)
        assertTrue("cebra en lo quemado", row.take(19).any { it != 0 } && row.take(19).any { it == 0 })
        assertTrue("borde nítido marcado", row[30] != 0)
        assertEquals("zona lisa limpia", 0, row[26])
    }
}
