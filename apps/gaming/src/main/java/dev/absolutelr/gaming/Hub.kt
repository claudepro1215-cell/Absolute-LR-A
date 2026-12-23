package dev.absolutelr.gaming

import android.app.Application
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.absolutelr.gaming.ai.AiSettings
import dev.absolutelr.gaming.ai.Captain
import dev.absolutelr.gaming.ai.Finding
import dev.absolutelr.gaming.ai.Survey
import dev.absolutelr.gaming.data.GameConfig
import dev.absolutelr.gaming.data.HudConfig
import dev.absolutelr.gaming.data.Settings
import dev.absolutelr.gaming.entry.HoleWidget
import dev.absolutelr.gaming.hole.HoleControl
import dev.absolutelr.gaming.lab.LabKind
import dev.absolutelr.gaming.library.Game
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.perf.Advice
import dev.absolutelr.gaming.perf.Analysis
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.session.SessionService
import dev.absolutelr.gaming.session.Telemetry
import dev.absolutelr.gaming.ui.AiTab
import dev.absolutelr.gaming.ui.Allowed
import dev.absolutelr.gaming.ui.Opened
import dev.absolutelr.gaming.ui.Orders
import dev.absolutelr.gaming.ui.Permit
import dev.absolutelr.gaming.ui.Place
import dev.absolutelr.gaming.ui.Ui
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Joins what the pieces of the app know into one state, and turns what is touched into orders for them. */
class Hub(application: Application) : AndroidViewModel(application), Orders {
    private val app = application as App
    val hole = HoleControl()
    private val _ui = MutableStateFlow(Ui(profiles = app.store.profiles.value, settings = app.store.settings.value, configs = app.store.games.value))
    val ui: StateFlow<Ui> = _ui
    private val games = Channel<Intent>(Channel.CONFLATED)
    /** Games to open: only the activity can do it with its own transition. */
    val launches = games.receiveAsFlow()
    private val asks = Channel<Permit>(Channel.CONFLATED)
    val requests = asks.receiveAsFlow()

    private val files = Channel<android.net.Uri>(Channel.CONFLATED)
    /** Reports to share. */
    val shares = files.receiveAsFlow()

    private var watching: Job? = null
    private var talking: Job? = null
    private var falling = false

    init {
        fun <T> StateFlow<T>.into(set: Ui.(T) -> Ui) { viewModelScope.launch { collect { v -> _ui.update { it.set(v) } } } }
        app.store.settings.into { copy(settings = it) }
        app.store.profiles.into { copy(profiles = it) }
        app.store.games.into { copy(configs = it) }
        app.sessions.heads.into { copy(heads = it) }
        app.library.others.into { copy(others = it) }
        app.lab.state.into { copy(lab = it) }
        app.vault.games.into { copy(memories = it) }
        app.vault.phone.into { copy(phone = it) }
        app.library.games.into { l -> copy(games = l, chosen = l?.let { g -> g.firstOrNull { it.pkg == chosen?.pkg } ?: g.firstOrNull { it.pkg == app.store.lastGame.value } ?: g.firstOrNull() }) }
        viewModelScope.launch { Link.state.collect { refresh() } }
        viewModelScope.launch {
            SessionService.live.collect { l ->
                _ui.update { it.copy(live = l) }
                if (l?.falling == true && !falling) hole.redshift()
                falling = l?.falling == true
            }
        }
        viewModelScope.launch {
            SessionService.finished.collect { id ->
                if (id == null) return@collect
                SessionService.seen()
                _ui.update { it.copy(place = Place.SESSIONS, against = null) }
                open(id)
            }
        }
        viewModelScope.launch { app.lab.state.collect { hole.modest = it.running != null } }
        viewModelScope.launch { app.sessions.load(); app.vault.load() }
    }

    private fun refresh() {
        val a = app.access
        _ui.update { it.copy(allowed = Allowed(a.overlay(), a.quiet(), a.usage(), a.notifications(), a.battery(), a.popup(), a.xiaomi, Link.state.value, Link.uid == 0), rival = Captain.rival(app)) }
    }

