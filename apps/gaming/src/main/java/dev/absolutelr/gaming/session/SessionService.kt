package dev.absolutelr.gaming.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import dev.absolutelr.gaming.App
import dev.absolutelr.gaming.MainActivity
import dev.absolutelr.gaming.R
import dev.absolutelr.gaming.ai.AiSettings
import dev.absolutelr.gaming.ai.Autonomy
import dev.absolutelr.gaming.ai.Captain
import dev.absolutelr.gaming.ai.Lever
import dev.absolutelr.gaming.ai.Phase
import dev.absolutelr.gaming.ai.Study
import dev.absolutelr.gaming.auto.Chooser
import dev.absolutelr.gaming.auto.Ground
import dev.absolutelr.gaming.bench.Bench
import dev.absolutelr.gaming.bench.Run
import dev.absolutelr.gaming.data.Reach
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.overlay.Overlays
import dev.absolutelr.gaming.profile.Change
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Stance
import dev.absolutelr.gaming.profile.Sweep
import dev.absolutelr.sysinfo.BatteryReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Exists only during a session: it starts when a game is launched from LR Gaming (or from its tile over a game that is
 * already open) and ends with it. Measures, draws the HUD and, on leaving, puts the phone back as it was.
 */
class SessionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var work: Job? = null
    private lateinit var overlays: Overlays
    private var recorder: Recorder? = null
    private var captain: Captain? = null
    /** Looks at what is on screen, to start the session of a game by itself. It lives in this service because Android does not let a new one start from behind. */
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        overlays = Overlays(this)
        scope.launch(Dispatchers.Main) { own.collect { if (it) overlays.hide() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> {
                val pkg = intent.getStringExtra(PKG)
                if (pkg == null) { rest(); return START_NOT_STICKY }
                enter(pkg, intent.getStringExtra(TURN), intent.getIntExtra(MINUTES, 0))
            }
            WATCH -> watch()
            UNWATCH -> { watcher?.cancel(); watcher = null; if (_live.value == null) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() } }
            MANUAL -> scope.launch { captain?.let { if (it.view?.phase == Phase.MANUAL || it.view?.phase == Phase.YIELDED) it.resume() else it.manual(); show(it) } }
            ACCEPT -> scope.launch { captain?.let { it.accept(); show(it) } }
            PANEL -> if (_live.value != null) overlays.togglePanel() else rest()
            STOP -> finish()
            // Android ended the app in the middle of something and brings the service back: the session is not resumed, but the phone goes back to how it was
            null -> App.get(this).let { app -> scope.launch { app.engine.heal(); withContext(Dispatchers.Main) { if (_live.value == null) { if (app.store.settings.value.detect) watch() else rest() } } } }
            else -> if (_live.value == null) rest()
        }
        return START_STICKY
    }

    /** With no session: goes back to watching, or goes away. */
    private fun rest() { if (watcher?.isActive == true) alert() else { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() } }

    private fun alert() = try { startForeground(ID, waiting(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE); true } catch (e: Exception) { Log.w("LrSession", "Android did not allow to watch: ${e.message}"); false }

    private fun watch() {
        val app = App.get(this)
        if (_live.value == null && !alert()) { stopSelf(); return }
        if (watcher?.isActive == true) return
        watcher = scope.launch {
            val front = Foreground(this@SessionService)
            val screen = getSystemService(PowerManager::class.java)
            var last: String? = null
            if (app.library.games.value == null) app.library.load(false)
            while (isActive) {
                // the game of a session is not news when it ends: otherwise it would start again by itself after «Terminar»
                _live.value?.let { last = it.pkg }
                // asleep, or with a session of its own that already looks: nothing to do
                if (screen.isInteractive && _live.value == null && app.access.usage()) {
                    val now = front.now()
                    if (now != last) {
                        last = now
                        val game = app.library.games.value?.firstOrNull { it.pkg == now }
                        if (game != null && app.store.game(game.pkg).detect && !own.value) withContext(Dispatchers.Main) { enter(game.pkg, null, 0) }
                    }
                }
                delay(if (screen.isInteractive) 2500 else 15_000)
            }
        }
    }

    private fun ground(app: App): Ground = BatteryReader(this).read().let { b -> Ground(b.levelPercent.value, b.source.value != null && b.source.value != "Batería", b.temperatureC.value ?: Float.NaN, app.engine.maxHz().toInt()) }

    private fun enter(pkg: String, turn: String?, minutes: Int) {
        val app = App.get(this)
        val label = app.library.label(pkg)
        val (profile, why) = turn?.let { id -> (Bench.TURNS.firstOrNull { it.id == id } ?: Profile.NONE) to null } ?: app.store.mode(pkg) { Chooser.pick(app.vault.of(pkg), ground(app)) }
        val old = _live.value
        val first = Live(pkg, label, System.currentTimeMillis(), profile, why = why, turn = if (turn != null) minutes.coerceIn(1, 30) * 60 else 0)
        try {
            startForeground(ID, notification(first), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } catch (e: Exception) { Log.w("LrSession", "Android did not allow the session: ${e.message}"); stopSelf(); return }
        if (old?.pkg == pkg && work?.isActive == true) return
        val before = work
        _live.value = first
        app.store.played(pkg)
        work = scope.launch {
            before?.let { it.cancel(); it.join() }
            run(first, app)
        }
    }

    /** The mode with what the game has of its own; in a comparison, the mode alone, so that each turn is the same for everybody. */
    private fun full(app: App, l: Live) = if (l.turn > 0) l.profile else app.store.full(l.pkg, l.profile)

    private suspend fun run(first: Live, app: App) {
        Link.hold("session")
        val rec = Recorder(first.pkg, first.label, first.start, first.profile)
        recorder = rec
        var began: Ground? = null
        try {
            val have = app.access.have()
            if (Need.LINK in have) Link.ready()
            var running = Need.LINK in have && open(first.pkg)
            // a turn starts with the game closed: the resolution is only read when it opens, and the one of the turn before would stay
            if (running && first.turn > 0) { withContext(Dispatchers.IO) { Link.run("am", "stop-app", "--user", "0", first.pkg) }; delay(600); running = open(first.pkg) }
            app.vault.load()
            // what LR AI wants to compare with whole sessions goes in from the start, over the profile of the person
            val conf = app.store.game(first.pkg)
            val wish = full(app, first)
            val ai = brain(app, first.pkg, wish)
            val (scale, why) = Study.sharpness(app.vault.of(first.pkg), (wish.scale * 100).toInt(), ai.autonomy == Autonomy.AUTO && ai.stance == Stance.CARE && Lever.SCALE in ai.levers && Need.LINK in have && !running && first.turn == 0)
            val profile = if (scale < (wish.scale * 100).toInt()) wish.copy(scale = scale / 100f) else wish
            app.engine.simple = app.store.settings.value.vivid.simple
            began = ground(app)
            withContext(Dispatchers.Main) { overlays.open(first) }
            val outcomes = app.engine.apply(profile, first.pkg, app.access.have(), overlays.anchor, running, conf.keep).map { o -> if (why != null && o.step.change == Change.SCALE) o.copy(note = "$why ${o.note}") else o }
            _live.update { it?.copy(outcomes = outcomes) }
            app.store.answered(outcomes)
            captain = Captain(app, first.pkg, first.start, profile, app.access.have(), overlays.anchor, ai)
            measure(first, rec, app, ai)
        } finally {
            withContext(NonCancellable) {
                val b = began
                if (b != null && first.turn > 0 && rec.track.size >= first.turn * 0.8f) app.store.bench(first.pkg) { it.with(Run(first.profile.id, first.start.toString(), first.start, b.temp, b.level ?: -1, b.charging, _live.value?.outcomes.orEmpty().filter { o -> !o.good }.map { o -> o.step.title })) }
                leave(rec, app) // whatever happened, the phone goes back to how it was
            }
        }
    }

    private suspend fun open(pkg: String) = withContext(Dispatchers.IO) { Link.run("pidof", pkg).ok }

    /** LR AI for this session: what the person set, with the priority of the mode. Without LR Gaming there is no LR AI either. */
    private fun brain(app: App, pkg: String, p: Profile): AiSettings = app.store.settings.value.ai.let { s -> app.store.game(pkg).ai?.let { s.copy(autonomy = it) } ?: s }.let { s ->
        if (p.id == Profile.NONE.id) s.copy(autonomy = Autonomy.OFF) else s.copy(stance = p.stance, target = if (p.stance == Stance.CARE) s.target else maxOf(s.target, 45f))
    }

    private suspend fun measure(first: Live, rec: Recorder, app: App, ai: AiSettings) {
        val telemetry = Telemetry(this)
        val front = Foreground(this)
        val screen = getSystemService(PowerManager::class.java)
        val canSee = app.access.usage()
        var away = 0
        var gone = 0
        var vitals = Vitals()
        var shown = first.start
        var ruled = first.profile // the profile that the engine takes as its ceiling
        var wish = full(app, first)
        telemetry.lean = wish.lean
        var looked = 0; var pause = 60 // seconds between one look at the memory and the next
        while (scope.isActive) {
            val began = System.nanoTime()
            val on = screen.isInteractive
            val inFront = if (canSee) front.now() else first.pkg
            // still opening: the last thing Android saw is LR Gaming itself
            if ((own.value || inFront == packageName) && rec.track.size == 0 && System.currentTimeMillis() - first.start < 60_000) { delay(500); continue }
            val here = on && !own.value && (inFront == null || inFront == first.pkg)
            if (here) {
                if (gone >= 15) captain?.broke()
                gone = 0
                // twice per second: Android only keeps the last 128 frames, and at 120 Hz that is one second
                val early = telemetry.frames(first.pkg).second
                rec.frames(early)
                delay(500)
                val f = telemetry.frames(first.pkg)
                rec.frames(f.second)
                vitals = telemetry.read(first.pkg).copy(fps = f.first, frames = f.second)
                rec.second(vitals, captain?.cap ?: 0)
                val l = _live.value
                if (l != null && l.profile != ruled) { // another profile, from the panel: what was learned with the old one is closed
                    captain?.leave(); captain = null
                    if (l.outcomes != null) { ruled = l.profile; wish = full(app, l); telemetry.lean = wish.lean; captain = Captain(app, first.pkg, System.currentTimeMillis(), wish, app.access.have(), overlays.anchor, brain(app, first.pkg, wish)); telemetry.forgetGame() }
                }
                // room again if it is missing; if closing did not help, it insists less and less
                if (wish.sweep != Sweep.NONE && Need.LINK in app.access.have() && rec.track.size - looked >= pause) {
                    looked = rec.track.size
                    scope.launch(Dispatchers.IO) {
                        if (!app.keeper.again(wish.sweep)) return@launch
                        val r = app.keeper.clear(wish.sweep, first.pkg, app.store.game(first.pkg).keep) ?: return@launch
                        pause = if (r.gained >= 100) 60 else (pause * 2).coerceAtMost(900)
                        if (r.closed.isNotEmpty()) _live.update { it?.copy(room = app.engine.told(r)) }
                    }
                }
                if (first.turn > 0 && rec.track.size >= first.turn) { withContext(Dispatchers.Main) { overlays.say("Pasada terminada: volvé a LR Gaming") }; delay(5000); return }
                captain?.beat(vitals, early + f.second, telemetry)?.let { p -> _live.update { it?.copy(pilot = p) } }
                // without access to the usage record, a picture that does not move for a long time means that the game is over
                away = if (!canSee && (vitals.fps.value ?: 1f) < 1f) away + 1 else 0
            } else { away++; gone++ }
            val now = _live.updateAndGet { l -> l?.copy(inGame = here)?.let { if (here) rec.live(it, vitals) else it } } ?: return
            withContext(Dispatchers.Main) { overlays.update(now) }
            if (rec.track.size > 0 && rec.track.size % 60 == 0 && here) app.sessions.save(rec.data()) // if the phone turns off, at most a minute is lost
            if (System.currentTimeMillis() - shown > 30_000) { shown = System.currentTimeMillis(); notify(now) }
            if (away > app.store.settings.value.autoEnd * 60) return
            delay((1000 - (System.nanoTime() - began) / 1_000_000).coerceIn(50, 1000))
        }
    }

    private suspend fun leave(rec: Recorder, app: App) {
        _live.update { l -> if (l?.start.toString() == rec.data().head.id) l?.copy(over = true) else l }
        withContext(Dispatchers.Main) { overlays.close() }
        captain?.leave()
        captain = null
        if (rec.track.size >= SHORTEST) { app.sessions.save(rec.data()); _finished.value = rec.data().head.id }
        app.engine.restore(overlays.anchor)
        app.store.settings.value.vivid.let { v -> if (v.on && v.reach == Reach.ALWAYS && Link.usable) app.vivid.on(v.level, v.simple) }
        Link.drop("session")
        recorder = null
        if (_live.value?.start == rec.data().head.start) { _live.value = null; withContext(Dispatchers.Main) { rest() } }
    }

    private fun show(c: Captain) { c.view?.let { p -> _live.update { it?.copy(pilot = p) }; _live.value?.let { l -> scope.launch(Dispatchers.Main) { overlays.update(l) } } } }

    private fun finish() { val w = work; if (w == null || !w.isActive) { _live.value = null; rest() } else w.cancel() }

    override fun onDestroy() {
        scope.cancel()
        overlays.close()
        _live.value = null
        Link.drop("session")
        super.onDestroy()
    }

    /** The notice of watching: silent, small, and with the way to turn it off. */
    private fun waiting(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(IDLE, "Detección de juegos", NotificationManager.IMPORTANCE_MIN).apply { description = "Se muestra mientras LR Gaming espera que abras un juego"; setShowBadge(false) })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, IDLE).setSmallIcon(R.drawable.ic_stat_hole).setContentTitle("LR Gaming").setContentText("Listo: cuando abras un juego, aplica su modo").setContentIntent(open).setOngoing(true).setColor(RED).build()
    }

    private fun notify(l: Live) = getSystemService(NotificationManager::class.java).notify(ID, notification(l))

    private fun notification(l: Live): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Sesión de juego", NotificationManager.IMPORTANCE_LOW).apply { description = "Se muestra mientras LR Gaming mide un juego"; setShowBadge(false) })
        fun act(a: String) = PendingIntent.getService(this, a.hashCode(), Intent(this, SessionService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val text = listOfNotNull(l.profile.name, l.pilot?.takeIf { it.phase == Phase.HOLDING || it.phase == Phase.TRYING || it.phase == Phase.GUARDING }?.let { "LR AI: ${it.tune.words}" }, l.avg?.let { "promedio ${Math.round(it)} FPS" }, if (l.seconds >= 60) "${l.seconds / 60} min" else null).joinToString(", ")
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_hole).setContentTitle(l.label).setContentText(text).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setColor(RED)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(null, "Panel", act(PANEL)).build()).addAction(Notification.Action.Builder(null, "Terminar", act(STOP)).build()).build()
    }

    companion object {
        private const val ID = 41
        private const val CHANNEL = "session"
        private const val IDLE = "watch"
        private const val RED = 0xFFE3121F.toInt()
        private const val WATCH = "watch"
        private const val UNWATCH = "unwatch"
        private const val TURN = "turn"
        private const val MINUTES = "minutes"
        private const val START = "start"
        private const val STOP = "stop"
        private const val PANEL = "panel"
        private const val PKG = "pkg"
        private const val MANUAL = "manual"
        private const val ACCEPT = "accept"
        /** Shorter than this says nothing about a game. */ private const val SHORTEST = 20

        private val _live = MutableStateFlow<Live?>(null)
        /** The running session, or null. */
        val live: StateFlow<Live?> = _live
        private val _finished = MutableStateFlow<String?>(null)
        /** The session that has just ended, to show its result once. */
        val finished: StateFlow<String?> = _finished
        fun seen() { _finished.value = null }

        /** [turn], [minutes]: a turn of the comparison, with that mode and nothing of the person's on top. */
        fun start(c: Context, pkg: String, turn: String? = null, minutes: Int = 0): Boolean = try { c.startForegroundService(Intent(c, SessionService::class.java).setAction(START).putExtra(PKG, pkg).putExtra(TURN, turn).putExtra(MINUTES, minutes)); true } catch (e: Exception) { Log.w("LrSession", "start: ${e.message}"); false }
        fun stop(c: Context) { if (_live.value != null) try { c.startService(Intent(c, SessionService::class.java).setAction(STOP)) } catch (_: Exception) { } }
        fun panel(c: Context) { if (_live.value != null) try { c.startService(Intent(c, SessionService::class.java).setAction(PANEL)) } catch (_: Exception) { } }

        /** Noticing games by itself, on or off. */
        fun watch(c: Context, on: Boolean) { try { if (on) c.startForegroundService(Intent(c, SessionService::class.java).setAction(WATCH)) else c.startService(Intent(c, SessionService::class.java).setAction(UNWATCH)) } catch (e: Exception) { Log.w("LrSession", "watch: ${e.message}") } }

        /** Switches between the hands of the person and the engine, for this session. */
        fun manual(c: Context) = tell(c, MANUAL)
        /** Yes to what the engine suggests. */
        fun accept(c: Context) = tell(c, ACCEPT)
        private fun tell(c: Context, what: String) { if (_live.value != null) try { c.startService(Intent(c, SessionService::class.java).setAction(what)) } catch (_: Exception) { } }

        private val own = MutableStateFlow(false)
        /** LR Gaming itself is on screen. It is known at once, while Android's usage record takes a moment. */
        fun ownFront(on: Boolean) { own.value = on }

        /** For the panel: a change of profile without leaving the game. */
        fun retune(p: Profile, outcomes: List<dev.absolutelr.gaming.profile.Outcome>?) { _live.update { it?.copy(profile = p, outcomes = outcomes) } }
    }
}
