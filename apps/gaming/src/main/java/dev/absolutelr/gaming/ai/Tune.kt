package dev.absolutelr.gaming.ai

import dev.absolutelr.gaming.profile.Stance

/** What the engine may touch. Each one is a real switch of Android, and the person decides which ones are allowed. */
enum class Lever(val title: String, val about: String) {
    LIMIT("Límite de FPS", "Android frena al juego en un ritmo parejo. Se cambia con el juego abierto. Necesita Shizuku."),
    SCREEN("Frecuencia de pantalla", "Pide 60, 90 o 120 Hz según el ritmo elegido. Se cambia con el juego abierto."),
    LIGHT("Brillo", "La pantalla también calienta. Lo baja un cuarto si el calor no afloja con lo demás. Solo con un brillo fijo en el perfil o en el panel."),
    SCALE("Resolución interna", "Menos píxeles para la GPU. Se ve más blando y solo cambia al volver a abrir el juego. Necesita Shizuku."),
}

enum class Autonomy(val title: String) { OFF("Apagado"), ADVISE("Solo sugiere"), AUTO("Automático") }

data class AiSettings(
    val autonomy: Autonomy = Autonomy.AUTO,
    /** °C that the person does not want to pass. A wish, not a safety limit: those are Android's, and they are not touched. */ val target: Float = 43f,
    /** null = the best one that this phone has. */ val source: Source? = null,
    /** The engine never asks for less than this, except in an emergency. */ val floor: Int = 40,
    val levers: Set<Lever> = setOf(Lever.LIMIT, Lever.SCREEN),
    /** What the mode of the session puts first. It is not a setting: each session brings its own. */ val stance: Stance = Stance.CARE,
)

/** The adjustments that are on. 0 = left alone. */
data class Tune(val cap: Int = 0, val hz: Int = 0, val light: Int = 0, /** % of the game's own; it only changes when the game starts */ val scale: Int = 100) {
    val words: String get() = listOfNotNull(if (cap > 0) "$cap FPS" else null, if (hz > 0 && hz != cap) "pantalla a $hz Hz" else null, if (light > 0) "brillo al $light % del tuyo" else null, if (scale < 100) "resolución al $scale %" else null).joinToString(", ").ifEmpty { "sin límite" }
}

object Ladder {
    /** What `cmd game` takes. */ private val KNOWN = listOf(120, 90, 60, 45, 40, 30)

    /**
     * Limits that Android can really keep on this screen. It slows a game down by letting it draw on one of every two, three or
     * four refreshes, so a limit that does not divide the refresh rate exactly would not be even.
     */
    fun of(rates: List<Int>): List<Int> = KNOWN.filter { c -> rates.any { it % c == 0 } }

    /** Refresh rate for a limit: the lowest one spends less; the highest one makes a late frame less noticeable. */
    fun screen(cap: Int, rates: List<Int>, cool: Boolean): Int = rates.filter { it % cap == 0 }.let { (if (cool) it.minOrNull() else it.maxOrNull()) ?: 0 }
}
