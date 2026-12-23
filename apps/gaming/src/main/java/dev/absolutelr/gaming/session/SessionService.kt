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
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.overlay.Overlays
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Profile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
                if (pkg == null) { stopSelf(); return START_NOT_STICKY }
                enter(pkg)
            }
            PANEL -> if (_live.value != null) overlays.togglePanel() else stopSelf()
            STOP -> finish()
            else -> if (_live.value == null) stopSelf()
        }
        return START_NOT_STICKY // a session that Android killed does not come back by itself
    }

    private fun enter(pkg: String) {
        val app = App.get(this)
        val label = app.library.label(pkg)
        val profile = app.store.profileOf(pkg)
        val old = _live.value
        val first = Live(pkg, label, System.currentTimeMillis(), profile)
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

    private suspend fun run(first: Live, app: App) {
        Link.hold("session")
        val have = app.access.have()
        if (Need.LINK in have) Link.ready()
        val running = Need.LINK in have && withContext(Dispatchers.IO) { Link.run("pidof", first.pkg).ok }
        val rec = Recorder(first.pkg, first.label, first.start, first.profile)
        recorder = rec
        withContext(Dispatchers.Main) { overlays.open(first) }
        try {
            val outcomes = app.engine.apply(first.profile, first.pkg, app.access.have(), overlays.anchor, running)
            _live.value = _live.value?.copy(outcomes = outcomes)
            measure(first, rec, app)
        } finally {
            withContext(NonCancellable) { leave(rec, app) } // whatever happened, the phone goes back to how it was
        }
    }

    private suspend fun measure(first: Live, rec: Recorder, app: App) {
        val telemetry = Telemetry(this)
        val front = Foreground(this)
        val screen = getSystemService(PowerManager::class.java)
        val canSee = app.access.usage()
        var away = 0
        var vitals = Vitals()
        var shown = first.start
        while (scope.isActive) {
            val began = System.nanoTime()
            val on = screen.isInteractive
            val inFront = if (canSee) front.now() else first.pkg
            // still opening: the last thing Android saw is LR Gaming itself
            if ((own.value || inFront == packageName) && rec.track.size == 0 && System.currentTimeMillis() - first.start < 60_000) { delay(500); continue }
            val here = on && !own.value && (inFront == null || inFront == first.pkg)
            if (here) {
                // twice per second: Android only keeps the last 128 frames, and at 120 Hz that is one second
                telemetry.frames(first.pkg).let { rec.frames(it.second) }
                delay(500)
                val f = telemetry.frames(first.pkg)
                rec.frames(f.second)
                vitals = telemetry.read().copy(fps = f.first, frames = f.second)
                rec.second(vitals)
                // without access to the usage record, a picture that does not move for a long time means that the game is over
                away = if (!canSee && (vitals.fps.value ?: 1f) < 1f) away + 1 else 0
            } else away++
            val now = (_live.value ?: return).copy(inGame = here).let { if (here) rec.live(it, vitals) else it }
            _live.value = now
            withContext(Dispatchers.Main) { overlays.update(now) }
            if (rec.track.size > 0 && rec.track.size % 60 == 0 && here) app.sessions.save(rec.data()) // if the phone turns off, at most a minute is lost
            if (System.currentTimeMillis() - shown > 30_000) { shown = System.currentTimeMillis(); notify(now) }
            if (away > app.store.settings.value.autoEnd * 60) return
            delay((1000 - (System.nanoTime() - began) / 1_000_000).coerceIn(50, 1000))
        }
    }

    private suspend fun leave(rec: Recorder, app: App) {
        withContext(Dispatchers.Main) { overlays.close() }
        if (rec.track.size >= SHORTEST) { app.sessions.save(rec.data()); _finished.value = rec.data().head.id }
        app.engine.restore(overlays.anchor)
        Link.drop("session")
        recorder = null
        if (_live.value?.start == rec.data().head.start) { _live.value = null; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    }

    private fun finish() { val w = work; if (w == null || !w.isActive) { _live.value = null; stopSelf() } else w.cancel() }

    override fun onDestroy() {
        scope.cancel()
        overlays.close()
        _live.value = null
        Link.drop("session")
        super.onDestroy()
    }

    private fun notify(l: Live) = getSystemService(NotificationManager::class.java).notify(ID, notification(l))

    private fun notification(l: Live): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Sesión de juego", NotificationManager.IMPORTANCE_LOW).apply { description = "Se muestra mientras LR Gaming mide un juego"; setShowBadge(false) })
        fun act(a: String) = PendingIntent.getService(this, a.hashCode(), Intent(this, SessionService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val text = listOfNotNull(l.profile.name, l.avg?.let { "promedio ${Math.round(it)} FPS" }, if (l.seconds >= 60) "${l.seconds / 60} min" else null).joinToString(", ")
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_hole).setContentTitle(l.label).setContentText(text).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setColor(0xFF2A3BFF.toInt())
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(null, "Panel", act(PANEL)).build()).addAction(Notification.Action.Builder(null, "Terminar", act(STOP)).build()).build()
    }

    companion object {
        private const val ID = 41
        private const val CHANNEL = "session"
        private const val START = "start"
        private const val STOP = "stop"
        private const val PANEL = "panel"
        private const val PKG = "pkg"
        /** Shorter than this says nothing about a game. */ private const val SHORTEST = 20

        private val _live = MutableStateFlow<Live?>(null)
        /** The running session, or null. */
        val live: StateFlow<Live?> = _live
        private val _finished = MutableStateFlow<String?>(null)
        /** The session that has just ended, to show its result once. */
        val finished: StateFlow<String?> = _finished
        fun seen() { _finished.value = null }

        fun start(c: Context, pkg: String): Boolean = try { c.startForegroundService(Intent(c, SessionService::class.java).setAction(START).putExtra(PKG, pkg)); true } catch (e: Exception) { Log.w("LrSession", "start: ${e.message}"); false }
        fun stop(c: Context) { if (_live.value != null) try { c.startService(Intent(c, SessionService::class.java).setAction(STOP)) } catch (_: Exception) { } }
        fun panel(c: Context) { if (_live.value != null) try { c.startService(Intent(c, SessionService::class.java).setAction(PANEL)) } catch (_: Exception) { } }

        private val own = MutableStateFlow(false)
        /** LR Gaming itself is on screen. It is known at once, while Android's usage record takes a moment. */
        fun ownFront(on: Boolean) { own.value = on }

        /** For the panel: a change of profile without leaving the game. */
        fun retune(p: Profile, outcomes: List<dev.absolutelr.gaming.profile.Outcome>?) { _live.value = _live.value?.copy(profile = p, outcomes = outcomes) }
    }
}
