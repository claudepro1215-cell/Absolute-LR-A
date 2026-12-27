package dev.absolutelr.adaptive

/**
 * The memory of the phone in kB, from /proc/meminfo, which any app may read. [free], [recoverable], [apps] and [system] add up to [total].
 *
 * Memory full of [recoverable] copies is how a phone works well: they are handed over at once when somebody needs the place. That is why nothing here
 * takes "more free" for "better".
 */
class MemoryMap(private val kb: Map<String, Long>) {
    private fun of(k: String) = kb[k] ?: 0L
    val known: Boolean get() = total > 0
    val total: Long = of("MemTotal")
    val free: Long = of("MemFree")
    /** What can be handed over without closing anything. */
    val available: Long = kb["MemAvailable"] ?: (free + of("Cached") + of("SReclaimable") - of("Shmem")).coerceAtLeast(free)
    /** Copies of files, kept just in case. */
    val recoverable: Long = (available - free).coerceAtLeast(0)
    /** What apps and services wrote. It cannot be thrown away: it is packed into the zram, or it goes when they close. */
    val apps: Long = of("AnonPages") + of("Shmem")
    /** The core of the system, the graphics, and what nobody declares. */
    val system: Long = (total - free - recoverable - apps).coerceAtLeast(0)
    /** All the copies of files, also the ones in use right now. */
    val cache: Long = (of("Cached") + of("Buffers") + of("SReclaimable") - of("Shmem")).coerceAtLeast(0)
    val swapTotal: Long = of("SwapTotal")
    val swapUsed: Long = (of("SwapTotal") - of("SwapFree")).coerceAtLeast(0)

    companion object {
        fun parse(text: String?): MemoryMap = MemoryMap(text.orEmpty().lineSequence().mapNotNull { l ->
            val cut = l.indexOf(':')
            if (cut <= 0) null else l.substring(cut + 1).trim().substringBefore(' ').toLongOrNull()?.let { l.substring(0, cut).trim() to it }
        }.toMap())
    }
}

/** How much room is left for the next app. */
enum class Room(val title: String) { WIDE("Holgada"), NORMAL("Normal"), TIGHT("Justa"), LOW("Baja") }

/** [threshold]: from where this phone starts closing what works behind, as Android itself says. All in the same unit. */
fun room(available: Long, total: Long, threshold: Long, low: Boolean): Room {
    if (total <= 0) return Room.NORMAL
    val share = available.toDouble() / total
    return when {
        low || available < threshold * 5 / 4 -> Room.LOW
        share < 0.14 || available < threshold * 2 -> Room.TIGHT
        share < 0.28 -> Room.NORMAL
        else -> Room.WIDE
    }
}

/** Two readings of /proc/vmstat, which only ADB may read: what tells whether the phone is going round in circles with its memory. */
class Churn private constructor(/** pages per minute that come back from the zram because somebody needed them */ val back: Long, /** pages per minute that go into it */ val out: Long, /** files read again soon after being let go */ val again: Long, /** apps closed by the core */ val kills: Long) {
    companion object {
        fun parse(text: String): Map<String, Long> = text.lineSequence().mapNotNull { l -> l.trim().split(' ').takeIf { it.size == 2 }?.let { (k, v) -> v.toLongOrNull()?.let { k to it } } }.toMap()

        /** Null if they are too close, or if the phone restarted between them. */
        fun between(a: Map<String, Long>, b: Map<String, Long>, ms: Long): Churn? {
            if (ms < 500 || a.isEmpty() || b.isEmpty()) return null
            fun d(k: String): Long = (b[k] ?: 0) - (a[k] ?: 0)
            if (d("pswpin") < 0 || d("pgfault") < 0) return null
            fun m(k: String) = d(k) * 60_000 / ms
            return Churn(m("pswpin"), m("pswpout"), m("workingset_refault_file"), d("oom_kill").coerceAtLeast(0))
        }
    }
}
