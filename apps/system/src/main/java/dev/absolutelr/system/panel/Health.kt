package dev.absolutelr.system.panel

import android.app.ApplicationExitInfo

/** What the service, once connected, has on the screen. */
enum class Place {
    /** Just connected. */ PREPARING,
    /** The strip is there, waiting for the finger. */ LISTENING,
    /** Out of the way on purpose: locked, lying down, or with the gesture turned off. */ RESTING,
    /** Android did not let it put its windows. */ FAILED,
}

/**
 * Three different things that used to be one: that the person gave the permission, that Android has the service connected, and
 * that the service can do its work. Only the last one is shown as working.
 */
enum class Health {
    /** Nobody turned it on, or somebody turned it off. */ OFF,
    /** Turned on; Android is starting it. */ STARTING,
    /** Turned on and not running: what the settings of Android call "not working". */ STUCK,
    /** Connected, without a place on the screen. */ FAILED,
    /** Connected, and out of the way on purpose. */ RESTING,
    /** Connected and listening. */ WORKING;

    val connected: Boolean get() = this == RESTING || this == WORKING

    companion object {
        /** [place] is null while Android has not connected it; [waited], that it has had time enough to. */
        fun of(enabled: Boolean, place: Place?, waited: Boolean): Health = when {
            place == Place.FAILED -> FAILED
            place == Place.LISTENING -> WORKING
            place != null -> RESTING
            !enabled -> OFF
            waited -> STUCK
            else -> STARTING
        }
    }
}

/** Why the process of the app ended. */
enum class Cause(
    val title: String,
    /** The person took its card away from the recent apps, one way or another. */ val recents: Boolean = false,
    /** A fault of this app, and not something that was done to it. */ val ours: Boolean = false,
) {
    SWIPED("HyperOS cerró LR System al sacarla de recientes", recents = true),
    CLEARED("HyperOS cerró LR System al borrar todas las recientes", recents = true),
    REMOVED("Android cerró LR System porque se sacó de recientes", recents = true),
    LOCKED("HyperOS cerró LR System al bloquear la pantalla"),
    CLEANED("El limpiador de HyperOS cerró LR System"),
    STOPPED("Se forzó la detención de LR System"),
    MEMORY("Android cerró LR System por falta de memoria"),
    RESOURCES("Android cerró LR System por gastar demasiado"),
    CRASH("LR System falló", ours = true),
    FROZE("LR System dejó de responder", ours = true),
    SELF("LR System se cerró sola", ours = true),
    UPDATED("Se actualizó LR System"),
    PERMISSION("Android cerró LR System al cambiar un permiso"),
    SYSTEM("El sistema cerró LR System");

    companion object {
        /** The names that Xiaomi gives to its cleanings: GarbageClean, AutoPowerKill, PeriodicCleaner… */
        private val xiaomi = Regex("\\b[A-Z][A-Za-z]+(Clean|Cleaner|Kill)\\b")

        /**
         * From what Android writes down of the end of a process. HyperOS uses "other" or "requested by the person" for its own
         * cleanings, and only the words tell them apart: «SwipeUpClean», or «stop dev.absolutelr.system due to SwipeUpClean».
         */
        fun of(reason: Int, said: String?): Cause {
            val s = said.orEmpty()
            return when (reason) {
                ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> CRASH
                ApplicationExitInfo.REASON_ANR -> FROZE
                ApplicationExitInfo.REASON_LOW_MEMORY -> MEMORY
                else -> when {
                    "SwipeUpClean" in s -> SWIPED
                    "OneKeyClean" in s || "ForceClean" in s -> CLEARED
                    "LockScreenClean" in s -> LOCKED
                    xiaomi.containsMatchIn(s) -> CLEANED
                    s.contains("remove task", ignoreCase = true) -> REMOVED
                    s.contains("installPackage", ignoreCase = true) -> UPDATED
                    else -> when (reason) {
                        ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> STOPPED
                        ApplicationExitInfo.REASON_PACKAGE_UPDATED, ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> UPDATED
                        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> PERMISSION
                        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> RESOURCES
                        ApplicationExitInfo.REASON_EXIT_SELF -> SELF
                        else -> SYSTEM
                    }
                }
            }
        }
    }
}

/** One end of the process. [connected]: whether the service was, or null if it was a version that did not say. */
data class Exit(val at: Long, val cause: Cause, val reason: Int, val said: String, val connected: Boolean?, val trace: String? = null) {
    /** A whole force stop, and not only the end of a process: with it, Android also takes the permission of accessibility away. */
    val forced: Boolean get() = (reason == ApplicationExitInfo.REASON_USER_REQUESTED || reason == ApplicationExitInfo.REASON_USER_STOPPED) && cause != Cause.REMOVED
}

/** How the last connection of the service ended. */
sealed interface Ending {
    /** The service was never connected, or its last connection has not ended. */ data object None : Ending
    /** The person turned it off in the settings. */ data class ByHand(val at: Long) : Ending
    /** Android let go of it, with the permission still given and the app alive. */ data class LetGo(val at: Long) : Ending
    /** The process ended with it. */ data class Closed(val exit: Exit) : Ending
    /** The phone was restarted, and the service did not come back. */ data class Restarted(val at: Long) : Ending
    /** It ended, and Android says nothing. */ data object Unknown : Ending

    companion object {
        /** [connected]: when it last connected; [ended]: when it was let go of in order, if it was; [last]: the newest end of the process; [boot]: when the phone started. */
        fun of(connected: Long, ended: Long, byHand: Boolean, last: Exit?, boot: Long, running: Boolean): Ending = when {
            running || connected == 0L -> None
            ended >= connected && ended > 0 -> if (byHand) ByHand(ended) else LetGo(ended)
            boot > maxOf(connected, last?.at ?: 0) -> Restarted(boot)
            last != null && last.at >= connected -> Closed(last)
            else -> Unknown
        }
    }
}
