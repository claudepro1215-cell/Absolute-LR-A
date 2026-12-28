package dev.absolutelr.gaming.data

import android.content.Context
import dev.absolutelr.gaming.auto.Deciding
import dev.absolutelr.gaming.auto.Pick
import dev.absolutelr.gaming.bench.Bench
import dev.absolutelr.gaming.profile.Change
import dev.absolutelr.gaming.profile.Outcome
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Result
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

    private val _keep = MutableStateFlow(prefs.getStringSet("keep", null).orEmpty().toSet())
    /** Memory Exceptions: the apps that LR Gaming never closes nor holds back. They do not belong to any mode, so that changing it cannot lose them. */
    val keep: StateFlow<Set<String>> = _keep
    fun keep(pkgs: Collection<String>, on: Boolean) = synchronized(this) { _keep.value = if (on) _keep.value + pkgs else _keep.value - pkgs.toSet(); prefs.edit().putStringSet("keep", _keep.value).apply() }

    private val _answers = MutableStateFlow(prefs.getString("answers", null).orEmpty().split('\n').mapNotNull { l -> l.split('\t', limit = 3).let { p -> Change.entries.firstOrNull { it.name == p[0] }?.let { c -> Result.entries.firstOrNull { it.name == p.getOrNull(1) }?.let { c to (it to p.getOrNull(2).orEmpty()) } } } }.toMap())
    /** What this phone answered the last time that each change was asked for. */
    val answers: StateFlow<Map<Change, Pair<Result, String>>> = _answers
    fun answered(l: List<Outcome>) = synchronized(this) {
        _answers.value += l.filter { it.result != Result.MISSING }.associate { it.step.change to (it.result to it.note) }
        prefs.edit().putString("answers", _answers.value.entries.joinToString("\n") { "${it.key.name}\t${it.value.first.name}\t${it.value.second.replace('\n', ' ')}" }).apply()
    }

    private val _benches = MutableStateFlow(Bench.read(prefs.getString("benches", null)))
    val benches: StateFlow<Map<String, Bench>> = _benches
    fun bench(pkg: String, change: (Bench) -> Bench?) = synchronized(this) { val b = change(_benches.value[pkg] ?: Bench(pkg)); _benches.value = if (b == null) _benches.value - pkg else _benches.value + (pkg to b); prefs.edit().putString("benches", Bench.write(_benches.value.values)).apply() }

    /** The mode that [pkg] is going to have, and why if LR chose it. */
    fun mode(pkg: String, pick: () -> Pick): Pair<Profile, String?> = _settings.value.let { s -> Deciding.mode(s.command, game(pkg).profile, s.general, _profiles.value, pick) }

    /** The mode with what the game has of its own on top. */
    fun full(pkg: String, mode: Profile): Profile = Deciding.full(mode, game(pkg).tweaks, _settings.value.vivid)

    fun profile(id: String?): Profile = _profiles.value.firstOrNull { it.id == id } ?: Profile.BALANCED

    /** Saves a profile of one's own. The built-in ones never change: they are the reference. */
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
