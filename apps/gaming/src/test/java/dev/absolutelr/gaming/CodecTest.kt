package dev.absolutelr.gaming

import dev.absolutelr.gaming.data.*
import dev.absolutelr.gaming.hole.HoleQuality
import dev.absolutelr.gaming.profile.*
import org.junit.Assert.*
import org.junit.Test

class CodecTest {
    @Test fun settingsSurviveTheTrip() {
        val s = Settings(hole = HoleQuality.LOW, handleSide = Side.RIGHT, timer = 45, recordHeight = 720, hud = HudConfig(items = listOf(HudItem.GRAPH, HudItem.FPS), scale = 1.3f, through = false, opacity = 0.95f))
        assertEquals(s, Codec.settings(Codec.write(s)))
    }

    @Test fun damagedTextGivesDefaults() {
        assertEquals(Settings(), Codec.settings("{not json"))
        assertEquals(Settings(), Codec.settings(null))
        assertTrue(Codec.profiles("[{}, 3, null]").isEmpty())
        assertTrue(Codec.games("nope").isEmpty())
    }

    @Test fun ownProfilesAndGames() {
        val p = Profile("a1", "Torneo", "", cap = 90, scale = 0.9f, brightness = 80, sustained = true)
        assertEquals(listOf(p), Codec.profiles(Codec.writeProfiles(Profile.DEFAULTS + p)))
        val g = mapOf("com.x" to GameConfig("com.x", "a1", added = true, hud = false), "com.y" to GameConfig("com.y"))
        assertEquals(g, Codec.games(Codec.writeGames(g)))
    }

    @Test fun touchesThroughTheHudRespectAndroidsLimit() {
        assertEquals(0.8f, HudConfig(opacity = 1f, through = true).effectiveOpacity, 0f)
        assertEquals(1f, HudConfig(opacity = 1f, through = false).effectiveOpacity, 0f)
    }
}
