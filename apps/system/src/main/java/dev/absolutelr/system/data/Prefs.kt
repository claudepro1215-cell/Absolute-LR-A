package dev.absolutelr.system.data

import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import dev.absolutelr.system.panel.IslandRoom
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
    /** When the place of the island of HyperOS is left to it, and how much of the width that is. */
    val room: IslandRoom = IslandRoom.AUTO,
    val island: Float = 0.34f,
    /** The panel also answers with the phone locked. */
    val lock: Boolean = true,
)

class Prefs(private val p: SharedPreferences) {
    private fun hushed() = p.getStringSet("hush", null).orEmpty().associateWith { true } + p.getStringSet("loud", null).orEmpty().associateWith { false }
    private val _hush = MutableStateFlow(hushed())
    /** The kinds of notice that the person moved by hand: true, to the ones of the system; false, out of there. */
    val hush: StateFlow<Map<String, Boolean>> = _hush
    fun hush(kind: String, away: Boolean) {
        _hush.value += kind to away
        p.edit().putStringSet("hush", _hush.value.filterValues { it }.keys).putStringSet("loud", _hush.value.filterValues { !it }.keys).apply()
    }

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
            tiles = Tile.read(p.getString("tiles", null)).let { t -> if (p.getInt("version", 1) < 2) Tile.upgrade(t) else t }.let { t -> if (p.getInt("version", 1) < 3) Tile.record(t) else t }.let { t -> if (p.getInt("version", 1) < 4) Tile.optimizer(t) else t },
            life = pick("life", d.life), tilt = p.getBoolean("tilt", d.tilt), smooth = p.getBoolean("smooth", d.smooth), notices = p.getBoolean("notices", d.notices),
            room = pick("room", d.room), // 40 % was the first guess, and it took more of the bar than any island: whoever did not touch it gets the new one
            island = p.getFloat("island", d.island).let { if (p.getInt("version", 1) < 5 && it == 0.40f) d.island else it }.coerceIn(0.28f, 0.60f),
            lock = p.getBoolean("lock", d.lock),
        )
    }

    fun change(f: (Look) -> Look) {
        val n = f(_look.value)
        if (n == _look.value) return
        _look.value = n
        p.edit().putString("zone", n.zone.name).putString("accent", n.accent.name).putFloat("hole", n.hole).putFloat("solid", n.solid).putFloat("veil", n.veil)
            .putFloat("speed", n.speed).putBoolean("haptics", n.haptics).putBoolean("labels", n.labels).putString("tiles", Tile.write(n.tiles))
            .putString("life", n.life.name).putBoolean("tilt", n.tilt).putBoolean("smooth", n.smooth).putBoolean("notices", n.notices).putString("room", n.room.name).putFloat("island", n.island).putBoolean("lock", n.lock).putInt("version", 5).apply()
    }
}
