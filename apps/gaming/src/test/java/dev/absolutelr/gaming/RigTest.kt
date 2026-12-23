package dev.absolutelr.gaming

import dev.absolutelr.gaming.hole.*
import org.junit.Assert.*
import org.junit.Test

class RigTest {
    private fun Rig.run(seconds: Float, fps: Int = 60) = repeat((seconds * fps).toInt()) { step(1f / fps) }

    @Test fun travelsAndComesToRest() {
        val r = Rig(); r.run(3f)
        r.aim(Pose(cx = 0.8f, shadow = 0.3f)); r.step(1 / 60f)
        assertTrue(r.moved)
        r.run(4f)
        assertEquals(0.8f, r.pose.cx, 0f); assertEquals(0.3f, r.pose.shadow, 0f)
        assertFalse("still again: the light paths are not recomputed", r.moved)
    }

    @Test fun samePathAtAnyFrameRate() {
        val a = Rig(); val b = Rig()
        a.aim(Pose(cx = 0.9f)); b.aim(Pose(cx = 0.9f))
        a.run(0.3f, 120); b.run(0.3f, 30)
        assertEquals(a.pose.cx, b.pose.cx, 0.002f)
    }

    @Test fun divingEndsInBlackAndComesBack() {
        val r = Rig(); r.run(2f); r.dive(); r.run(0.9f)
        assertTrue(r.diveDone); assertTrue(r.pose.shadow > 1f)
        r.surface(); r.step(0.016f)
        assertEquals(0f, r.black, 0f); assertEquals(Pose().shadow, r.pose.shadow, 0.001f)
    }

    @Test fun theAlertIsBrief() {
        val r = Rig(); r.run(2f); r.redshift(); r.run(0.5f)
        assertTrue(r.shift > 0.2f); r.run(2f); assertEquals(0f, r.shift, 0f)
    }

    @Test fun sessionTurnsFasterThanRest() {
        val a = Rig(); val b = Rig(); b.feel(Mood.SESSION); a.run(10f); b.run(10f)
        assertTrue(b.spin - 60 > (a.spin - 60) * 1.5f)
    }

    /** 90 frames with [late] of them out of time, never many together. */
    private fun Governor.window(late: Int) = (0 until 90).map { frame(it % (90 / maxOf(late, 1)) == 0 && late > 0) }.any { it }

    @Test fun reactsAtOnceWhenItIsFarTooMuch() {
        val g = Governor(HoleQuality.AUTO)
        repeat(12) { g.frame(true) }; assertEquals(Tier.LOW, g.tier)
        repeat(12) { g.frame(true) }; assertEquals(Tier.SAVER, g.tier)
        assertFalse(g.exhausted)
        repeat(12) { g.frame(true) }; assertTrue(g.exhausted)
        repeat(40) { g.window(0) }; assertEquals("does not go back to what was impossible", Tier.SAVER, g.tier)
    }

    @Test fun degradesWhenFramesAreMissed() {
        val g = Governor(HoleQuality.AUTO)
        assertEquals(Tier.MEDIUM, g.tier)
        assertTrue(g.window(30)); assertEquals(Tier.LOW, g.tier)
        assertTrue(g.window(30)); assertEquals(Tier.SAVER, g.tier)
        assertFalse(g.window(30)); assertEquals(Tier.SAVER, g.tier)
    }

    @Test fun doesNotKeepTryingALevelThatFails() {
        val g = Governor(HoleQuality.AUTO)
        repeat(2) { repeat(6) { g.window(0) }; assertEquals(Tier.HIGH, g.tier); g.window(40); assertEquals(Tier.MEDIUM, g.tier) }
        repeat(30) { g.window(0) }
        assertEquals(Tier.MEDIUM, g.tier)
    }

    @Test fun heatAndSaverPutACeiling() {
        val g = Governor(HoleQuality.AUTO); repeat(6) { g.window(0) }
        g.conditions(2, false); assertEquals(Tier.LOW, g.tier)
        repeat(20) { g.window(0) }; assertEquals(Tier.LOW, g.tier)
        g.conditions(0, true); assertEquals(Tier.SAVER, g.tier)
    }
}
