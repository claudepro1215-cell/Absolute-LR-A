package dev.absolutelr.launcher.data

import androidx.compose.runtime.Immutable

/** The other apps of ABSOLUTE LR that home opens directly. [name] is only for when the app is not there to say its own. */
enum class LrApp(val packageName: String, val title: String) {
    GAMING("dev.absolutelr.gaming", "LR Gaming"),
    CENTER("dev.absolutelr.center", "LR Center"),
}

/** What Android says about one of them right now. */
sealed interface LrAppState {
    /** The list of apps is still being read. */
    data object Reading : LrAppState
    @Immutable data class Ready(val entry: AppEntry) : LrAppState
    /** Installed, but turned off in the settings of the phone. */
    data object Off : LrAppState
    data object Missing : LrAppState

    companion object {
        /** [entry]: its activity, if Android lists it. [enabled]: null when the package does not exist. */
        fun of(loaded: Boolean, entry: AppEntry?, enabled: Boolean?): LrAppState = when {
            entry != null -> Ready(entry)
            !loaded -> Reading
            enabled == false -> Off
            else -> Missing
        }
    }
}

@Immutable
data class LrSlot(val app: LrApp, val state: LrAppState) {
    val label: String get() = (state as? LrAppState.Ready)?.entry?.label ?: app.title
}
