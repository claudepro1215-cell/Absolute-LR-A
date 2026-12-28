package dev.absolutelr.gaming

import dev.absolutelr.gaming.profile.*
import org.junit.Assert.*
import org.junit.Test

class ProfileTest {
    @Test fun everyBuiltInProfileChangesSomethingReal() {
        Profile.DEFAULTS.forEach { p -> assertTrue(p.name, Plan.of(p).isNotEmpty()); assertTrue(Plan.of(p).all { it.effect.length > 20 }) }
        assertEquals(listOf("Balanced", "Stable FPS", "Max FPS", "Extreme"), Profile.MODES.map { it.name })
        assertTrue("sin LR Gaming no se cambia nada", Plan.of(Profile.NONE).isEmpty())
    }

    @Test fun theFourModesAreReallyDifferent() {
        val plans = Profile.MODES.map { p -> Plan.of(p).map { it.title }.toSet() }
        for (i in plans.indices) for (j in 0 until i) assertTrue("$i y $j", (plans[i] - plans[j]).isNotEmpty() && (plans[i] + plans[j] - (plans[i] intersect plans[j])).size >= 3)
        assertEquals(listOf(Sweep.SHORT, Sweep.HEAVY, Sweep.ALL, Sweep.RELENTLESS), Profile.MODES.map { it.sweep })
        assertEquals(listOf(Stance.CARE, Stance.CARE, Stance.LATE, Stance.LAST), Profile.MODES.map { it.stance })
        assertEquals("solo Extreme se avisa como experimental", listOf(Profile.EXTREME), Profile.MODES.filter { it.experimental })
        assertTrue("Stable pone un ritmo", Profile.STEADY.cap > 0); assertEquals("Max no tiene tope", 0, Profile.MAX.cap); assertEquals(0, Profile.EXTREME.cap)
    }

    @Test fun nothingAboutProtectionsOrClocks() {
        val words = Profile.DEFAULTS.flatMap { p -> Plan.of(p).map { (it.title + it.effect).lowercase() } }
        assertFalse(words.any { w -> listOf("overclock", "voltaje", "gobernador", "desactiva la protección").any { it in w } })
    }

    @Test fun oneGameModeAtATime() {
        val both = Profile("x", "x", "", cap = 60, mode = ModeWish.PERFORMANCE)
        assertFalse(Plan.of(both).any { it.change == Change.GAME_MODE })
        assertTrue(Plan.of(both.copy(cap = 0)).any { it.change == Change.GAME_MODE })
    }

    @Test fun onlyWhatDrawsNeedsToReopen() = assertEquals(setOf(Change.SCALE, Change.ANGLE), Plan.of(Profile.EXTREME.copy(angle = true)).filter { it.reopen }.map { it.change }.toSet())

    @Test fun androidsLimitOnlyMattersAboveIt() {
        assertTrue(Plan.of(Profile.MAX).any { it.change == Change.FREE }); assertFalse(Plan.of(Profile.STEADY).any { it.change == Change.FREE })
        assertTrue(Plan.of(Profile.STEADY.copy(cap = 90)).any { it.change == Change.FREE })
    }

    @Test fun whatTheGameHasOfItsOwnWins() {
        val t = Tweaks(cap = 90, sweep = Sweep.NONE, vivid = 0, gestures = false)
        val p = t.over(Profile.STEADY)
        assertEquals(90, p.cap); assertEquals(Sweep.NONE, p.sweep); assertFalse(p.gestures); assertTrue("lo demás queda como en el modo", p.hold && p.sustained)
        assertEquals(4, t.count); assertEquals(Profile.MAX, Tweaks().over(Profile.MAX))
        assertFalse("intensidad 0 es apagado", Plan.of(p).any { it.change == Change.VIVID })
    }

    /** What is about to be closed must already be held back, or it comes back while the game loads. */
    @Test fun holdsBeforeClosing() { for (p in Profile.MODES.filter { it.hold }) Plan.of(p).map { it.change }.let { assertTrue(p.id, it.indexOf(Change.HOLD) in 0 until it.indexOf(Change.SWEEP)) } }

    @Test fun nothingToDoIsNotActive() { val s = Plan.of(Profile.MAX).first(); assertTrue(Outcome(s, Result.DONE, "").active); for (r in Result.entries - Result.DONE) assertFalse(r.name, Outcome(s, r, "").active) }

    @Test fun saysHowMuchIsPossible() {
        val s = Plan.of(Profile.STEADY)
        assertEquals("sin permisos, solo el Wi-Fi", listOf(Change.WIFI), s.filter { it.need == Need.NOTHING }.map { it.change })
        assertEquals(s.size, Plan.ready(s, Need.entries.toSet()))
        assertEquals("El juego dibuja 19 % menos de píxeles y Android agranda la imagen. Se ve algo más blanda.", s.first { it.change == Change.SCALE }.effect)
    }
}
