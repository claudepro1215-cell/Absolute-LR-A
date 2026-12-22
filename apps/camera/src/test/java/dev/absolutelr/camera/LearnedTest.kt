package dev.absolutelr.camera

import dev.absolutelr.camera.capture.Learned
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnedTest {
    private class Memory : Learned.Store {
        val m = HashMap<String, String>()
        override fun get(key: String) = m[key]
        override fun set(key: String, value: String?) { if (value == null) m.remove(key) else m[key] = value }
        override fun clear() = m.clear()
    }
    private var time = 0L
    private fun learned(m: Memory, system: String = "HyperOS 1 / app 5") = Learned(m, system) { time }

    @Test fun `one bad moment does not leave the phone without RAW for ever`() {
        val m = Memory()
        val a = learned(m)
        assertTrue(a.worthTrying("0/RAW10_LIVE"))
        a.failed("0/RAW10_LIVE")
        assertFalse("not again right now", a.worthTrying("0/RAW10_LIVE"))
        time += Learned.REST_MS
        assertTrue("later, yes", a.worthTrying("0/RAW10_LIVE"))
        assertTrue("and when the app starts again too", learned(m).worthTrying("0/RAW10_LIVE"))
        a.worked("0/RAW10_LIVE")
        assertTrue(m.m.keys == setOf("system"))
    }

    @Test fun `a refusal, or failing on three occasions, is final`() {
        val m = Memory()
        val a = learned(m)
        a.refused("0/RAW16_LIVE")
        assertTrue(a.givenUp("0/RAW16_LIVE"))
        repeat(5) { a.failed("0/RAW10_LIVE") }
        assertFalse("five times in the same minute are one occasion", a.givenUp("0/RAW10_LIVE"))
        repeat(2) { time += Learned.REST_MS; a.failed("0/RAW10_LIVE") }
        assertTrue(a.givenUp("0/RAW10_LIVE"))
        assertFalse(learned(m).worthTrying("0/RAW10_LIVE"))
        assertTrue("each camera on its own", a.worthTrying("1/RAW10_LIVE"))
    }

    @Test fun `an update of the system or of the app starts over`() {
        val m = Memory()
        learned(m).refused("0/RAW10_LIVE")
        assertTrue(learned(m).givenUp("0/RAW10_LIVE"))
        assertTrue(learned(m, "HyperOS 2 / app 5").worthTrying("0/RAW10_LIVE"))
    }
}
