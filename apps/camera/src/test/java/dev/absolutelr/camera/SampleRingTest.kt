package dev.absolutelr.camera

import dev.absolutelr.camera.live.Sample
import dev.absolutelr.camera.live.SampleRing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SampleRingTest {
    private val frame = 33_333L
    private fun fill(r: SampleRing, from: Int, to: Int) { for (i in from until to) r.add(Sample(ByteArray(10), i * frame, i % 30 == 0)) }

    @Test fun neverStartsWithoutAKeyFrame() {
        val r = SampleRing(1_700_000)
        r.add(Sample(ByteArray(1), 5, false))
        assertEquals(0, r.size)
        fill(r, 0, 200)
        assertTrue(r.around(199 * frame, 1_500_000, 0).first().key)
    }

    @Test fun memoryStaysBounded() {
        val r = SampleRing(1_700_000)
        fill(r, 0, 3000)
        assertTrue("guarda ${r.size} cuadros", r.size <= 51 + 30 + 1)
    }

    @Test fun clipCoversBothSidesOfThePhoto() {
        val r = SampleRing(1_700_000)
        fill(r, 0, 100)
        val shutter = 99 * frame
        r.hold(shutter - 1_500_000)
        fill(r, 100, 160)
        val clip = r.around(shutter, 1_500_000, 1_500_000)
        assertTrue(clip.first().key)
        assertTrue("antes", clip.first().ptsUs <= shutter - 1_500_000)
        assertTrue("después", clip.last().ptsUs >= shutter + 1_500_000 - frame)
        assertTrue("sin saltos", clip.zipWithNext().all { (a, b) -> b.ptsUs - a.ptsUs == frame })
        r.unhold()
        fill(r, 160, 400)
        assertTrue(r.size <= 82)
    }
}
