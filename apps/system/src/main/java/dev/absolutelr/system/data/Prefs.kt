package dev.absolutelr.system.data

import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Where the finger has to start. The rest of the bar keeps opening what HyperOS has there. */
enum class Zone(val title: String) { OFF("Ninguna"), RIGHT("Derecha"), FULL("Toda") }

enum class Accent(val title: String, val argb: Long) {
    ULTRAMARINE("Ultramarino", 0xFF2A35FF), MARINE("Marino", 0xFF1B3FA8), ICE("Hielo", 0xFF2F7FE0), VIOLET("Violeta", 0xFF5A35FF)
}

@Immutable
data class Look(
    val zone: Zone = Zone.RIGHT,
    val accent: Accent = Accent.ULTRAMARINE,
    /** Light of the black hole behind the controls; 0 = none. */
    val hole: Float = 0.55f,
    /** How solid the cards are. */
    val solid: Float = 0.62f,
    /** How much of what is behind is let through. */
    val veil: Float = 0.80f,
    val speed: Float = 1f,
    val haptics: Boolean = true,
    val labels: Boolean = true,
    val tiles: List<Tile> = Tile.DEFAULT,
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
            tiles = Tile.read(p.getString("tiles", null)),
        )
    }

    fun change(f: (Look) -> Look) {
        val n = f(_look.value)
        if (n == _look.value) return
        _look.value = n
        p.edit().putString("zone", n.zone.name).putString("accent", n.accent.name).putFloat("hole", n.hole).putFloat("solid", n.solid).putFloat("veil", n.veil)
            .putFloat("speed", n.speed).putBoolean("haptics", n.haptics).putBoolean("labels", n.labels).putString("tiles", Tile.write(n.tiles)).apply()
    }
}
