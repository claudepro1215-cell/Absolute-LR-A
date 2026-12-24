package dev.absolutelr.system.data

import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Where the finger has to start. The rest of the bar keeps opening what HyperOS has there. */
enum class Zone(val title: String) { OFF("Ninguna"), RIGHT("Derecha"), FULL("Toda") }

/** How much life the hole has while the panel is open. Closed, it never spends anything. */
enum class Life(val title: String) { ALIVE("Vivo"), SOFT("Suave"), STILL("Quieto") }

enum class Accent(val title: String, val argb: Long) {
    ULTRAMARINE("Ultramarino", 0xFF2A35FF), MARINE("Marino", 0xFF1B3FA8), ICE("Hielo", 0xFF2F7FE0), VIOLET("Violeta", 0xFF5A35FF)
}

@Immutable
data class Look(
    val zone: Zone = Zone.RIGHT,
    val accent: Accent = Accent.ULTRAMARINE,
    /** Light of the black hole behind the controls; 0 = none. */
    val hole: Float = 0.72f,
    /** How solid the cards are. */
    val solid: Float = 0.62f,
    /** How much of what is behind is let through. */
    val veil: Float = 0.80f,
    val speed: Float = 1f,
    val haptics: Boolean = true,
    val labels: Boolean = true,
    val tiles: List<Tile> = Tile.DEFAULT,
    val life: Life = Life.ALIVE,
    /** The hole moves a little with the phone, as something that is behind. */
    val tilt: Boolean = true,
    /** The blur behind grows with each frame. Off: in steps, as 0.1 did it. */
    val smooth: Boolean = true,
    /** The left half of the bar opens the notifications of LR, if the person gave access to them. */
    val notices: Boolean = true,
)

class Prefs(private val p: SharedPreferences) {
    private val _look = MutableStateFlow(read())
    val look: StateFlow<Look> = _look

    private inline fun <reified T : Enum<T>> pick(key: String, default: T): T = p.getString(key, null)?.let { n -> enumValues<T>().firstOrNull { it.name == n } } ?: default

    private fun read(): Look {
        val d = Look()
        return Look(
            zone = pick("zone", d.zone), accent = pick("accent", d.accent),
            hole = p.getFloat("hole", d.hole).coerceIn(0f, 1f), solid = p.getFloat("solid", d.solid).coerceIn(0.2f, 1f),
            veil = p.getFloat("veil", d.veil).coerceIn(0.4f, 1f), speed = p.getFloat("speed", d.speed).coerceIn(0.6f, 1.8f),
            haptics = p.getBoolean("haptics", d.haptics), labels = p.getBoolean("labels", d.labels),
            tiles = Tile.read(p.getString("tiles", null)).let { t -> if (p.getInt("version", 1) < 2) Tile.upgrade(t) else t }.let { t -> if (p.getInt("version", 1) < 3) Tile.record(t) else t },
            life = pick("life", d.life), tilt = p.getBoolean("tilt", d.tilt), smooth = p.getBoolean("smooth", d.smooth), notices = p.getBoolean("notices", d.notices),
        )
    }

    fun change(f: (Look) -> Look) {
        val n = f(_look.value)
        if (n == _look.value) return
        _look.value = n
        p.edit().putString("zone", n.zone.name).putString("accent", n.accent.name).putFloat("hole", n.hole).putFloat("solid", n.solid).putFloat("veil", n.veil)
            .putFloat("speed", n.speed).putBoolean("haptics", n.haptics).putBoolean("labels", n.labels).putString("tiles", Tile.write(n.tiles))
            .putString("life", n.life.name).putBoolean("tilt", n.tilt).putBoolean("smooth", n.smooth).putBoolean("notices", n.notices).putInt("version", 3).apply()
    }
}
