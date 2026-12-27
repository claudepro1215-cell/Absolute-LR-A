package dev.absolutelr.wall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetTest {
    @Test fun `sixty, and thirty with the saver or with heat`() {
        val b = Budget(); assertEquals(60, b.fps)
        b.conditions(0, true); assertEquals(30, b.fps)
        b.conditions(2, false); assertEquals(60, b.fps)
        b.conditions(3, false); assertEquals(30, b.fps)
        b.conditions(0, false); assertEquals(60, b.fps)
    }
    @Test fun `what is slow at the start does not count, what goes on does`() {
        val b = Budget(); repeat(40) { b.frame(true) }; repeat(900) { b.frame(it % 10 == 0) }; assertEquals(60, b.fps)
        repeat(180) { b.frame(true) }; assertEquals(30, b.fps)
        b.again(); assertEquals(60, b.fps)
    }
    @Test fun `after a whole day every frame still moves the same`() {
        val r = Rig(); repeat(24 * 3600 * 10) { r.step(0.1f) }
        val steps = (1..240).map { val before = r.spin; r.step(1 / 60f); r.spin - before }
        assertTrue(steps.all { kotlin.math.abs(it - 1 / 60.0) < 1e-6 })
    }
    @Test fun `the light of waking up ends by itself`() {
        val r = Rig(); repeat(180) { r.step(1 / 60f) }; r.pulse(0.3f); r.step(1 / 60f); assertTrue(!r.still)
        repeat(400) { r.step(1 / 60f) }; assertTrue(r.still)
    }
}
