package dev.absolutelr.gaming.data

import android.content.Context
import dev.absolutelr.gaming.profile.Profile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Settings, own profiles and what is known about each game. Small and rarely written: preferences are enough. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("lr-gaming", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(Codec.settings(prefs.getString("settings", null)))
    val settings: StateFlow<Settings> = _settings
    private val _profiles = MutableStateFlow(Profile.DEFAULTS + Codec.profiles(prefs.getString("profiles", null)))
    val profiles: StateFlow<List<Profile>> = _profiles
    private val _games = MutableStateFlow(Codec.games(prefs.getString("games", null)))
    val games: StateFlow<Map<String, GameConfig>> = _games
    private val _lastGame = MutableStateFlow(prefs.getString("last", null))
    val lastGame: StateFlow<String?> = _lastGame

    fun settings(change: (Settings) -> Settings) = synchronized(this) { _settings.value = change(_settings.value); prefs.edit().putString("settings", Codec.write(_settings.value)).apply() }

    fun hud(change: (HudConfig) -> HudConfig) = settings { it.copy(hud = change(it.hud)) }

    fun game(pkg: String): GameConfig = _games.value[pkg] ?: GameConfig(pkg)

    fun game(pkg: String, change: (GameConfig) -> GameConfig) = synchronized(this) { _games.value += pkg to change(game(pkg)); prefs.edit().putString("games", Codec.writeGames(_games.value)).apply() }

    fun profileOf(pkg: String?): Profile = profile(pkg?.let { game(it).profile })

    fun profile(id: String?): Profile = _profiles.value.firstOrNull { it.id == id } ?: Profile.BALANCED

    /** Saves a profile of one's own. The four built-in ones never change: they are the reference. */
    fun save(p: Profile) = synchronized(this) {
        val own = p.copy(builtIn = false)
        val l = _profiles.value
        _profiles.value = if (l.any { it.id == own.id && !it.builtIn }) l.map { if (it.id == own.id) own else it } else l + own
        prefs.edit().putString("profiles", Codec.writeProfiles(_profiles.value)).apply()
    }

    fun delete(p: Profile) = synchronized(this) {
        if (p.builtIn) return@synchronized
        _profiles.value = _profiles.value.filter { it.id != p.id }
        prefs.edit().putString("profiles", Codec.writeProfiles(_profiles.value)).apply()
        _games.value.values.filter { it.profile == p.id }.forEach { g -> game(g.pkg) { it.copy(profile = null) } }
    }

    fun played(pkg: String) { _lastGame.value = pkg; prefs.edit().putString("last", pkg).apply() }
}
