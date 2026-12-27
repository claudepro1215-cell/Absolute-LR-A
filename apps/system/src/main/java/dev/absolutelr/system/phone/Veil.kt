package dev.absolutelr.system.phone

import android.app.Notification
import android.content.Context
import android.provider.Settings

/** How much of a notification is shown with the phone locked. */
enum class Shown { /** Everything. */ WHOLE, /** That there is one, and of which app. */ HIDDEN, /** Nothing, not even that. */ NOT }

/**
 * What the person chose in Android for the lock screen, which is what LR follows. If Android does not answer, it is taken as the most careful one.
 * [closed]: the phone is locked and nobody has shown who they are; without that, none of the rest matters.
 */
data class Veil(val closed: Boolean, val any: Boolean, val private: Boolean) {
    /** [visibility]: what the app said of its notice. [rule]: what the person said for that app or channel, or [NO_RULE]. */
    fun over(visibility: Int, rule: Int = NO_RULE): Shown = when {
        !closed -> Shown.WHOLE
        !any || visibility == Notification.VISIBILITY_SECRET || rule == Notification.VISIBILITY_SECRET -> Shown.NOT
        private && rule != Notification.VISIBILITY_PRIVATE -> Shown.WHOLE
        visibility == Notification.VISIBILITY_PUBLIC && rule != Notification.VISIBILITY_PRIVATE -> Shown.WHOLE
        else -> Shown.HIDDEN
    }

    companion object {
        /** Ranking.VISIBILITY_NO_OVERRIDE. */
        const val NO_RULE = -1000
        val OPEN = Veil(closed = false, any = true, private = true)

        fun read(c: Context, closed: Boolean): Veil {
            if (!closed) return OPEN
            fun on(key: String, or: Boolean) = try { Settings.Secure.getInt(c.contentResolver, key, if (or) 1 else 0) != 0 } catch (_: Exception) { false }
            return Veil(true, on("lock_screen_show_notifications", true), on("lock_screen_allow_private_notifications", false))
        }
    }
}