    /** The app is on screen: looks at the phone once per second. When it is not, nobody looks. */
    fun visible() {
        Link.refresh()
        refresh()
        Link.hold("app")
        viewModelScope.launch { app.library.load(app.access.usage()); shortcuts() }
        watching?.cancel()
        watching = viewModelScope.launch(Dispatchers.Default) {
            val t = Telemetry(app)
            while (isActive) {
                // during a session its own service measures: twice would be a waste
                if (_ui.value.live == null && (_ui.value.place == Place.CORE || _ui.value.place == Place.AI)) { val v = withContext(Dispatchers.IO) { t.read() }; _ui.update { it.copy(vitals = v) } }
                delay(1000)
            }
        }
    }

    fun hidden() { watching?.cancel(); Link.drop("app"); if (_ui.value.launching) _ui.update { it.copy(launching = false) }; if (_ui.value.lab.running != null) stopLab() }

    fun launchFrom(pkg: String) { viewModelScope.launch { val g = app.library.games.first { it != null }!!.firstOrNull { it.pkg == pkg } ?: return@launch; choose(g); delay(500); start() } }

    // ------------------------------------------------------------ orders

    override fun go(p: Place) = _ui.update { it.copy(place = p) }
    override fun ai(change: (AiSettings) -> AiSettings) = app.store.settings { it.copy(ai = change(it.ai)) }
    override fun aiTab(t: AiTab) { _ui.update { it.copy(aiTab = t) }; if (t == AiTab.SENSORS && _ui.value.survey == null) survey() }
    override fun aiSwitch() = SessionService.manual(app)
    override fun aiAccept() = SessionService.accept(app)
    override fun aiForget(pkg: String) { viewModelScope.launch { app.vault.forget(pkg); say("LR AI empieza de cero con ${app.library.label(pkg)}") } }

    private suspend fun ask(): List<Finding> { val l = try { Survey.run(app) } catch (e: Exception) { emptyList() }; _ui.update { it.copy(survey = l) }; return l }
    override fun survey() { if (_ui.value.surveying) return; _ui.update { it.copy(surveying = true) }; viewModelScope.launch { ask(); _ui.update { it.copy(surveying = false) } } }

    /** What this phone lets be measured, what was learned and what was decided, in a file. The person chooses whom to give it to. */
    override fun aiReport() {
        if (_ui.value.surveying) return
        _ui.update { it.copy(surveying = true) }
        viewModelScope.launch {
            val found = ask()
            val uri = withContext(Dispatchers.IO) { Survey.save(app, Survey.report(app, found, _ui.value.heads, app.vault.games.value.values, app.vault.phone.value).toString(1)) }
            _ui.update { it.copy(surveying = false) }
            if (uri == null) say("Android no dejó guardar el informe") else { say("Informe guardado en Descargas, LR Gaming"); files.trySend(uri) }
        }
    }
    override fun touched() = hole.touched()

    override fun choose(g: Game) { if (g.pkg != _ui.value.chosen?.pkg) { hole.pulse(0.35f); _ui.update { it.copy(chosen = g) } } }

    override fun start() {
        val s = _ui.value
        val g = s.chosen ?: return
        if (s.launching) return
        val intent = app.library.intent(g.pkg) ?: return say("${g.label} ya no está instalado")
        if (s.lab.running != null) stopLab()
        _ui.update { it.copy(launching = true) }
        viewModelScope.launch {
            // both things at the same time: the fall into the hole covers what the profile takes to apply
            val black = kotlinx.coroutines.CompletableDeferred<Unit>()
            hole.dive { black.complete(Unit) }
            val started = SessionService.start(app, g.pkg)
            if (started) withTimeoutOrNull(4500) { SessionService.live.first { it?.pkg == g.pkg && it.outcomes != null } }
            withTimeoutOrNull(1500) { black.await() }
            games.send(intent)
            delay(2500)
            // still here: the game did not open
            if (_ui.value.launching) { _ui.update { it.copy(launching = false) }; hole.surface() }
        }
    }

