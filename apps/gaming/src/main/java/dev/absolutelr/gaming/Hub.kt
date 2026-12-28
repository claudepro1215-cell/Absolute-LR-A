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
import dev.absolutelr.gaming.auto.Chooser
import dev.absolutelr.gaming.auto.Command
import dev.absolutelr.gaming.auto.Ground
import dev.absolutelr.gaming.ai.Autonomy
import dev.absolutelr.gaming.bench.Ranking
import dev.absolutelr.gaming.check.Checkup
import dev.absolutelr.gaming.check.Fix
import dev.absolutelr.gaming.check.Scene
import dev.absolutelr.gaming.data.GameConfig
import dev.absolutelr.gaming.data.HudConfig
import dev.absolutelr.gaming.data.Reach
import dev.absolutelr.gaming.data.Settings
import dev.absolutelr.gaming.data.VividConfig
import dev.absolutelr.gaming.entry.HoleWidget
import dev.absolutelr.gaming.hole.HoleControl
import dev.absolutelr.gaming.lab.LabKind
import dev.absolutelr.gaming.library.Game
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.link.LinkState
import dev.absolutelr.gaming.perf.Advice
import dev.absolutelr.gaming.perf.Analysis
import dev.absolutelr.gaming.memory.Census
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Refresh
import dev.absolutelr.gaming.profile.Sweep
import dev.absolutelr.gaming.session.SessionService
import dev.absolutelr.gaming.system.Kin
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
        app.store.keep.into { copy(keep = it) }
        app.store.answers.into { copy(answers = it) }
        app.keeper.apps.into { copy(apps = it) }
        app.keeper.locked.into { copy(locked = it) }
        app.store.benches.into { copy(benches = it) }
        viewModelScope.launch { ui.map { Triple(it.chosen?.pkg, it.benches, it.heads.size) }.distinctUntilChanged().collect { (pkg, all, _) -> rank(pkg?.let { all[it] }) } }
        // the mode that LR would choose, whenever something that it looks at changes
        viewModelScope.launch { ui.map { listOf(it.chosen?.pkg, it.memories[it.chosen?.pkg], it.vitals.level.value, it.vitals.charging, it.vitals.tBattery.value?.toInt(), it.rates) }.distinctUntilChanged().collect { _ui.update { s -> s.copy(pick = Chooser.pick(s.chosen?.let { s.memories[it.pkg] }, Ground(s.vitals.level.value, s.vitals.charging, s.vitals.tBattery.value ?: Float.NaN, s.rates.max()))) } } }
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
                // a turn of the comparison goes back to the comparison
                _ui.update { it.copy(place = if (it.benches.values.any { b -> b.runs.any { r -> r.session == id } }) Place.BENCH else Place.SESSIONS, against = null) }
                open(id)
            }
        }
        viewModelScope.launch { app.lab.state.collect { hole.modest = it.running != null } }
        viewModelScope.launch { app.sessions.load(); app.vault.load() }
    }

    private fun refresh() {
        val a = app.access
        _ui.update { it.copy(rates = app.engine.rates(), allowed = Allowed(a.overlay(), a.quiet(), a.usage(), a.notifications(), a.battery(), a.popup(), a.xiaomi, Link.state.value, Link.uid == 0, _ui.value.live == null && app.engine.pending, a.kin()), rival = Captain.rival(app)) }
    }

    /** The app is on screen: looks at the phone once per second. When it is not, nobody looks. */
    fun visible() {
        Link.refresh()
        refresh()
        Link.hold("app")
        viewModelScope.launch { app.library.load(app.access.usage()); shortcuts() }
        viewModelScope.launch { app.keeper.load() }
        if (app.store.settings.value.detect) SessionService.watch(app, true) // HyperOS may have ended it
        watching?.cancel()
        watching = viewModelScope.launch(Dispatchers.Default) {
            val t = Telemetry(app)
            var before: Census? = null
            var n = 0
            while (isActive) {
                val s = _ui.value
                val looks = s.place == Place.MONITOR
                // with the game on screen its own service measures: twice would be a waste. With LR Gaming on screen nobody else does
                if (s.live?.inGame != true && (looks || s.place in WATCHED)) { val v = withContext(Dispatchers.IO) { t.read() }; _ui.update { it.copy(vitals = v) } }
                if (looks) _ui.value.now.let { v -> _ui.update { it.copy(past = it.past.plus(v.fps.value, v.cpu.value, v.gpu.value, v.ramUsed.value?.div(1_073_741_824f), (it.live?.pilot?.let { p -> if (p.source == dev.absolutelr.gaming.ai.Source.BATTERY) v.tBattery else v.temperature.first } ?: v.temperature.first).value)) } }
                // hundreds of small files: only for who is looking at them, and not every second
                if ((looks || s.place == Place.MEMORY || s.place == Place.LIBRARY) && n % 3 == 0 && Link.state.value == LinkState.CONNECTED) {
                    val now = withContext(Dispatchers.IO) { app.keeper.census() }
                    if (now != null) { val l = app.keeper.loads(now, before).associateBy { it.pkg }; before = now; _ui.update { it.copy(loads = l) } }
                }
                if (n % 3 == 0) (_ui.value.live == null && app.engine.pending).let { v -> if (v != _ui.value.allowed.owed) _ui.update { it.copy(allowed = it.allowed.copy(owed = v)) } }
                if (looks && n % 3 == 0) _ui.update { it.copy(issues = Checkup.of(scene(it), app.library::label)) }
                n++
                delay(1000)
            }
        }
    }

    private fun scene(s: Ui): Scene {
        val v = s.now
        val total = v.ramTotal.value
        val mode = s.live?.profile ?: s.fullOf(s.chosen?.pkg)
        return Scene(
            owed = s.allowed.owed, linked = s.allowed.link == LinkState.CONNECTED || s.allowed.link == LinkState.READY, saver = app.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode, freeShare = if (total != null && total > 0) v.ramFree.value?.toFloat()?.div(total) else null, status = v.thermal.value?.ordinal, temp = v.temperature.first.value,
            charging = v.charging, level = v.level.value, hz = v.hz.value?.let { Math.round(it) }, topHz = s.rates.max(), wantsTop = s.live != null && mode.refresh == Refresh.MAX, load = s.loads.values.toList(), rival = s.rival, game = s.live?.pkg, playing = s.live != null, falling = s.live?.falling == true, steadiness = s.live?.steadiness, gpu = v.gpu.value, core = v.core.value, protected = s.keep + s.live?.let { app.store.game(it.pkg).keep }.orEmpty(), profile = mode.id,
        )
    }

    fun hidden() { watching?.cancel(); Link.drop("app"); if (_ui.value.launching) _ui.update { it.copy(launching = false) }; if (_ui.value.lab.running != null) stopLab() }

    fun launchFrom(pkg: String) { viewModelScope.launch { val g = app.library.games.first { it != null }!!.firstOrNull { it.pkg == pkg } ?: return@launch; choose(g); delay(500); start() } }

    // ------------------------------------------------------------ orders

    /** The door for the other apps of LR. A name that is not known opens the dashboard. */
    fun page(name: String?) = go(when (name) { "games" -> Place.LIBRARY; "performance" -> Place.PROFILES; "ai" -> Place.AI; "compare" -> Place.BENCH; "exceptions" -> Place.MEMORY; "display", "vivid" -> Place.DISPLAY; "monitor" -> Place.MONITOR; "sessions" -> Place.SESSIONS; "settings" -> Place.SYSTEM; else -> Place.CORE })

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
            val round = turn != null // a turn does not open the game until everything is in its place
            val started = SessionService.start(app, g.pkg, turn?.first, turn?.second ?: 0)
            turn = null
            if (started) withTimeoutOrNull(if (round) 15_000L else 6_000L) { SessionService.live.first { it?.pkg == g.pkg && it.outcomes != null } }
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
    override fun game(pkg: String, change: (GameConfig) -> GameConfig) {
        val was = app.store.game(pkg).keep
        app.store.game(pkg, change)
        val more = app.store.game(pkg).keep - was
        if (more.isNotEmpty() && _ui.value.live?.pkg == pkg) app.scope.launch { app.engine.release(more) }
    }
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
        val base = _ui.value.fullOf(pkg)
        val p = base.copy(id = "own-${System.currentTimeMillis()}", name = "${app.library.label(pkg).take(14)} ajustado", summary = "", builtIn = false, cap = a.cap ?: base.cap, scale = a.scale ?: base.scale)
        app.store.save(p)
        app.store.game(pkg) { it.copy(profile = p.id) }
        say("Listo: «${p.name}» queda para ${app.library.label(pkg)}. Jugá otra vez y compará.")
    }

    // ------------------------------------------------------------ who decides

    /** A turn of the comparison that is about to start: the mode, and its minutes. */
    private var turn: Pair<String, Int>? = null

    override fun command(c: Command) {
        app.store.settings { it.copy(command = c, ai = it.ai.copy(autonomy = if (c == Command.AUTO) Autonomy.AUTO else Autonomy.ADVISE)) }
        hole.pulse(0.45f)
        if (c == Command.AUTO && app.access.usage() && app.access.notifications() && !app.store.settings.value.detect) detect(true)
        say(if (c == Command.AUTO) "LR elige el modo de cada juego y lo ajusta mientras jugás" else "Nada cambia sin que lo elijas. LR AI solo sugiere")
    }

    override fun mode(p: Profile?) {
        val g = _ui.value.chosen
        if (p != null && p.experimental) { _ui.update { it.copy(asking = p) }; return }
        put(g?.pkg, p)
    }
    private fun put(pkg: String?, p: Profile?) {
        if (pkg != null) app.store.game(pkg) { it.copy(profile = p?.id) } else if (p != null) app.store.settings { it.copy(general = p.id) }
        hole.pulse(if (p?.id == "extreme") 0.8f else 0.35f)
    }
    override fun sure(yes: Boolean) { val p = _ui.value.asking; _ui.update { it.copy(asking = null) }; if (yes && p != null) put(_ui.value.chosen?.pkg, p) }

    override fun detect(on: Boolean) {
        if (on && !app.access.usage()) { allow(Permit.USAGE); return }
        app.store.settings { it.copy(detect = on) }
        SessionService.watch(app, on)
    }

    // ------------------------------------------------------------ memory

    override fun keep(pkgs: Collection<String>, on: Boolean) { app.store.keep(pkgs, on); if (on) app.scope.launch { app.engine.release(pkgs) } }
    /** What only the game that is being played protects. */
    private fun own() = _ui.value.live?.let { app.store.game(it.pkg).keep }.orEmpty()

    override fun clear() {
        if (_ui.value.clearing) return
        _ui.update { it.copy(clearing = true) }
        viewModelScope.launch {
            val r = if (Link.ready()) withContext(Dispatchers.IO) { app.keeper.clear(Sweep.ALL, _ui.value.live?.pkg, own()) } else null
            _ui.update { it.copy(clearing = false) }
            say(r?.let(app.engine::told) ?: "Shizuku no contestó: no se cerró nada")
        }
    }

    override fun close(pkg: String) {
        viewModelScope.launch {
            val r = if (Link.ready()) withContext(Dispatchers.IO) { app.keeper.clear(Sweep.RELENTLESS, _ui.value.live?.pkg, own(), only = setOf(pkg)) } else null
            say(if (r == null) "Shizuku no contestó: no se cerró nada" else if (r.closed.isNotEmpty()) "${app.library.label(pkg)} se cerró" else "Android no dejó cerrar ${app.library.label(pkg)}: está haciendo algo")
        }
    }

    override fun visit(k: Kin) { if (!app.access.visit(k)) say("${k.title} ya no está instalada") }

    override fun fix(f: Fix) {
        when (f) {
            Fix.Room -> clear()
            is Fix.Close -> close(f.pkg)
            Fix.Permits -> go(Place.SYSTEM)
            Fix.Screen -> go(Place.DISPLAY)
            is Fix.Mode -> app.store.profiles.value.firstOrNull { it.id == f.id }?.let { p -> if (_ui.value.live != null) say("Cambialo desde el panel del juego: queda aplicado al instante") else mode(p) }
            Fix.SaverOff -> viewModelScope.launch { val ok = Link.ready() && withContext(Dispatchers.IO) { app.engine.saverOff() }; if (ok) say("Ahorro de batería apagado") else { say("Apagalo desde Batería"); app.access.saver() } }
        }
    }

    // ------------------------------------------------------------ colours

    override fun colours() { viewModelScope.launch { val p = app.vivid.ask(); _ui.update { it.copy(paint = p) } } }

    private var coat: kotlinx.coroutines.Job? = null
    override fun vivid(change: (VividConfig) -> VividConfig) {
        val was = app.store.settings.value.vivid
        app.store.settings { it.copy(vivid = change(it.vivid)) }
        val now = app.store.settings.value.vivid
        if (now == was) return
        // what is always on is seen at once; what is for the games waits for one, or goes to the one that is open. The slider moves many times: only where it stops counts
        coat?.cancel()
        coat = app.scope.launch {
            delay(350)
            val always = now.on && now.reach == Reach.ALWAYS
            val l = _ui.value.live
            if (l != null && l.turn == 0 && !always) { app.engine.simple = now.simple; app.engine.vividNow(if (now.on) now.level else null)?.let(::say) } else if (always || app.vivid.touched) app.vivid.settle(now, always)
        }
    }

    override fun tryVivid() {
        if (_ui.value.trying || _ui.value.live != null) return
        _ui.update { it.copy(trying = true) }
        viewModelScope.launch {
            val v = app.store.settings.value.vivid
            val why = app.vivid.on(v.level, v.simple)
            if (why != null) say(why) else delay(6000)
            withContext(kotlinx.coroutines.NonCancellable) { app.store.settings.value.vivid.let { app.vivid.settle(it, it.on && it.reach == Reach.ALWAYS) } }
            _ui.update { it.copy(trying = false) }
        }
    }

    // ------------------------------------------------------------ one game

    override fun prepare(pkg: String, on: Boolean) {
        if (_ui.value.preparing != null) return
        _ui.update { it.copy(preparing = pkg) }
        app.scope.launch {
            val ok = app.engine.prepare(pkg, on)
            if (ok) app.store.game(pkg) { it.copy(prepared = on) }
            _ui.update { it.copy(preparing = null) }
            withContext(Dispatchers.Main) { say(if (ok) (if (on) "${app.library.label(pkg)} quedó preparado" else "Volvió a como lo dejó Android") else "Android no pudo prepararlo") }
        }
    }

    override fun turn(pkg: String, minutes: Int) {
        val next = (app.store.benches.value[pkg] ?: dev.absolutelr.gaming.bench.Bench(pkg)).next ?: return
        app.store.bench(pkg) { it.copy(minutes = minutes) }
        turn = next.id to minutes
        start()
    }

    override fun again(pkg: String, mode: String?) = app.store.bench(pkg) { b -> when { mode == null -> null; mode.startsWith("min:") -> b.copy(minutes = mode.drop(4).toIntOrNull() ?: b.minutes); else -> b.copy(runs = b.runs.filter { it.mode != mode }) } }

    private suspend fun rank(b: dev.absolutelr.gaming.bench.Bench?) {
        val open = b?.runs?.associate { r -> r.session to app.sessions.open(r.session)?.let { it.head.summary to it.track } }.orEmpty()
        val l = if (b == null) emptyList() else withContext(Dispatchers.Default) { Ranking.rows(b) { open[it] } }
        _ui.update { it.copy(ranking = l) }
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

    private companion object { /** Where the numbers of the phone are shown, or needed. */ val WATCHED = setOf(Place.CORE, Place.AI, Place.MEMORY, Place.DISPLAY, Place.BENCH, Place.FEATURES) }
}
