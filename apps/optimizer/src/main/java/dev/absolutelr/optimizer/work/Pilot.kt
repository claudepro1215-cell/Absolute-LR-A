package dev.absolutelr.optimizer.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import dev.absolutelr.adaptive.AppLoad
import dev.absolutelr.adaptive.Mind
import dev.absolutelr.adaptive.Mood
import dev.absolutelr.adaptive.Note
import dev.absolutelr.adaptive.Pulse
import dev.absolutelr.adaptive.Room
import dev.absolutelr.adaptive.Sight
import dev.absolutelr.adaptive.Turn
import dev.absolutelr.link.Link
import dev.absolutelr.optimizer.App
import dev.absolutelr.optimizer.MainActivity
import dev.absolutelr.optimizer.R
import dev.absolutelr.optimizer.phone.Apps
import dev.absolutelr.optimizer.phone.Life
import dev.absolutelr.optimizer.phone.Vitals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** LR Adaptive on this phone: looks at it, lets the [Mind] decide, and has it done. What it does is always written down, with the reason. */
class Pilot(context: Context, private val keep: Keep, private val apps: Apps, private val life: Life, private val runner: Runner, private val clearing: Clearing, private val scope: CoroutineScope, /** It has just begun to slow down because of the heat: °C, and the app in sight. */ private val hot: (Float?, String?) -> Unit, private val told: (Set<Mood>) -> Unit) {
    private val app = context.applicationContext
    private val vitals = Vitals(app)
    private val power = app.getSystemService(PowerManager::class.java)
    private val lock = Mutex()
    private var mind = Mind(start = keep.moods)
    private var sight: Sight? = null
    private var seen = 0L

    /** Which one it goes to with [moods]: while there is a game, Gaming, if the person asked for it. */
    private fun profile(c: Choices, moods: Set<Mood>) = if (c.games && Mood.GAME in moods) "gaming" else c.profile
    /** The one that the phone is at right now. */
    fun place(): String? = profile(keep.choices.value, keep.moods)
    private fun over(c: Choices, moods: Set<Mood>): Set<Mood> = if (c.adaptive) moods else emptySet()

    /** One look. It costs some milliseconds, and nearly always decides nothing. */
    suspend fun look(): Turn? = lock.withLock {
        val c = keep.choices.value
        if (!c.adaptive && !c.games && !c.heat) { rest(); return null }
        val v = vitals.read(false); val now = System.currentTimeMillis()
        val s = sight ?: Sight(apps.home()).also { sight = it; seen = now - 6 * Life.HOUR }
        val news = life.events(seen, now); if (news != null) { s.feed(news.filter { it.at > seen }); seen = news.lastOrNull()?.at?.coerceAtLeast(seen) ?: seen }
        val turn = mind.step(Pulse(
            SystemClock.elapsedRealtime(), power.isInteractive, v.level ?: 100, v.plugged, v.thermal.level.value?.ordinal, v.thermal.headroom.value, v.celsius, v.room, v.cpu?.total,
            if (news == null) null else s.hops(now), s.front?.let(apps::game) == true,
        ), eager = runner.profile(c.profile)?.room ?: Room.LOW)
        if (turn.entered.isNotEmpty() || turn.left.isNotEmpty()) {
            keep.moods = turn.moods; told(turn.moods)
            if (c.heat && Mood.HOT in turn.entered) hot(v.celsius, s.front)
            // whoever only wants to be told does not want anything moved
            if (c.adaptive || c.games) {
                val old = turn.moods - turn.entered + turn.left
                keep.halfway = true; val m = runner.follow({ profile(it, old) to over(it, old) }) { profile(it, turn.moods) to over(it, turn.moods) }; keep.halfway = false
                keep.note(Note.Kind.ENGINE, listOfNotNull(turn.why, m.done.takeIf { it.isNotEmpty() }?.joinToString { "${it.title}: ${it.now}" }, m.waiting.takeIf { it.isNotEmpty() }?.let { "Sin permiso para: ${it.joinToString { l -> l.title }}" }).joinToString(". ") + ".") }
        }
        if (turn.room && c.room && c.adaptive && Link.usable && keep.patience.ready(now)) room(v.threshold * 2 - v.memory.available)
        turn
    }

    /** Whether it adapts, or to what, has just changed: the phone goes whole to where it should be. */
    suspend fun again() { if (keep.moods.isNotEmpty()) runner.follow { profile(it, keep.moods) to over(it, keep.moods) } }

    /** The person turned it off: what it had moved goes back. */
    private suspend fun rest() { if (keep.moods.isNotEmpty()) { keep.moods = emptySet(); told(emptySet()); runner.follow { it.profile to emptySet() } }; mind = Mind() }

    /** The moods that count right now for whoever changes the profile by hand. */
    fun over(): Set<Mood> = over(keep.choices.value, keep.moods)

