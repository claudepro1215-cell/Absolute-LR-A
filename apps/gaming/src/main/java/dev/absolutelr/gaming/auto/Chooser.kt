package dev.absolutelr.gaming.auto

import dev.absolutelr.gaming.ai.GameMemory
import dev.absolutelr.gaming.data.Reach
import dev.absolutelr.gaming.data.VividConfig
import dev.absolutelr.gaming.perf.Limit
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Tweaks

/** Who decides. */
enum class Command(val title: String, /** where there is little room */ val brief: String, val about: String) {
    AUTO("LR maneja todo", "Decide LR", "Elige el modo de cada juego con lo que aprendió de él, lo ajusta mientras jugás y deshace lo que no sirve. Lo que vos fijes en un juego se respeta."),
    MANUAL("Manejo todo yo", "Decido yo", "Nada se elige solo. Cada juego usa exactamente lo que le pongas, y LR AI como mucho sugiere."),
}

/** The mode that LR chose for a game, and why. */
data class Pick(val profile: Profile, val why: String)

/** How the phone is before starting. NaN or null = not known. */
data class Ground(val level: Int? = null, val charging: Boolean = false, val temp: Float = Float.NaN, val hz: Int = 120)

/**
 * Picks the mode of a game when the person leaves it to LR. Rules that can be read, in order; each one says its reason. Extreme is never chosen here: it is
 * experimental, and that takes a yes from the person.
 */
object Chooser {
    fun pick(m: GameMemory?, g: Ground): Pick {
        val seen = m?.visits.orEmpty().filter { it.seconds >= GameMemory.LESSON && it.stable.isFinite() }.takeLast(3)
        val last = seen.lastOrNull()
        val top = g.hz.toFloat()
        return when {
            g.level != null && g.level <= 15 && !g.charging -> Pick(Profile.SAVING, "Queda ${g.level} % de batería")
            g.temp.isFinite() && g.temp >= 41f -> Pick(Profile.STEADY, "El teléfono ya está caliente: conviene un ritmo que pueda sostener")
            last == null -> Pick(Profile.BALANCED, "Todavía no conoce este juego: la primera sesión sirve para medirlo")
            seen.count { it.fadeHeat } * 2 >= seen.size && seen.any { it.fadeHeat } -> Pick(Profile.STEADY, "Con el calor pierde cuadros: mejor un ritmo parejo desde el principio")
            last.avg > 0 && last.stable < last.avg * 0.80f -> Pick(Profile.STEADY, "Promedia ${last.avg.toInt()} FPS pero sostiene ${last.stable.toInt()}: conviene emparejarlo")
            last.stable < top * 0.88f && last.cap == 0 && (last.limit == Limit.GPU || last.limit == Limit.CPU) -> Pick(Profile.MAX, "Sostiene ${last.stable.toInt()} de ${g.hz} FPS y no se calienta de más: hay lugar para pedirle más")
            last.stable < top * 0.88f && last.cap == 0 -> Pick(Profile.MAX, "Sostiene ${last.stable.toInt()} de ${g.hz} FPS: vale la pena probar con todo")
            else -> Pick(Profile.BALANCED, "Ya sostiene ${last.stable.toInt()} FPS: no hace falta gastar más")
        }
    }
}

/** From what the person asked for, to what a session is going to do. */
object Deciding {
    /** [fixed]: the one that the person gave to this game, which wins over everything. The reason only comes when LR chose. */
    fun mode(command: Command, fixed: String?, general: String, all: List<Profile>, pick: () -> Pick): Pair<Profile, String?> {
        fixed?.let { id -> all.firstOrNull { it.id == id }?.let { return it to null } }
        if (command == Command.AUTO) return pick().let { it.profile to it.why }
        return (all.firstOrNull { it.id == general } ?: Profile.BALANCED) to null
    }

    /** What the game has of its own goes over the mode. The colours of Display are for the games that say nothing about them. */
    fun full(mode: Profile, own: Tweaks, vivid: VividConfig): Profile = own.over(mode).let { if (it.vivid == null && vivid.on && vivid.reach == Reach.GAME && mode.id != Profile.NONE.id) it.copy(vivid = vivid.level) else it }
}
