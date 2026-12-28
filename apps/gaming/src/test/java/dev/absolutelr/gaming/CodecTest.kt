package dev.absolutelr.gaming

import dev.absolutelr.gaming.auto.Command
import dev.absolutelr.gaming.profile.Quiet
import dev.absolutelr.gaming.profile.Refresh
import dev.absolutelr.gaming.profile.Stance
import dev.absolutelr.gaming.profile.Sweep
import dev.absolutelr.gaming.profile.Tweaks
import dev.absolutelr.gaming.data.*
import dev.absolutelr.gaming.hole.HoleQuality
import dev.absolutelr.gaming.profile.*
import org.junit.Assert.*
import org.junit.Test

class CodecTest {
    @Test fun settingsSurviveTheTrip() {
        val s = Settings(hole = HoleQuality.LOW, handleSide = Side.RIGHT, timer = 45, recordHeight = 720, hud = HudConfig(items = listOf(HudItem.GRAPH, HudItem.FPS), scale = 1.3f, through = false, opacity = 0.95f))
        assertEquals(s, Codec.settings(Codec.write(s)))
        val all = Settings(command = Command.MANUAL, general = "max", detect = true, vivid = VividConfig(true, 80, Reach.ALWAYS, true))
        assertEquals(all, Codec.settings(Codec.write(all)))
    }

    @Test fun whatVersionTwoWroteIsStillUnderstood() {
        assertEquals("max", Codec.games("""[{"pkg":"com.x","profile":"performance","added":true}]""").getValue("com.x").profile)
        val old = Codec.profiles("""[{"id":"a","name":"Mío","cap":60,"cached":true}]""").single()
        assertEquals(Sweep.ALL, old.sweep); assertFalse(old.hold)
    }

    @Test fun damagedTextGivesDefaults() {
        assertEquals(Settings(), Codec.settings("{not json"))
        assertEquals(Settings(), Codec.settings(null))
        assertTrue(Codec.profiles("[{}, 3, null]").isEmpty())
        assertTrue(Codec.games("nope").isEmpty())
    }

    @Test fun ownProfilesAndGames() {
        val p = Profile("a1", "Torneo", "", cap = 90, scale = 0.9f, brightness = 80, sustained = true, sweep = Sweep.HEAVY, hold = true, fast = true, wifi = true, scans = true, gestures = true, vivid = 60, angle = true, stance = Stance.LATE)
        assertEquals(listOf(p), Codec.profiles(Codec.writeProfiles(Profile.DEFAULTS + p)))
        val g = mapOf("com.x" to GameConfig("com.x", "a1", added = true, hud = false, tweaks = Tweaks(cap = 90, scale = 0.8f, refresh = Refresh.MAX, sweep = Sweep.NONE, hold = false, vivid = 0, angle = true, quiet = Quiet.TOTAL), keep = setOf("com.discord"), detect = false, prepared = true), "com.y" to GameConfig("com.y"))
        assertEquals(g, Codec.games(Codec.writeGames(g)))
    }

    @Test fun touchesThroughTheHudRespectAndroidsLimit() {
        assertEquals(0.8f, HudConfig(opacity = 1f, through = true).effectiveOpacity, 0f)
        assertEquals(1f, HudConfig(opacity = 1f, through = false).effectiveOpacity, 0f)
    }
}