    /** Closes the least that is enough, of what does nothing. [short]: kB that are missing. */
    private fun room(short: Long) {
        apps.ready(); val all = clearing.look() ?: run { keep.note(Note.Kind.MEMORY, "Falta lugar, y el puente con Shizuku no respondió: no cerré nada."); return }; val now = System.currentTimeMillis()
        // when it was no use the next time takes longer, and it is said
        fun tried(useful: Boolean, text: String) { val p = keep.patience.tried(now, useful); keep.patience = p; keep.note(Note.Kind.MEMORY, if (useful) text else "$text Si sigue faltando, vuelvo a probar en ${p.words}.") }
        val day = life.day(24, apps.home(), now)
        var left = short.coerceAtLeast(200_000); val chosen = mutableListOf<AppLoad>()
        for (x in clearing.choose(all) { p -> day?.apps?.get(p)?.last?.takeIf { it > 0 }?.let { (now - it) / Life.HOUR.toFloat() } }) if (x.spare == null && left > 0 && chosen.size < 5) { chosen += x.app; left -= x.app.own }
        if (chosen.isEmpty()) { tried(false, "Falta lugar, y no hay nada en espera que convenga cerrar."); return }
        val r = clearing.close(chosen.map { it.pkg })
        tried(r.gained >= Clearing.NOISE, "Cerré ${r.apps.joinToString { apps.title(it) }.ifEmpty { "nada" }}. " + Clearing.words(r, ::mb))
        learn(r.apps)
    }

    /** Looks a while later at which ones came back by themselves: closing those is no use, and the next time they are left alone. */
    fun learn(closed: List<String>) { if (closed.isNotEmpty()) scope.launch(Dispatchers.IO) {
        delay(75_000); val from = System.currentTimeMillis() - 80_000
        val opened = life.events(from, System.currentTimeMillis())?.map { it.pkg }?.toSet().orEmpty() // the ones that the person opened did not come back by themselves
        val back = clearing.back(closed.filter { it !in opened })
        keep.closed(closed.filter { it !in opened }, back)
        if (back.isNotEmpty()) keep.note(Note.Kind.MEMORY, "${back.joinToString { apps.title(it) }} ${if (back.size == 1) "volvió sola" else "volvieron solas"} al rato: cerrarl${if (back.size == 1) "a" else "as"} no sirve.")
    } }

    companion object { fun mb(kb: Long): String = if (kb >= 1_048_576) String.format(java.util.Locale("es", "AR"), "%.2f GB", kb / 1_048_576f) else "${Math.round(kb / 1024f)} MB" }
}

/**
 * The engine looking all the time. It only exists if the person turned it on, with the notice that Android asks for. With the screen off it does nothing at
 * all: it waits for Android to say that it came on, that the phone heats up or that the cable moved.
 */
class LiveService : Service() {
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Default + App.get(this).calm) }
    private val machine by lazy { App.get(this).machine }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private var clock: Job? = null
    private var began = 0L; private var cost = 0L

    private val news = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_ON -> tick()
                Intent.ACTION_SCREEN_OFF -> { clock?.cancel(); scope.launch { machine.live(this@LiveService) } }
                else -> scope.launch { machine.live(this@LiveService) }
            }
        }
    }
    private val heat = PowerManager.OnThermalStatusChangedListener { scope.launch { machine.live(this@LiveService) } }

    override fun onCreate() {
        super.onCreate()
        began = SystemClock.elapsedRealtime(); cost = Process.getElapsedCpuTime()
        startForeground(NOTICE, notice("Mirando el teléfono"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        registerReceiver(news, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED); addAction(Intent.ACTION_BATTERY_LOW) })
        power.addThermalStatusListener(mainExecutor, heat)
        machine.deck.live.value = true
        if (power.isInteractive) tick()
    }
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int = START_STICKY
    override fun onBind(i: Intent?): IBinder? = null
    override fun onDestroy() {
        unregisterReceiver(news); power.removeThermalStatusListener(heat); scope.cancel(); machine.deck.live.value = false
        super.onDestroy()
    }

    private fun tick() {
        clock?.cancel()
        clock = scope.launch { while (true) { val t = machine.live(this@LiveService); val pace = machine.keep.choices.value.pace * 1_000L; delay(if (t != null && (Mood.HEAVY in t.moods || Mood.LONG in t.moods || Mood.HOT in t.moods)) minOf(pace, 15_000) else pace) } }
    }

    private var said = ""
    fun say(text: String) { if (text != said) { said = text; getSystemService(NotificationManager::class.java).notify(NOTICE, notice(text)) } }
    /** Hours that it has been looking, and % of one core that it took. */
    fun spent(): Pair<Float, Float> { val h = SystemClock.elapsedRealtime() - began; return h / 3_600_000f to (Process.getElapsedCpuTime() - cost) * 100f / h.coerceAtLeast(1) }

    private fun notice(text: String): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Motor en vivo", NotificationManager.IMPORTANCE_MIN).apply { description = "El aviso que Android pide mientras el motor mira el teléfono"; setShowBadge(false) })
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notice).setContentTitle("LR Adaptativo").setContentText(text).setOngoing(true).setShowWhen(false)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).putExtra("page", "auto"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
    }

    companion object {
        private const val NOTICE = 1; private const val CHANNEL = "motor"
        fun set(c: Context, on: Boolean) { val i = Intent(c, LiveService::class.java); if (on) c.startForegroundService(i) else c.stopService(i) }
    }
}

/** After a restart, or after an update of LR: what the person left on is put on again. */
class Boot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val end = goAsync()
        CoroutineScope(Dispatchers.IO + App.get(c).calm).launch { try { App.get(c).machine.wake(i.action == Intent.ACTION_BOOT_COMPLETED) } finally { end.finish() } }
    }
}
