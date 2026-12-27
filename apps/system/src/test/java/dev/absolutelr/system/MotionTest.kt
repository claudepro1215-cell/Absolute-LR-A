package dev.absolutelr.system

import dev.absolutelr.system.panel.Motion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The movement of the panel frame by frame, without a phone: that it is continuous, that it ends, and how long it takes. */
class MotionTest {
    private val hz = 120
    private val dt = 1f / hz

    /** Steps until it rests; returns how many milliseconds went by. */
    private fun Motion.settle(rate: Int = hz, each: () -> Unit = { }): Int { var n = 0; while (step(1f / rate)) { each(); n++; assertTrue("never rests", n < rate * 3) }; return n * 1000 / rate }

    /** Until what is seen is done: [part] of the way for all the pieces. */
    private fun Motion.arrives(to: Float, part: Float = 0.98f): Int {
        var n = 0
        while ((0 until pieces).any { abs(at(it) - to) > 1 - part }) { step(dt); n++; assertTrue(n < hz * 2) }
        return n * 1000 / hz
    }

    @Test fun `opens softly, and closes faster`() {
        val m = Motion(14)
        m.send(1f, 0f)
        val open = m.arrives(1f)
        m.settle(); m.send(0f, 0f)
        val close = m.arrives(0f)
        assertTrue("open $open ms", open in 480..640)
        assertTrue("close $close ms", close in 170..290)
        assertTrue(close < open)
    }

    @Test fun `rests exactly where it was going`() {
        val m = Motion(14)
        m.send(1f, 0f); m.settle()
        assertEquals(1f, m.lead, 0f); for (i in 0..13) assertEquals(1f, m.at(i), 0f)
        assertFalse(m.step(dt))
        m.send(0f, 0f); val ms = m.settle()
        assertEquals(0f, m.lead, 0f); for (i in 0..13) assertEquals(0f, m.at(i), 0f)
        assertTrue("the window goes away $ms ms after", ms < 300)
    }

    @Test fun `the pieces arrive one after another, and leave the other way round`() {
        val m = Motion(14)
        m.send(1f, 0f)
        repeat(hz / 12) { m.step(dt) }
        for (i in 1..13) assertTrue("$i before ${i - 1}", m.at(i) < m.at(i - 1))
        m.settle(); m.send(0f, 0f)
        repeat(hz / 12) { m.step(dt) }
        for (i in 1..13) assertTrue("$i after ${i - 1}", m.at(i) < m.at(i - 1))
    }

    @Test fun `never jumps, whatever the finger does`() {
        val m = Motion(14)
        val last = FloatArray(14)
        val lastSpeed = FloatArray(14)
        fun look(what: String) { for (i in 0..13) { val v = (m.at(i) - last[i]) / dt; assertTrue("$what: piece $i", abs(v - lastSpeed[i]) < 9f); last[i] = m.at(i); lastSpeed[i] = v } }
        fun go(n: Int, what: String) = repeat(n) { m.step(dt); look(what) }
        // pulls, stops, lets go slowly, changes its mind twice on the way, and flicks
        for (k in 1..40) { m.hold(k / 80f); m.step(dt); look("pull") }
        go(20, "stop"); m.send(1f, 0.4f); go(8, "open"); m.send(0f, 0f); go(8, "back"); m.send(1f, 6f); go(60, "flick"); m.send(0f, -8f); go(80, "away")
    }

    @Test fun `the same path at 60 and at 120 frames per second`() {
        val a = Motion(14); val b = Motion(14)
        a.send(1f, 2f); b.send(1f, 2f)
        repeat(9) { a.step(1 / 60f); b.step(1 / 120f); b.step(1 / 120f) }
        assertEquals(a.lead, b.lead, 0.002f)
        for (i in 0..13) assertEquals("piece $i", a.at(i), b.at(i), 0.03f)
    }

    @Test fun `it only goes past the end by what can be liked`() {
        val m = Motion(14)
        var most = 0f
        m.send(1f, 12f)
        m.settle { for (i in 0..13) most = maxOf(most, m.at(i)) }
        assertTrue("$most", most in 0.99f..1.06f)
        m.send(0f, 0f)
        var least = 1f
        m.settle { for (i in 0..13) least = minOf(least, m.at(i)) }
        assertTrue("$least", least > -0.02f)
    }

