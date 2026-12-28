package dev.absolutelr.hole

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

class VisitorsTest {
    private val side = Pose(cx = 1f, cy = 0.525f, shadow = 0.2f, under = true)
    private val film = Pose(cx = 0.666f, cy = 0.0792f, shadow = 0.1791f, under = true, low = true)
    private val wide = 0.45f
    private fun Visitors.run(seconds: Float, traffic: Traffic, each: () -> Unit = {}) = repeat((seconds * 60).toInt()) { step(1 / 60f, traffic, side, wide); each() }

    @Test fun `nobody comes if nobody is wanted, unless called`() {
        val v = Visitors(Random(1)); v.run(3600f, Traffic.NONE)
        assertNull(v.guest); assertTrue(v.worlds.all { it == 0f })
        v.call(Guest.PLANET); v.run(1f, Traffic.NONE); assertEquals(Guest.PLANET, v.guest); assertNotEquals(0f, v.worlds[4])
        v.run(40f, Traffic.NONE); assertNull(v.guest); assertTrue(v.worlds.all { it == 0f })
    }

    @Test fun `from time to time is not all the time`() {
        fun visits(t: Traffic): Pair<Int, Float> {
            val v = Visitors(Random(7)); var n = 0; var busy = 0; var before: Guest? = null; var frames = 0
            v.run(3 * 3600f, t) { frames++; if (v.guest != null) busy++; if (v.guest != null && before == null) n++; before = v.guest }
            return n to busy.toFloat() / frames
        }
        val (few, some) = visits(Traffic.SOMETIMES); val (many, most) = visits(Traffic.OFTEN)
        assertTrue("$few", few in 55..100); assertTrue("$some", some < 0.25f)
        assertTrue("$many", many > 2 * few); assertTrue("$most", most < 0.7f)
    }

    @Test fun `the first one does not make itself wait`() {
        repeat(40) { seed -> val v = Visitors(Random(seed)); var came = false; v.run(41f, Traffic.SOMETIMES) { came = came || v.guest != null }; assertTrue(came) }
    }

    @Test fun `every one of them comes, never the same twice in a row`() {
        val v = Visitors(Random(3)); val seen = mutableListOf<Guest>(); var before: Guest? = null
        v.run(12 * 3600f, Traffic.OFTEN) { val g = v.guest; if (g != null && before == null) seen += g; before = g }
        assertEquals(Guest.entries.toSet(), seen.toSet()); assertTrue(seen.zipWithNext().none { (a, b) -> a == b })
        assertTrue(seen.count { it == Guest.SIGNATURE } < seen.count { it == Guest.PLANET })
    }

    @Test fun `they come in and go out without appearing or vanishing in the middle`() {
        for (g in listOf(Guest.PLANET, Guest.RINGED, Guest.MOON, Guest.PROBE)) for (seed in 0..9) {
            val v = Visitors(Random(seed)); v.call(g)
            var i = 0 // the moon and its planet change places: the big one
            val places = mutableListOf<Float>() // across the screen, 0 to 1
            v.run(g.seconds - 0.05f, Traffic.NONE) { i = if (v.worlds[10] > v.worlds[2]) 8 else 0; places += 1f + v.worlds[i] * (side.shadow / 2.598f) / wide }
            val reach = v.worlds[i + 2] * (side.shadow / 2.598f) / wide * (if (g == Guest.RINGED) 2.25f else 1f)
            for (x in listOf(places.first(), places.last())) assertTrue("$g $x", x < -reach + 0.02f || x > 1f + reach - 0.02f)
            assertTrue(places.zipWithNext().all { (a, b) -> abs(a - b) < 0.02f })
        }
    }

    @Test fun `the comet ends in the hole, and light runs through the disk`() {
        val v = Visitors(Random(5)); v.call(Guest.COMET); var last = 99f
        v.run(Guest.COMET.seconds - 0.05f, Traffic.NONE) { last = hypot(v.worlds[0], v.worlds[1]) }
        assertTrue("$last", last < 3.5f); assertFalse(v.fell)
        v.run(0.2f, Traffic.NONE); assertTrue(v.fell)
        val r = Rig(side); repeat(300) { r.step(1 / 60f) }; r.visitors.call(Guest.COMET)
        repeat(601) { r.step(1 / 60f) }; assertFalse(r.visitors.fell); assertTrue(r.energy > 0f || r.wave > 0f)
    }

    @Test fun `with the hole above, they pass below it`() {
        val u = film.shadow / 2.598f
        for (g in listOf(Guest.PLANET, Guest.RINGED, Guest.MOON)) for (seed in 0..9) {
            val v = Visitors(Random(seed)); v.call(g)
            repeat((g.seconds * 60).toInt() - 3) { v.step(1 / 60f, Traffic.NONE, film, wide); val y = film.cy - v.worlds[1] * u; assertTrue("$g $y", y in 0.5f..0.85f) }
        }
        val v = Visitors(Random(5)); v.call(Guest.COMET); var last = 99f
        repeat((Guest.COMET.seconds * 60).toInt() - 3) { v.step(1 / 60f, Traffic.NONE, film, wide); last = hypot(v.worlds[0], v.worlds[1]) }
        assertTrue("$last", last < 3.5f)
    }

    @Test fun `the letters are written and let go`() {
        val v = Visitors(Random(5)); v.call(Guest.SIGNATURE); v.run(5f, Traffic.NONE); assertEquals(1f, v.gather, 0f)
        v.run(5.1f, Traffic.NONE); assertEquals(0f, v.gather, 0f)
    }
}

class SkyTest {
    @Test fun `the lock screen and home share the same sky, and it does not run twice as fast`() {
        val sky = Sky(); val lock = Rig(sky = sky); val home = Rig(sky = sky)
        lock.lead(); repeat(120) { lock.step(1 / 60f) }
        assertEquals(lock.spin, home.spin, 0.0)
        home.lead(); val before = sky.time
        repeat(60) { lock.step(1 / 60f); home.step(1 / 60f) }
        assertEquals(before + 1.0, sky.time, 1e-3)
        home.yieldLead(); repeat(60) { lock.step(1 / 60f) }; assertEquals(before + 2.0, sky.time, 1e-3)
    }

    @Test fun `who comes later finds the disk already open`() {
        val sky = Sky(); val a = Rig(sky = sky); assertEquals(1f, a.black, 0f); repeat(200) { a.step(1 / 60f) }
        val b = Rig(sky = sky); assertEquals(1f, b.reveal, 0f); assertEquals(0f, b.black, 0f)
    }

    @Test fun `seen from the other side goes through black`() {
        val r = Rig(); repeat(200) { r.step(1 / 60f) }; r.aim(Pose(under = true)); r.step(1 / 60f)
        assertTrue(r.pose.under); assertTrue(r.black > 0.9f)
    }
}
