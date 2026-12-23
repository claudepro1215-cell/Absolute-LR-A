package dev.absolutelr.gaming

import dev.absolutelr.gaming.profile.*
import org.junit.Assert.*
import org.junit.Test

class ProfileTest {
    @Test fun everyBuiltInProfileChangesSomethingReal() {
        Profile.DEFAULTS.forEach { p -> assertTrue(p.name, Plan.of(p).isNotEmpty()); assertTrue(Plan.of(p).all { it.effect.length > 20 }) }
        assertEquals(4, Profile.DEFAULTS.map { it.id }.toSet().size)
    }

    @Test fun balancedTouchesNothingButInterruptions() = assertEquals(listOf(Change.QUIET), Plan.of(Profile.BALANCED).map { it.change })

    @Test fun oneGameModeAtATime() {
        val both = Profile("x", "x", "", cap = 60, mode = ModeWish.PERFORMANCE)
        assertFalse(Plan.of(both).any { it.change == Change.GAME_MODE })
        assertTrue(Plan.of(both.copy(cap = 0)).any { it.change == Change.GAME_MODE })
    }

    @Test fun onlyTheResolutionNeedsToReopen() = assertEquals(listOf(Change.SCALE), Plan.of(Profile.SAVING).filter { it.reopen }.map { it.change })

    @Test fun saysHowMuchIsPossible() {
        val s = Plan.of(Profile.STEADY)
        assertEquals(0, Plan.ready(s, setOf(Need.NOTHING)))
        assertEquals(s.size, Plan.ready(s, Need.entries.toSet()))
        assertEquals("El juego dibuja 28 % menos de píxeles y Android agranda la imagen. Se ve algo más blanda.", s.first { it.change == Change.SCALE }.effect)
    }
}
