package dev.absolutelr.launcher.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Persists [HomeLayout]. Migrates the v0.1 pinned list on first run. */
class HomeStore(context: Context) {
    private val prefs = context.getSharedPreferences("lr_launcher", Context.MODE_PRIVATE)
    private val _layout = MutableStateFlow(load())
    val layout: StateFlow<HomeLayout> = _layout.asStateFlow()

    /** Applies an edit; returns false if the edit was refused (no room, unknown folder…). */
    fun edit(change: (HomeLayout) -> HomeLayout?): Boolean {
        val next = change(_layout.value) ?: return false
        _layout.value = next
        prefs.edit().putString(KEY, next.encode()).apply()
        return true
    }

    private fun load(): HomeLayout {
        prefs.getString(KEY, null)?.let { return HomeLayout.decode(it) }
        val legacy = prefs.getString(LEGACY_KEY, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        return HomeLayout.fromLegacyPins(legacy)
    }

    private companion object {
        const val KEY = "layout_v2"
        const val LEGACY_KEY = "pinned"
    }
}

enum class IconShape { SYSTEM, LR }

enum class SwipeDownAction { NONE, SEARCH }

data class LauncherSettings(
    val homeColumns: Int = 4,
    val showHomeLabels: Boolean = true,
    val iconShape: IconShape = IconShape.LR,
    val swipeDown: SwipeDownAction = SwipeDownAction.SEARCH,
    val showNextAlarm: Boolean = true,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("lr_launcher_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<LauncherSettings> = _settings.asStateFlow()

    fun update(change: (LauncherSettings) -> LauncherSettings) {
        val s = change(_settings.value)
        _settings.value = s
        prefs.edit()
            .putInt("columns", s.homeColumns)
            .putBoolean("labels", s.showHomeLabels)
            .putString("shape", s.iconShape.name)
            .putString("swipeDown", s.swipeDown.name)
            .putBoolean("alarm", s.showNextAlarm)
            .apply()
    }

    private fun load(): LauncherSettings {
        val d = LauncherSettings()
        return LauncherSettings(
            homeColumns = prefs.getInt("columns", d.homeColumns).coerceIn(4, 5),
            showHomeLabels = prefs.getBoolean("labels", d.showHomeLabels),
            iconShape = enumOr(prefs.getString("shape", null), d.iconShape),
            swipeDown = enumOr(prefs.getString("swipeDown", null), d.swipeDown),
            showNextAlarm = prefs.getBoolean("alarm", d.showNextAlarm),
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
}
