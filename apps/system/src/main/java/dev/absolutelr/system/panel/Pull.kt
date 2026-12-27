package dev.absolutelr.system.panel

/**
 * What a finger that pulled from the top and let go meant. Until 0.2.7 a slow pull had to come down almost a tenth of the screen, or go at 500 dp per
 * second: a short one closed the panel again and had to be done twice.
 */
object Pull {
    /** Speeds in dp per second, down is positive. */
    private const val SURE = 150f
    private const val PART = 0.09f

    /** [now]: how much of the panel is out, 0 to 1. [cancelled]: the system took the finger away in the middle; what it had already done counts. */
    fun opens(now: Float, speed: Float, cancelled: Boolean = false): Boolean = when {
        cancelled -> now > PART / 2 || speed > SURE
        speed > SURE -> true
        speed < -SURE -> false
        else -> now > PART
    }
}
