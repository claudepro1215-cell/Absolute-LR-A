package dev.absolutelr.system.panel

/**
 * Whether the phone is locked, for the strip. When the person unlocks it, Android says so once, and for a moment the lock may still
 * answer that it is there; and with the fingerprint and the screen off, that can be said before the screen counts as on. What the
 * person did is worth more than that answer, until the screen goes off again.
 */
class Unlocked {
    private var present = false
    fun screen(on: Boolean, unlocked: Boolean) { present = on && (unlocked || present) }
    fun locked(answer: Boolean) = answer && !present
}
