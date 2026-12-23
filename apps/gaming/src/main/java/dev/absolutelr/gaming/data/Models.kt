package dev.absolutelr.gaming.data

import dev.absolutelr.gaming.ai.AiSettings
import dev.absolutelr.gaming.ai.Autonomy
import dev.absolutelr.gaming.hole.HoleQuality

enum class HudItem(val label: String, val short: String, val needsLink: Boolean) {
    FPS("FPS", "FPS", true),
    LOW("1 % más lento", "1 %", true),
    GRAPH("Gráfica de cuadros", "", true),
    CPU("Uso de CPU", "CPU", true),
    GPU("Uso de GPU", "GPU", true),
    TEMP("Temperatura", "TEMP", false),
    BATTERY("Batería", "BAT", false),
    POWER("Consumo", "W", false),
    RAM("RAM usada", "RAM", false),
    HZ("Frecuencia de pantalla", "HZ", false),
    TIME("Tiempo de sesión", "", false),
    CLOCK("Hora", "", false),
    ENGINE("Ajuste de LR AI", "AI", false),
}

enum class HudLayout(val label: String) { ROW("Línea"), COLUMN("Columna") }

data class HudConfig(
    val enabled: Boolean = true,
    val items: List<HudItem> = listOf(HudItem.FPS, HudItem.GPU, HudItem.TEMP, HudItem.BATTERY),
    val layout: HudLayout = HudLayout.ROW,
    val scale: Float = 1f,
    val opacity: Float = 0.75f,
    /** Centre of the HUD, as a fraction of the screen. */ val x: Float = 0.5f, val y: Float = 0.03f,
    /** Touches go through to the game. Android then allows 80 % of opacity at most. */ val through: Boolean = true,
    val contrast: Boolean = false,
) {
    /** Android blocks the touches that go through a window that hides more than 80 % of what is behind. */
    val effectiveOpacity: Float get() = if (through) minOf(opacity, 0.8f) else opacity
}

enum class Side(val label: String) { LEFT("Izquierda"), RIGHT("Derecha") }

data class Settings(
    val hole: HoleQuality = HoleQuality.AUTO,
    val reducedMotion: Boolean = false,
    val handle: Boolean = true,
    val handleSide: Side = Side.LEFT,
    val handleY: Float = 0.3f,
    /** Minutes outside the game before the session ends by itself. */ val autoEnd: Int = 3,
    /** Reminder every so many minutes. 0 = none. */ val timer: Int = 0,
    val edges: Boolean = false,
    val recordHeight: Int = 1080,
    val recordFps: Int = 60,
    val recordAudio: Boolean = true,
    val hud: HudConfig = HudConfig(),
    val ai: AiSettings = AiSettings(),
)

/** What is remembered about each game. */
data class GameConfig(
    val pkg: String,
    val profile: String? = null,
    /** Added by hand, though Android does not list it as a game. */ val added: Boolean = false,
    val hidden: Boolean = false,
    /** null = the general setting. */ val hud: Boolean? = null,
    val edges: Boolean? = null,
    val timer: Int? = null,
    /** Whether LR AI may act in this game; null = as in the rest. */ val ai: Autonomy? = null,
)
