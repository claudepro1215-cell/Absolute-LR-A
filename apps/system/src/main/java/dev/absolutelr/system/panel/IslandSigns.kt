package dev.absolutelr.system.panel

import kotlin.math.roundToInt

/** When the strip leaves the place of the island to HyperOS. */
enum class IslandRoom(val title: String) { AUTO("Automático"), ALWAYS("Siempre"), NEVER("Nunca") }

/**
 * Whether the island of HyperOS may be on the screen. It is of Xiaomi and no app is told when it shows, so it is known by what makes it
 * appear: something playing, or a notice made for it. Any doubt leaves the place free: an island that cannot be touched is worse than a
 * gesture in the middle that opens the panel of Xiaomi.
 *
 * All the times are of the same clock, in milliseconds, and each one is passed in, so that it can be tested.
 */
class IslandSigns(private val linger: Long = 10 * 60_000L, private val proof: Long = 60_000L) {
    private var told = false
    private var playing = false
    private var paused = NEVER
    private var touched = NEVER
    private val made = HashSet<String>()

    /** Whether Android is telling what plays and what arrives. If it is not, the island could be there without anybody saying so. */
    fun told(yes: Boolean) { told = yes }
    /** [since]: when what is paused was paused; null if nothing is. The island stays for a while after that. */
    fun music(on: Boolean, since: Long?) { playing = on; paused = since ?: NEVER }
    fun notice(key: String, island: Boolean) { if (island) made += key else made -= key }
    /** The whole list, read again. */
    fun only(keys: Collection<String>) { made.clear(); made += keys }
    /** A touch in its place that pulled nothing: nobody does that unless there is something to touch. */
    fun touched(now: Long) { touched = now }

    private fun within(at: Long, span: Long, now: Long) = at != NEVER && now - at in 0 until span

    fun there(now: Long) = why(now) != null

    /** In words, for the report of the phone; null if there is no reason to think that it is there. */
    fun why(now: Long): String? = when {
        !told -> "Android no avisa qué suena ni qué llega"
        playing -> "hay algo sonando"
        made.isNotEmpty() -> "hay una notificación hecha para la isla"
        within(paused, linger, now) -> "algo se pausó hace poco"
        within(touched, proof, now) -> "la tocaste recién"
        else -> null
    }

    /** In how long the answer may change without anything else happening; null if it will not. */
    fun next(now: Long): Long? = if (!told || playing || made.isNotEmpty()) null
        else listOf(paused to linger, touched to proof).filter { (at, span) -> within(at, span, now) }.maxOfOrNull { (at, span) -> at + span - now }

    companion object {
        private const val NEVER = Long.MIN_VALUE

        /**
         * The place of the island in a screen [width] pixels wide: around the camera, [share] of the width. Both sides always keep
         * room for a finger, whatever the camera or the share.
         */
        fun place(width: Int, camera: Int?, share: Float): IntRange {
            val middle = camera?.takeIf { it in width * 35 / 100..width * 65 / 100 } ?: (width / 2)
            val half = width * share / 2
            val side = width * 15 / 100
            return (middle - half).roundToInt().coerceAtLeast(side)..(middle + half).roundToInt().coerceAtMost(width - side)
        }
    }
}
