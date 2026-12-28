package dev.absolutelr.launcher.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Persists [HomeLayout] (favourites, folders, dock). Migrates the v0.1 pinned list on first run. */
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

    /** What the floating column had before the person began to change it, to be able to go back. */
    fun keepColumn() { if (!prefs.contains(COLUMN)) prefs.edit().putString(COLUMN, _layout.value.floating.joinToString("\n")).apply() }
    fun originalColumn(): List<String>? = prefs.getString(COLUMN, null)?.split('\n')?.filter { it.isNotBlank() }
    fun forgetColumn() = prefs.edit().remove(COLUMN).apply()

    private fun load(): HomeLayout {
        prefs.getString(KEY, null)?.let { return HomeLayout.decode(it) }
        val legacy = prefs.getString(LEGACY_KEY, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        return HomeLayout.fromLegacyPins(legacy)
    }

    private companion object {
        const val KEY = "layout_v2"
        const val LEGACY_KEY = "pinned"
        const val COLUMN = "floating_original"
    }
}

/** Settings v2 + snapshot history. Reads the v0.2 keys once and keeps them as the first snapshot. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("lr_launcher_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<LauncherSettings> = _settings.asStateFlow()
    private val _snapshots = MutableStateFlow(SettingsSnapshot.decodeAll(prefs.getString(SNAPS, "") ?: ""))
    val snapshots: StateFlow<List<SettingsSnapshot>> = _snapshots.asStateFlow()

    fun update(change: (LauncherSettings) -> LauncherSettings) {
        val s = change(_settings.value)
        if (s == _settings.value) return
        _settings.value = s
        prefs.edit().putString(KEY, s.encode()).apply()
    }

    /** Stores the current configuration (named, or automatic when leaving the customisation screen). */
    fun snapshot(name: String, what: LauncherSettings = _settings.value) {
        val list = SettingsSnapshot.push(_snapshots.value, SettingsSnapshot(System.currentTimeMillis(), name, what))
        _snapshots.value = list
        prefs.edit().putString(SNAPS, SettingsSnapshot.encodeAll(list)).apply()
    }

    /** Restores a snapshot; the configuration being replaced is kept so the restore can be undone. */
    fun restore(snap: SettingsSnapshot) {
        snapshot("Antes de restaurar")
        update { snap.settings }
    }

    /** What a file brought: its configuration, and its copies in the place of the ones that were here. */
    fun bring(s: LauncherSettings, snaps: List<SettingsSnapshot>) {
        _snapshots.value = snaps
        prefs.edit().putString(SNAPS, SettingsSnapshot.encodeAll(snaps)).apply()
        update { s }
    }

    /** What there was before the last file was brought, to be able to go back. */
    var before: String?
        get() = prefs.getString(BEFORE, null)
        set(v) = prefs.edit().putString(BEFORE, v).apply()

    fun deleteSnapshot(snap: SettingsSnapshot) {
        val list = _snapshots.value - snap
        _snapshots.value = list
        prefs.edit().putString(SNAPS, SettingsSnapshot.encodeAll(list)).apply()
    }

    private fun load(): LauncherSettings {
        prefs.getString(KEY, null)?.let { saved ->
            val s = LauncherSettings.decode(saved)
            if (LauncherSettings.versionOf(saved) >= LauncherSettings.VERSION) return s
            val old = LauncherSettings.isOld(saved)
            if (!old && s.upTo5(LauncherSettings.versionOf(saved)) == s) return s.also { prefs.edit().putString(KEY, it.encode()).apply() } // it was like that already, by choice
            // first start of 2.0 or of the Final Edition: the new look, and what there was before as a copy to go back to
            val was = if (old) SettingsSnapshot(System.currentTimeMillis(), "Antes de la 2.0", s.copy(backdrop = Backdrop.WALLPAPER)) else SettingsSnapshot(System.currentTimeMillis(), "Antes de la Final Edition", s)
            val snaps = SettingsSnapshot.push(SettingsSnapshot.decodeAll(prefs.getString(SNAPS, "") ?: ""), was)
            val next = (if (old) s.toV2() else s).upTo5(LauncherSettings.versionOf(saved))
            prefs.edit().putString(SNAPS, SettingsSnapshot.encodeAll(snaps)).putString(KEY, next.encode()).apply()
            return next
        }
        if (!prefs.contains("columns")) return LauncherSettings()
        val migrated = LauncherSettings.fromLegacy(
            columns = prefs.getInt("columns", 4),
            labels = prefs.getBoolean("labels", true),
            shape = prefs.getString("shape", null),
            swipeDown = prefs.getString("swipeDown", null),
            alarm = prefs.getBoolean("alarm", true),
        )
        prefs.edit().putString(KEY, migrated.encode()).apply()
        return migrated
    }

    companion object {
        /** What is saved now, for whoever is not the interface (the wallpaper). It changes nothing: the first start of a version is for the launcher. */
        fun peek(context: Context): LauncherSettings = prefs(context).getString(KEY, null)?.let {
            val s = LauncherSettings.decode(it)
            s.upTo5(LauncherSettings.versionOf(it))
        } ?: LauncherSettings()
        fun prefs(context: Context): SharedPreferences = context.getSharedPreferences("lr_launcher_settings", Context.MODE_PRIVATE)

        private const val KEY = "settings_v2"
        private const val SNAPS = "snapshots"
        private const val BEFORE = "before_import"
    }
}

/** Generic store for a pure model with encode/decode. */
class ModelStore<T>(
    private val prefs: SharedPreferences,
    private val key: String,
    private val decode: (String) -> T,
    private val encode: (T) -> String,
    empty: T,
) {
    private val _value = MutableStateFlow(prefs.getString(key, null)?.let(decode) ?: empty)
    val value: StateFlow<T> = _value.asStateFlow()

    fun update(change: (T) -> T) {
        val next = change(_value.value)
        if (next == _value.value) return
        _value.value = next
        prefs.edit().putString(key, encode(next)).apply()
    }
}

fun organizationStore(context: Context) = ModelStore(
    context.getSharedPreferences("lr_launcher_org", Context.MODE_PRIVATE), "org_v1",
    Organization::decode, Organization::encode, Organization(),
)

fun usageStore(context: Context) = ModelStore(
    context.getSharedPreferences("lr_launcher_usage", Context.MODE_PRIVATE), "usage_v1",
    Usage::decode, Usage::encode, Usage(),
)

/** App widgets placed on home (AppWidgetHost ids, in order). */
fun widgetStore(context: Context) = ModelStore(
    context.getSharedPreferences("lr_launcher_widgets", Context.MODE_PRIVATE), "widgets_v1",
    { s -> s.split(',').mapNotNull { it.toIntOrNull() } }, { l: List<Int> -> l.joinToString(",") }, emptyList(),
)