    override fun back() { val pkg = _ui.value.live?.pkg ?: return; app.library.intent(pkg)?.let { games.trySend(it) } }
    override fun end() = SessionService.stop(app)
    override fun assign(pkg: String, profile: String?) { app.store.game(pkg) { it.copy(profile = profile) }; hole.pulse(0.3f) }
    override fun game(pkg: String, change: (GameConfig) -> GameConfig) = app.store.game(pkg, change)
    override fun add(g: Game) { app.store.game(g.pkg) { it.copy(added = true, hidden = false) }; reload(); say("${g.label} está en la biblioteca") }
    override fun hide(g: Game) { app.store.game(g.pkg) { it.copy(added = false, hidden = true) }; reload() }
    private fun reload() { viewModelScope.launch { app.library.load(app.access.usage()) } }
    override fun settings(change: (Settings) -> Settings) = app.store.settings(change)
    override fun hud(change: (HudConfig) -> HudConfig) = app.store.hud(change)
    override fun save(p: Profile) = app.store.save(p)
    override fun delete(p: Profile) = app.store.delete(p)

    private suspend fun read(id: String?) = id?.let { app.sessions.open(it) }?.let { d -> withContext(Dispatchers.Default) { Opened(d, Analysis.report(d.track, d.frames)) } }
    override fun open(id: String?) { viewModelScope.launch { val r = read(id); _ui.update { it.copy(opened = r) } } }
    override fun compare(id: String?) { viewModelScope.launch { val r = read(id); _ui.update { it.copy(against = r) } } }
    override fun deleteSession(id: String) { viewModelScope.launch { app.sessions.delete(id); _ui.update { it.copy(opened = null, against = null) }; _ui.value.heads.firstOrNull()?.let { open(it.id) } } }

    /** Makes a profile with the recommendation on top of the one that the game uses, and gives it to the game. */
    override fun follow(a: Advice, pkg: String) {
        val base = app.store.profileOf(pkg)
        val p = base.copy(id = "own-${System.currentTimeMillis()}", name = "${app.library.label(pkg).take(14)} ajustado", summary = "", builtIn = false, cap = a.cap ?: base.cap, scale = a.scale ?: base.scale)
        app.store.save(p)
        app.store.game(pkg) { it.copy(profile = p.id) }
        say("Listo: «${p.name}» queda para ${app.library.label(pkg)}. Jugá otra vez y compará.")
    }

    override fun lab(kind: LabKind, minutes: Int) = app.lab.start(kind, minutes)
    override fun stopLab() = app.lab.stop()
    override fun allow(what: Permit) { asks.trySend(what) }

    private fun say(text: String) { talking?.cancel(); _ui.update { it.copy(message = text) }; talking = viewModelScope.launch { delay(3800); _ui.update { it.copy(message = null) } } }

    /** The most recent games, when holding the icon of the app. */
    private suspend fun shortcuts() = withContext(Dispatchers.IO) {
        val m = app.getSystemService(ShortcutManager::class.java)
        val top = _ui.value.games.orEmpty().take(3)
        try {
            m.dynamicShortcuts = top.map { g ->
                ShortcutInfo.Builder(app, g.pkg).setShortLabel(g.label.take(20)).setIntent(Intent(app, MainActivity::class.java).setAction(MainActivity.START).putExtra(MainActivity.PKG, g.pkg))
                    .setIcon(app.library.icon(g.pkg)?.let { Icon.createWithBitmap(it) } ?: Icon.createWithResource(app, R.mipmap.ic_launcher)).build()
            }
        } catch (_: Exception) { } // Android limits how often they can change
        HoleWidget.refresh(app)
    }

    override fun onCleared() { Link.drop("app") }

}
