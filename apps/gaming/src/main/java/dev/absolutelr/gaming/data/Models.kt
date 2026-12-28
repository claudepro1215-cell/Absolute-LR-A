package dev.absolutelr.gaming.data

import dev.absolutelr.gaming.ai.AiSettings
import dev.absolutelr.gaming.ai.Autonomy
import dev.absolutelr.gaming.auto.Command
import dev.absolutelr.gaming.hole.HoleQuality
import dev.absolutelr.gaming.profile.Tweaks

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
    MODE("Modo", "", false),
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

enum class Reach(val label: String) { GAME("Al jugar"), ALWAYS("Siempre") }

/** Intense colours. [level]: 10–100. [simple]: HyperOS's own «Saturado» instead of the sliders. */
data class VividConfig(val on: Boolean = false, val level: Int = 45, val reach: Reach = Reach.GAME, val simple: Boolean = false) { companion object { const val LEAST = 10; const val MOST = 100 } }

data class Settings(
    val command: Command = Command.AUTO,
    /** The mode of the games that have none of their own, when the person decides everything. */ val general: String = "balanced",
    /** Notices by itself when a game opens, and starts its session. */ val detect: Boolean = false,
    val vivid: VividConfig = VividConfig(),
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
    /** What this game has of its own, over its mode. */ val tweaks: Tweaks = Tweaks(),
    /** Apps that are left alone only while this game runs, besides the ones of Memory Exceptions. */ val keep: Set<String> = emptySet(),
    /** false = it does not start its session by itself. */ val detect: Boolean = true,
    /** Android was asked to translate all of its code beforehand. */ val prepared: Boolean = false,
)
