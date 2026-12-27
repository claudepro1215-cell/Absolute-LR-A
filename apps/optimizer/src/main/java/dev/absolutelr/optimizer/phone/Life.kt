package dev.absolutelr.optimizer.phone

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Process
import android.os.storage.StorageManager
import androidx.compose.runtime.Immutable
import dev.absolutelr.adaptive.Day
import dev.absolutelr.adaptive.Trail
import dev.absolutelr.adaptive.Usage

/** Bytes. [behind]: while the app was not in sight. */
@Immutable class Traffic(val front: Long, val behind: Long) { val all: Long get() = front + behind }
/** Bytes that an app takes: itself, what it keeps, and what it could make again. */
@Immutable class Size(val pkg: String, val code: Long, val data: Long, val cache: Long) { val all: Long get() = code + data }

/** How the phone is used, with the access to usage data. Without it, everything here is null. */
class Life(context: Context, private val allowed: () -> Boolean) {
    private val app = context.applicationContext
    private val usage = app.getSystemService(UsageStatsManager::class.java)
    private val net = app.getSystemService(NetworkStatsManager::class.java)
    private val stores = app.getSystemService(StorageStatsManager::class.java)
    private val kinds = setOf(Usage.RESUMED, Usage.PAUSED, Usage.LIT, Usage.DARK, Usage.WORKS, Usage.RESTS, Usage.STOPPED, Usage.OFF, Usage.ON)

    fun events(from: Long, to: Long): List<Trail>? {
        if (!allowed()) return null
        return try {
            val all = usage.queryEvents(from, to) ?: return null
            val out = ArrayList<Trail>(); val e = UsageEvents.Event()
            while (all.getNextEvent(e)) if (e.eventType in kinds) out += Trail(e.eventType, e.packageName ?: continue, e.className.orEmpty(), e.timeStamp)
            out
        } catch (_: Exception) { null }
    }

    /** The last [hours]. It looks one day further back, to know what was already going on. */
    fun day(hours: Int, home: Set<String>, now: Long = System.currentTimeMillis()): Day? = events(now - (hours + 24) * HOUR, now)?.let { Usage.day(it, now - hours * HOUR, now, home) }

    /** Since when Android remembers, going back two months at most, and when each app was last in sight. 0: never in that time. */
    fun seen(now: Long = System.currentTimeMillis()): Pair<Long, Map<String, Long>>? = if (!allowed()) null else try {
        val all = usage.queryAndAggregateUsageStats(now - 60 * 24 * HOUR, now)
        all.values.minOfOrNull { it.firstTimeStamp }?.let { since -> since to all.mapValues { (_, s) -> maxOf(s.lastTimeVisible, s.lastTimeUsed).takeIf { it >= since } ?: 0L } }
    } catch (_: Exception) { null }

    /** What went through the net in the last [hours], by number of app. */
    fun traffic(hours: Int, now: Long = System.currentTimeMillis()): Map<Int, Traffic>? {
        if (!allowed()) return null
        val out = HashMap<Int, LongArray>()
        @Suppress("DEPRECATION") // it is the only one that this service takes
        for (type in intArrayOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) try {
            net.querySummary(type, null, now - hours * HOUR, now)?.use { s ->
                val b = NetworkStats.Bucket()
                while (s.hasNextBucket()) { s.getNextBucket(b); if (b.uid >= 0) out.getOrPut(b.uid) { LongArray(2) }[if (b.state == NetworkStats.Bucket.STATE_FOREGROUND) 0 else 1] += b.rxBytes + b.txBytes }
            }
        } catch (_: Exception) { }
        return out.mapValues { Traffic(it.value[0], it.value[1]) }
    }

    /** A few seconds with all of the apps. [tell]: what there is so far, now and then. */
    fun sizes(pkgs: Collection<String>, going: () -> Boolean, tell: (List<Size>) -> Unit): List<Size>? {
        if (!allowed()) return null
        val out = ArrayList<Size>(pkgs.size); var last = System.currentTimeMillis()
        for (p in pkgs) {
            if (!going()) return null
            try { stores.queryStatsForPackage(StorageManager.UUID_DEFAULT, p, Process.myUserHandle()).let { out += Size(p, it.appBytes, it.dataBytes, it.cacheBytes) } } catch (_: Exception) { }
            val now = System.currentTimeMillis(); if (now - last > 400) { last = now; tell(out.sortedByDescending { it.all }) }
        }
        return out.sortedByDescending { it.all }
    }
    fun size(pkg: String): Size? = if (!allowed()) null else try { stores.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, Process.myUserHandle()).let { Size(pkg, it.appBytes, it.dataBytes, it.cacheBytes) } } catch (_: Exception) { null }

    companion object { const val HOUR = 3_600_000L }
}
