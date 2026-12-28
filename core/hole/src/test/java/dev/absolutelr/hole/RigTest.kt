package dev.absolutelr.hole

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RigTest {
    private fun Rig.run(seconds: Float, fps: Int = 60, block: Rig.(Float) -> Unit) = repeat((seconds * fps).toInt()) { block(1f / fps) }

    @Test fun `turns for ever and at the pace that was asked`() {
        val slow = Rig(); val fast = Rig()
        slow.run(10f) { step(it, pace = 0.5f) }; fast.run(10f) { step(it, pace = 2f) }
        assertTrue(slow.spin > 60.0)
        assertEquals(4.0, (fast.spin - 60) / (slow.spin - 60), 0.4)
    }

    @Test fun `at rest only the matter moves`() {
        val r = Rig(Pose()); r.aim(Pose(cx = 0.9f)); r.run(4f) { step(it) }
        assertTrue(r.still); assertFalse(r.moved); assertEquals(0.9f, r.pose.cx, 0f)
        val spin = r.spin
        r.step(1 / 60f)
        assertFalse(r.moved); assertTrue(r.spin > spin)
    }

    @Test fun `the first time it is already in its place`() {
        val r = Rig(); r.place(Pose(cx = 1f, under = true)); r.step(1 / 60f)
        assertEquals(1f, r.pose.cx, 0f); assertTrue(r.pose.under); assertFalse(r.moved)
    }

    @Test fun `opening the app box comes closer without moving the composition`() {
        val r = Rig(); r.run(3f) { step(it) }
        r.step(1 / 60f, depth = 1f)
        assertTrue(r.zoom > 1.1f); assertFalse(r.moved)
        r.step(1 / 60f, depth = 0f)
        assertEquals(1f, r.zoom, 0.01f)
    }

    @Test fun `frozen, matter stops and the picture gets finished`() {
        val r = Rig(); r.aim(Pose(cx = 0.8f)); r.run(3f) { step(it, frozen = true) }
        assertEquals(60.0, r.spin, 0.0); assertEquals(40.0, r.time, 0.0); assertTrue(r.still)
    }

    @Test fun `calm jumps instead of travelling`() {
        val r = Rig(); r.aim(Pose(cx = 0.2f)); r.step(1 / 60f, calm = true)
        assertEquals(0.2f, r.pose.cx, 0f); assertEquals(0f, r.black, 0f)
        r.step(1 / 60f, calm = true); assertTrue(r.still)
    }

    @Test fun `the same path at 30 and at 120 frames per second`() {
        val a = Rig(); val b = Rig(); a.aim(Pose(cx = 1f)); b.aim(Pose(cx = 1f))
        a.run(0.5f, 30) { step(it) }; b.run(0.5f, 120) { step(it) }
        assertEquals(a.pose.cx, b.pose.cx, 0.002f)
    }

    @Test fun `after a whole day on screen every frame still moves the same`() {
        val r = Rig(); r.run(3f) { step(it) }
        repeat(24 * 3600 * 10) { r.step(0.1f) }
        val steps = (1..240).map { val before = r.spin; r.step(1 / 120f); r.spin - before }
        assertTrue(steps.all { kotlin.math.abs(it - 1 / 120.0) < 1e-6 })
    }

    @Test fun `a pulse ends by itself`() {
        val r = Rig(); r.run(3f) { step(it) }; r.pulse(1f); r.step(1 / 60f); assertFalse(r.still)
        r.run(6f) { step(it) }; assertTrue(r.still)
    }
}

class GovernorTest {
    @Test fun `never above what was chosen`() {
        val g = Governor(Power.SAVER); repeat(5000) { g.frame(false) }
        assertEquals(Tier.SAVER, g.tier); assertEquals(Brake.NONE, g.brake)
        assertEquals(Tier.MEDIUM, Governor(Power.BALANCED).tier); assertEquals(Tier.HIGH, Governor(Power.SMOOTH).tier)
    }

    @Test fun `low battery and heat bring it down and it comes back`() {
        val g = Governor(Power.SMOOTH)
        g.conditions(0, saving = true); assertEquals(Tier.MEDIUM, g.tier); assertEquals(Brake.BATTERY, g.brake)
        g.conditions(2, saving = false); assertEquals(Tier.MEDIUM, g.tier); assertEquals(Brake.HEAT, g.brake)
        g.conditions(3, saving = false); assertEquals(Tier.SAVER, g.tier); assertEquals(Brake.HEAT, g.brake)
        g.conditions(0, saving = false); assertEquals(Tier.HIGH, g.tier); assertEquals(Brake.NONE, g.brake)
    }

    @Test fun `low battery never touches the definition nor goes under 60`() {
        for (p in listOf(Power.SMOOTH, Power.BALANCED)) {
            val g = Governor(p); g.conditions(0, saving = true)
            assertEquals(1f, g.tier.scale, 0f); assertEquals(60, g.tier.fps)
        }
    }

    private fun Governor.until(tier: Tier, late: Boolean, most: Int = 1_000_000): Int { var n = 0; while (this.tier != tier && n < most) { frame(late); n++ }; return n }

    @Test fun `missed frames bring it down, one level at a time`() {
        val g = Governor(Power.SMOOTH)
        assertTrue(g.until(Tier.MEDIUM, late = true) in 30..180); assertEquals(Brake.SLOW, g.brake); assertEquals(1f, g.tier.scale, 0f)
        g.until(Tier.LOW, late = true); g.until(Tier.SAVER, late = true)
        repeat(500) { g.frame(true) }
        assertEquals(Tier.SAVER, g.tier)
    }

    @Test fun `a stumble is not a reason`() {
        val g = Governor(Power.SMOOTH)
        repeat(20) { g.frame(false) }; repeat(14) { g.frame(true) }; repeat(5000) { g.frame(it % 20 == 0) }
        assertEquals(Tier.HIGH, g.tier)
    }

    @Test fun `it climbs back soon after a bad moment, and waits longer each time`() {
        val g = Governor(Power.SMOOTH)
        val waits = (1..4).map { g.until(Tier.MEDIUM, late = true); g.until(Tier.HIGH, late = false) / 60 }
        assertTrue("$waits", waits[0] <= 15 && waits.zipWithNext().all { (a, b) -> b >= 2 * a - 1 })
    }

    @Test fun `the levels go from less to more`() {
        val t = Tier.entries
        assertTrue(t.zipWithNext().all { (a, b) -> a.scale <= b.scale && a.fps <= b.fps && a.dust <= b.dust })
    }
}
