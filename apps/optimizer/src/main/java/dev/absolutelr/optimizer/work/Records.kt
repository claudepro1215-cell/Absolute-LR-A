package dev.absolutelr.optimizer.work

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import dev.absolutelr.adaptive.Census
import dev.absolutelr.adaptive.Exit
import dev.absolutelr.adaptive.Note
import dev.absolutelr.adaptive.Reloads
import dev.absolutelr.adaptive.Sample
import dev.absolutelr.adaptive.Usage
import dev.absolutelr.link.Link
import dev.absolutelr.optimizer.App
import dev.absolutelr.optimizer.phone.Apps
import dev.absolutelr.optimizer.phone.Life
import dev.absolutelr.optimizer.phone.Teller
import dev.absolutelr.optimizer.phone.Vitals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * One look at the phone each quarter of an hour, written down in one line. It is what makes it possible to say «before» and «after» with numbers. Android
 * decides the exact moment, together with the work of other apps, and with the phone asleep it waits: nothing of LR stays running for this.
 */
class Records(context: Context, private val keep: Keep, private val apps: Apps, private val life: Life, private val teller: Teller) {
    private val app = context.applicationContext
    private val vitals = Vitals(app)
    private val jobs = app.getSystemService(JobScheduler::class.java)

    fun schedule(on: Boolean) {
        val there = jobs.getPendingJob(JOB); val every = keep.choices.value.every * 60_000L
        if (!on) { if (there != null) jobs.cancel(JOB); keep.prefs.edit().remove("watching").apply(); return }
        if (!keep.prefs.contains("watching")) keep.prefs.edit().putLong("watching", System.currentTimeMillis()).apply()
        if (there?.intervalMillis != every) jobs.schedule(JobInfo.Builder(JOB, ComponentName(app, RecordJob::class.java)).setPeriodic(every).setPersisted(true).build())
    }

    @Synchronized
    fun take(): Sample {
        val cost = Process.getElapsedCpuTime()
        val now = System.currentTimeMillis(); val v = vitals.read(false); val last = keep.samples().lastOrNull()
        val from = last?.at?.takeIf { now - it in 30_000..6 * Life.HOUR }
        val lit: Int?; val hops: Int?
        if (from == null) { lit = null; hops = null } else {
            val day = life.events(from - 12 * Life.HOUR, now)?.let { Usage.day(it, from, now, apps.home()) }
            // half a day without turning it on nor off: it is as it is now
            lit = day?.let { d -> d.lit?.let { (it * 100 / (now - from)).toInt().coerceIn(0, 100) } ?: if (app.getSystemService(PowerManager::class.java).isInteractive) 100 else 0 }; hops = day?.hops
        }
        val s = Sample(
            now, SystemClock.elapsedRealtime(), (v.memory.available / 1024).toInt(), (v.memory.total / 1024).toInt(), (v.memory.free / 1024).toInt(), (v.memory.swapUsed / 1024).toInt(), v.level ?: 0, v.plugged, v.battery.chargeMah.value?.let { it * 1000L },
            v.celsius, v.thermal.level.value?.ordinal, (v.free / 1_048_576).toInt(), load(), lit, from?.let { f -> teller.ask("activity", "exit-info")?.let { Reloads(Exit.parse(it, ZoneId.systemDefault()), f).memory.size } }, hops, keep.choices.value.profile.orEmpty(),
        )
        keep.add(s)
        // the bridge is only there if the person started it: when it is, what each process takes is written down now and then, to see whether it only grows
        if (Link.usable && now - keep.prefs.getLong("marked", 0) > 40 * 60_000) Census.parse(Link.census())?.let { c -> keep.marks { it.add(c, now) }; keep.prefs.edit().putLong("marked", now).apply() }
        spend(Process.getElapsedCpuTime() - cost)
        return s
    }

    /** How busy the processor has been since the last one, from how long each core rested. */
    private fun load(): Int? {
        val (rest, _) = vitals.rest() ?: return null; val up = SystemClock.uptimeMillis(); val sum = rest.sum() / rest.size
        val p = keep.prefs; val wasUp = p.getLong("restUp", 0); val was = p.getLong("restSum", 0)
        p.edit().putLong("restUp", up).putLong("restSum", sum).apply()
        return if (wasUp == 0L || up - wasUp < 30_000 || sum <= was) null else (100 - (sum - was) / 10f / (up - wasUp)).roundToInt().coerceIn(0, 100)
    }

    // ------------------------------------------------------------ what it costs

    /** ms of processor. The middle of what the last ones took is what is shown. */
    private fun spend(ms: Long) { val l = keep.prefs.getString("spent", null).orEmpty().split(',').mapNotNull { it.toIntOrNull() }.takeLast(47) + ms.toInt(); keep.prefs.edit().putString("spent", l.joinToString(",")).apply() }
    val each: Float? get() = keep.prefs.getString("spent", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.isNotEmpty() }?.sorted()?.let { it[it.size / 2] }

    /** How many were made in the last day and how many there should have been: one for each stretch with the screen on, because asleep Android makes them wait. */
    fun turns(now: Long): Pair<Int, Int>? {
        val since = maxOf(keep.prefs.getLong("watching", 0).takeIf { it > 0 } ?: return null, now - 24 * Life.HOUR)
        val lit = life.day(24, apps.home(), now)?.lit?.coerceAtMost(now - since) ?: ((now - since) / 3)
        return keep.samples().count { it.at >= since } to (lit / (keep.choices.value.every * 60_000L)).toInt()
    }

    /** The last time that LR itself failed, in the words of Android, if it was in these days and with this version. */
    fun fault(now: Long): String? = try {
        val here = app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
        app.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(app.packageName, 0, 8).firstOrNull { it.timestamp > maxOf(here, now - 3 * 86_400_000L) && it.reason in setOf(ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR) }
            ?.let { (if (it.reason == ApplicationExitInfo.REASON_ANR) "No respondió" else "Se cerró") + (it.description?.let { d -> ": ${d.take(160)}" } ?: "") + "." }
    } catch (_: Exception) { null }

    companion object { private const val JOB = 21 }
}

/** What Android wakes up. It takes less than a second, and the process may go afterwards. */
class RecordJob : JobService() {
    private var going: Job? = null

    override fun onStartJob(p: JobParameters): Boolean {
        val m = App.get(this).machine
        going = CoroutineScope(Dispatchers.IO + App.get(this).calm).launch {
            try { m.quarter() } catch (e: Exception) { m.keep.note(Note.Kind.FAULT, "El registro falló: ${e.javaClass.simpleName} ${e.message.orEmpty()}") } finally { jobFinished(p, false) }
        }
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { going?.cancel(); return false }
}
