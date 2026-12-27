package dev.absolutelr.wall

/**
 * How many frames per second the wallpaper asks for. Its size is always the one of the screen, so all that it can give up is frames, and always to
 * a whole part of what the display does: 60, or 30 with the battery saver on, with the phone hot, or if this phone does not arrive in time.
 */
class Budget {
    private var saving = false
    private var heat = 0
    private var slow = false
    private var frames = 0
    private var late = 0

    val fps: Int get() = if (saving || heat >= HOT || slow) LOW else HIGH

    fun conditions(heat: Int, saving: Boolean) { this.heat = heat; this.saving = saving }

    /** Each time that it is seen again is a new chance: what went slow, went slow then. */
    fun again() { slow = false; frames = 0; late = 0 }

    /** One frame drawn, [wasLate] if it missed its turn. The first ones do not count: everything else on the phone is also waking up. */
    fun frame(wasLate: Boolean) {
        if (++frames <= SETTLE) return
        if (wasLate) late++
        if (frames - SETTLE < WINDOW) return
        if (late > WINDOW / 4) slow = true
        frames = SETTLE; late = 0
    }

    companion object { const val HIGH = 60; const val LOW = 30; private const val HOT = 3; private const val SETTLE = 40; private const val WINDOW = 90 }
}
