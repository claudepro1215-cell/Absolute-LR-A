package dev.absolutelr.system.phone

/** What is looked at in a notice to know if it is for the person or only the trace of something that works behind. */
data class Traits(
    val packageName: String, val channel: String, val category: String?,
    /** It cannot be dismissed. */ val fixed: Boolean,
    /** Android made the app show it, to be able to work behind. */ val service: Boolean,
    /** The app came with the phone. */ val system: Boolean,
    /** It arrives without a sound. */ val silent: Boolean,
    /** It has buttons. */ val acts: Boolean,
    /** Something is happening in it right now: a progress, a clock, a call, something for the island. */ val live: Boolean,
    val words: String = "",
)

private val ALIVE = setOf("call", "alarm", "navigation", "stopwatch", "progress", "transport", "location_sharing", "missed_call", "msg", "email", "event", "reminder", "workout")
private val RUNS = Regex("se está ejecutando|en ejecución|en segundo plano|is running|running in (the )?background", RegexOption.IGNORE_CASE)
/** With this one Android says that an app draws over the others. LR System itself causes one. */
private const val OVER = "com.android.server.wm.AlertWindowNotification"

/**
 * Whether a notice only says that something works behind («… se está ejecutando»). HyperOS keeps most of them out of its own panel, but it
 * hands them all over to whoever reads the notifications. They are never lost: they stay together at the end of the page, folded.
 *
 * What can be dismissed, moves or has a button stays in sight: there is something to do with it.
 */
fun backstage(t: Traits): Boolean = when {
    t.packageName == "android" && t.channel.startsWith(OVER) -> true
    !t.fixed || t.live || t.acts || t.category in ALIVE -> false
    // how the cable is used is chosen in its notice
    t.channel.contains("usb", ignoreCase = true) -> false
    t.system -> true
    else -> t.service && (t.silent || RUNS.containsMatchIn(t.words))
}
