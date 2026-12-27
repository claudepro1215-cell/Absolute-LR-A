package dev.absolutelr.system

import dev.absolutelr.system.panel.IslandSigns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the middle of the bar belongs to the island of HyperOS, and which part it is. */
class IslandTest {
    private val at = 5_000_000L
    private fun signs() = IslandSigns(linger = 600_000, proof = 60_000).apply { told(true) }

    @Test fun `if Android says nothing, its place is free`() {
        assertTrue(IslandSigns().there(at))
        assertTrue(signs().apply { told(false) }.there(at))
        assertFalse("nothing plays and nothing arrived", signs().there(at))
    }

    @Test fun `with music it is free, and for a while after a pause`() {
        val s = signs()
        s.music(true, null); assertTrue(s.there(at)); assertNull("only the music can change it", s.next(at))
        s.music(false, at); assertTrue(s.there(at + 599_000)); assertEquals(1_000L, s.next(at + 599_000))
        assertFalse(s.there(at + 600_000)); assertNull(s.next(at + 600_000))
        s.music(false, null); assertFalse("the app of the music was closed", s.there(at + 1))
    }

    @Test fun `with a notice made for it, until the last one goes`() {
        val s = signs()
        s.notice("ride", true); s.notice("timer", true); s.notice("chat", false)
        assertTrue(s.there(at)); s.notice("ride", false); assertTrue(s.there(at))
        s.notice("timer", false); assertFalse("the same one, sent again without it", s.there(at))
        s.only(listOf("ride")); assertTrue(s.there(at)); s.only(emptyList()); assertFalse(s.there(at))
    }

    @Test fun `if nobody said that it was there, the first touch does`() {
        val s = signs()
        s.touched(at); assertTrue(s.there(at + 1)); assertTrue(s.there(at + 59_999)); assertFalse(s.there(at + 60_000))
        assertEquals(60_000L, s.next(at))
        assertFalse("the clock went back", s.there(at - 5))
    }

    @Test fun `its place is around the camera, and there is always a side for the finger`() {
        // the 12T Pro: 1220 pixels, and the island of the music measured in a capture goes from 444 to 781
        val p = IslandSigns.place(1220, 610, 0.40f)
        assertTrue("$p", p.first < 444 - 24 && p.last > 781 + 24)
        assertEquals(366..854, p)
        for (share in listOf(0.28f, 0.40f, 0.60f, 1f)) for (camera in listOf(null, 0, 430, 610, 790, 1200)) IslandSigns.place(1220, camera, share).let {
            assertTrue("$camera $share $it", it.first >= 183 && it.last <= 1220 - 183 && it.first < it.last)
        }
        assertEquals("a camera in the corner has no island around it", IslandSigns.place(1080, null, 0.4f), IslandSigns.place(1080, 90, 0.4f))
    }
}
