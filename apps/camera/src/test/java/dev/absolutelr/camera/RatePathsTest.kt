package dev.absolutelr.camera

import dev.absolutelr.camera.capture.Learned
import dev.absolutelr.camera.video.RatePaths
import dev.absolutelr.camera.video.VideoPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RatePathsTest {
    private class Memory : Learned.Store {
        val m = HashMap<String, String>()
        override fun get(key: String) = m[key]
        override fun set(key: String, value: String?) { if (value == null) m.remove(key) else m[key] = value }
        override fun clear() = m.clear()
    }
    private val all = VideoPath.entries

    @Test fun `what keeps the rate is not touched`() {
        val p = RatePaths(Memory(), "a")
        assertEquals(VideoPath.PLAIN, p.pick("4K 60", 60, all))
        assertFalse(p.measured("4K 60", VideoPath.PLAIN, 59.9f, 60, all))
        assertEquals(VideoPath.PLAIN, p.pick("4K 60", 60, all))
    }

    @Test fun `each way is tried once and the fastest stays`() {
        val p = RatePaths(Memory(), "a")
        assertTrue(p.measured("4K 60", VideoPath.PLAIN, 41f, 60, all))
        assertEquals(VideoPath.PURPOSE, p.pick("4K 60", 60, all))
        assertTrue(p.measured("4K 60", VideoPath.PURPOSE, 30f, 60, all))
        assertTrue(p.measured("4K 60", VideoPath.LIGHT, 38f, 60, all))
        assertEquals(VideoPath.PLAIN, p.pick("4K 60", 60, all))
        assertFalse(p.measured("4K 60", VideoPath.PLAIN, 35f, 60, all))   // the end: it does not go round again
    }

    @Test fun `the first that reaches the rate wins, and a hot moment does not change it`() {
        val m = Memory()
        val p = RatePaths(m, "a")
        p.measured("4K 60", VideoPath.PLAIN, 30f, 60, all)
        assertFalse(p.measured("4K 60", VideoPath.PURPOSE, 60f, 60, all))
        assertFalse(p.measured("4K 60", VideoPath.PURPOSE, 44f, 60, all))
        assertEquals(VideoPath.PURPOSE, RatePaths(m, "a").pick("4K 60", 60, all))
        assertEquals(VideoPath.PLAIN, RatePaths(m, "b").pick("4K 60", 60, all))   // another version starts over
        assertEquals(VideoPath.PLAIN, p.pick("1080p 60", 60, listOf(VideoPath.PLAIN)))
    }
}
