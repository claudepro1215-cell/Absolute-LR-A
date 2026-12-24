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
        assertTrue(slow.spin > 60f)
        assertEquals(4f, (fast.spin - 60f) / (slow.spin - 60f), 0.4f)
    }

    @Test fun `at rest the paths of light are not computed again`() {
        val r = Rig(Pose()); r.aim(Pose(cx = 0.9f)); r.run(4f) { step(it) }
        assertTrue(r.still); assertFalse(r.moved); assertEquals(0.9f, r.pose.cx, 0f)
        val spin = r.spin
        r.step(1 / 60f)
        assertFalse(r.moved); assertTrue(r.spin > spin)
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
        assertEquals(60f, r.spin, 0f); assertEquals(40f, r.time, 0f); assertTrue(r.still)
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

    @Test fun `a pulse ends by itself`() {
        val r = Rig(); r.run(3f) { step(it) }; r.pulse(1f); r.step(1 / 60f); assertFalse(r.still)
        r.run(6f) { step(it) }; assertTrue(r.still)
    }
}

class AliveTest {
    private val at = Pose(cx = 1f, shadow = 0.2f)

    @Test fun `inside an interface it is there from the first frame, and never moves from its place`() {
        val r = Rig(at, open = true); r.aim(at)
        repeat(600) { r.step(1 / 60f, alive = 1f); assertFalse(r.moved); assertEquals(0f, r.black, 0f); assertEquals(1f, r.reveal, 0f) }
    }

    @Test fun `it breathes softly and does not repeat itself`() {
        val r = Rig(at, open = true); r.aim(at)
        val light = FloatArray(60 * 120) { r.step(1 / 60f, alive = 1f); r.breath }
        assertTrue(light.min() > 0.88f && light.max() < 1.12f && light.max() - light.min() > 0.06f)
        for (i in 1 until light.size) assertTrue(kotlin.math.abs(light[i] - light[i - 1]) < 0.002f)
        // no period between 2 and 60 seconds brings the same light back
        for (p in 120..3600 step 30) assertTrue("period $p", (0 until light.size - p step 20).maxOf { kotlin.math.abs(light[it] - light[it + p]) } > 0.012f)
    }

    @Test fun `without asking for it, nothing changes for the launcher`() {
        val r = Rig(); r.run { repeat(300) { step(1 / 60f) } }
        assertEquals(1f, r.breath, 0f); assertEquals(1f, r.zoom, 0.0001f)
    }

    @Test fun `low battery stops at the floor that was asked, heat does not`() {
        val g = Governor(Power.SMOOTH)
        g.conditions(0, true, Tier.MEDIUM); assertEquals(Tier.MEDIUM, g.tier)
        g.conditions(2, true, Tier.MEDIUM); assertEquals(Tier.LOW, g.tier)
        g.conditions(3, true, Tier.MEDIUM); assertEquals(Tier.SAVER, g.tier)
        g.conditions(0, true); assertEquals(Tier.SAVER, g.tier)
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
        g.conditions(0, saving = true); assertEquals(Tier.SAVER, g.tier); assertEquals(Brake.BATTERY, g.brake)
        g.conditions(2, saving = false); assertEquals(Tier.LOW, g.tier); assertEquals(Brake.HEAT, g.brake)
        g.conditions(0, saving = false); assertEquals(Tier.HIGH, g.tier); assertEquals(Brake.NONE, g.brake)
    }

    @Test fun `missed frames bring it down, and three falls are enough`() {
        val g = Governor(Power.SMOOTH)
        repeat(12) { g.frame(true) }
        assertEquals(Tier.MEDIUM, g.tier); assertEquals(Brake.SLOW, g.brake)
        repeat(90 * 20) { g.frame(false) }
        assertEquals(Tier.HIGH, g.tier)
        repeat(2) { repeat(12) { g.frame(true) }; repeat(90 * 20) { g.frame(false) } }
        assertTrue(g.tier < Tier.HIGH)
        val stays = g.tier
        repeat(90 * 100) { g.frame(false) }
        assertEquals(stays, g.tier)
    }

    @Test fun `the levels go from less to more`() {
        val t = Tier.entries
        assertTrue(t.zipWithNext().all { (a, b) -> a.scale < b.scale && a.fps <= b.fps && a.steps < b.steps })
    }
}