    @Test fun `a hitch does not make it leap`() {
        val m = Motion(14)
        m.send(1f, 0f); repeat(6) { m.step(dt) }
        val before = m.lead
        m.step(0.5f)
        assertTrue(m.lead - before < 0.45f)
    }

    @Test fun `on a phone that cannot keep up it still arrives on time`() {
        val m = Motion(14)
        m.send(1f, 0f)
        var n = 0
        while (m.step(0.2f)) n++
        assertTrue("$n frames of 200 ms", n <= 12)
    }

    @Test fun `the pace changes the time and not the shape`() {
        val slow = Motion(14).apply { pace = 0.6f }; val fast = Motion(14).apply { pace = 1.8f }
        slow.send(1f, 0f); fast.send(1f, 0f)
        assertTrue(slow.arrives(1f) > 2 * fast.arrives(1f))
    }

    @Test fun `a flick opens it sooner, but never at once`() {
        fun top(velocity: Float): Pair<Int, Float> {
            val m = Motion(14); var most = 0f; val last = FloatArray(14)
            for (k in 1..8) { m.hold(k / 32f); m.step(dt) }
            for (i in 0..13) last[i] = m.at(i)
            m.send(1f, velocity)
            var n = 0
            while ((0 until 14).any { abs(m.at(it) - 1f) > 0.02f }) { m.step(dt); n++; for (i in 0..13) { most = maxOf(most, (m.at(i) - last[i]) / dt); last[i] = m.at(i) } }
            return n * 1000 / hz to most
        }
        val calm = top(0f); val flick = top(12f)
        assertTrue("$flick against $calm", flick.first in 380..calm.first)
        assertTrue("no piece crosses in less than a sixth of a second: $flick", flick.second < 6f)
    }

    @Test fun `forty times without anything left behind`() {
        val m = Motion(14)
        repeat(40) { m.send(1f, 0f); m.settle(); m.send(0f, 0f); m.settle() }
        assertEquals(0f, m.lead, 0f); assertEquals(0f, m.speed, 0f)
    }

    @Test fun `the hole falls evenly in time, and is gone before the panel is`() {
        assertEquals(0f, Motion.fallen(1f), 0.001f); assertEquals(1f, Motion.fallen(0f), 0.001f)
        var last = 1f
        for (i in 0..100) { val v = Motion.fallen(i / 100f); assertTrue("the more open, the less fallen", v <= last + 1e-4f); last = v }
        val m = Motion(14).apply { jump(1f); send(0f, 0f) }
        val seen = mutableListOf<Float>(); var gone = -1; var end = -1
        for (n in 1..200) {
            val busy = m.step(1 / 120f); val f = Motion.fallen(m.lead); seen += f
            if (f >= 1f && gone < 0) gone = n
            if (!busy) { end = n; break }
        }
        assertTrue("gone at $gone, the panel at $end", gone in 14 until end)
        val steps = seen.take(gone).zipWithNext { a, b -> b - a }.drop(3).dropLast(1)
        assertTrue("no jumps: ${steps.max()}", steps.max() < 0.09f && steps.min() > 0.02f)
    }

    @Test fun `the hole is born evenly in time, and is whole before everything rests`() {
        assertEquals(1f, Motion.unborn(0f), 0.001f); assertEquals(0f, Motion.unborn(1f), 0.001f)
        var last = 1f
        for (i in 0..1000) { val v = Motion.unborn(i / 1000f); assertTrue("the more open, the more of it: $i", v <= last + 1e-4f); last = v }
        val m = Motion(14).apply { send(1f, 0f) }
        val seen = mutableListOf(1f); var whole = -1; var end = -1
        for (n in 1..300) {
            val busy = m.step(1 / 120f); val f = Motion.unborn(m.lead); seen += f
            if (f <= 0f && whole < 0) whole = n
            if (!busy) { end = n; break }
        }
        assertTrue("whole at $whole, at rest at $end", whole in 36..end)
        val steps = seen.zipWithNext { a, b -> a - b }
        assertTrue("no jumps: ${steps.max()}", steps.max() < 0.05f && steps.min() > -1e-4f)
    }

    @Test fun `both ways of the hole say the same at the ends`() {
        // it changes from one to the other there, and it must not be seen
        assertEquals(Motion.fallen(0f), Motion.unborn(0f), 0.001f); assertEquals(Motion.fallen(1f), Motion.unborn(1f), 0.001f)
    }
}
