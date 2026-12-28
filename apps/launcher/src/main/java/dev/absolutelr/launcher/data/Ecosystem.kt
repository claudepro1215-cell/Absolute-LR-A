package dev.absolutelr.launcher.data

import androidx.compose.runtime.Immutable

/** The other apps of ABSOLUTE LR that home opens directly. [title] is only for when the app is not there to say its own. */
enum class LrApp(val packageName: String, val title: String, /** The same app under its trial name: it only counts while the final one is not there. */ val trial: String? = null) {
    GAMING("dev.absolutelr.gaming", "LR Gaming", "dev.absolutelr.gaming.prueba"),
    /** What LR Center and LR Settings were. */
    OPTIMIZER("dev.absolutelr.optimizer", "LR Optimizer", "dev.absolutelr.optimizer.prueba");

    /** Which one of [all] is this app. [pkg]: null for the ones that do not count, such as the copies of a work profile. */
    fun <T> among(all: List<T>, pkg: (T) -> String?): T? = all.firstOrNull { pkg(it) == packageName } ?: trial?.let { t -> all.firstOrNull { pkg(it) == t } }

    companion object {
        /** LR Optimizer took its place: wherever it was pinned, LR Optimizer is now. */
        const val CENTER = "dev.absolutelr.center"

        /** Its settings, as a page of LR Optimizer: LR Settings is no longer an app. */
        const val SETTINGS_TITLE = "LR Settings"
        const val SETTINGS_PAGE = "settings"
        /** The door that LR Optimizer leaves open for the rest of LR (its manifest). */
        const val OPEN_OPTIMIZER = "dev.absolutelr.optimizer.OPEN"

        /** Trial versions of this Launcher that no other version can update: they were signed with a key that was not kept. */
        val ORPHANS = setOf("dev.absolutelr.launcher.prueba")

        /** Whether the places of [pkg] are now of [heir], which is the LR app that is installed: a trial leaves its place to its final app, and LR Center to LR Optimizer. */
        fun isPast(pkg: String, heir: String): Boolean = pkg == CENTER && (heir == OPTIMIZER.packageName || heir == OPTIMIZER.trial) || entries.any { heir == it.packageName && pkg == it.trial }
    }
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
    /** The trial says that it is one in the lists. The card keeps the name of the app, which is made to its size. */
    val label: String get() = (state as? LrAppState.Ready)?.entry?.takeIf { it.packageName == app.packageName }?.label ?: app.title
    val packageName: String get() = (state as? LrAppState.Ready)?.entry?.packageName ?: app.packageName
}
