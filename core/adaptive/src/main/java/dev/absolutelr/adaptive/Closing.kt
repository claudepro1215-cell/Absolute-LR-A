package dev.absolutelr.adaptive

/** What the person said about an app. */
enum class Rule(val title: String, val about: String) {
    PROTECTED("Protegida", "LR no la cierra ni la restringe, pase lo que pase"),
    NORMAL("Normal", "LR puede proponerla si hace falta lugar"),
    LIMITED("Restringida", "Android no la deja trabajar en segundo plano"),
}

/** What came of closing an app: how many times it was closed, and how many it was back a while later without anybody opening it. */
data class Return(val closed: Int = 0, val back: Int = 0) {
    /** Closing it is pushing against the tide: it starts again, and starting costs more than waiting. */
    val stubborn: Boolean get() = back >= 2 && back * 2 >= closed
}

/** Why an app is left alone, in the order in which it is asked. */
enum class Spare(val title: String) {
    VITAL("Es parte del teléfono"), PROTECTED("La protegiste"), BUSY("Está haciendo algo"), RECENT("La usaste hace poco"), SMALL("Casi no ocupa"), STUBBORN("Vuelve sola: cerrarla no sirve"),
}

class Choice(val app: AppLoad, val spare: Spare?)

/**
 * Which of the apps that wait could be closed if room were needed. Closing is the last thing: Android already does it by itself, in the same order, when it
 * has to. That is why this is short: only what is big, is doing nothing, was not used for hours, nobody protected, and does not come back by itself.
 */
object Closing {
    const val SMALL_KB = 60_000L
    const val HOURS = 2f

    /** [used]: hours since the person last had it in front, or null if it is not known. */
    fun choose(apps: List<AppLoad>, vital: (String) -> Boolean, rule: (String) -> Rule, used: (String) -> Float?, returns: (String) -> Return): List<Choice> = apps.map { a ->
        Choice(a, when {
            vital(a.pkg) || a.weight == Weight.CORE || a.weight == Weight.HOME -> Spare.VITAL
            rule(a.pkg) == Rule.PROTECTED -> Spare.PROTECTED
            !a.idle -> Spare.BUSY
            a.weight == Weight.RECENT || (used(a.pkg) ?: Float.MAX_VALUE) < HOURS -> Spare.RECENT
            a.own < SMALL_KB -> Spare.SMALL
            returns(a.pkg).stubborn -> Spare.STUBBORN
            else -> null
        })
    }
}
