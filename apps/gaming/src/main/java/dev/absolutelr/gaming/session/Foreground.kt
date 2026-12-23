package dev.absolutelr.gaming.session

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context

/** Which app is in front, from Android's usage record. Needs the "usage access" permission; without it, null. */
class Foreground(context: Context) {
    private val usage = context.getSystemService(UsageStatsManager::class.java)
    private var since = System.currentTimeMillis() - 60_000
    private var last: String? = null

    fun now(): String? {
        val end = System.currentTimeMillis()
        val events = try { usage.queryEvents(since, end) } catch (_: Exception) { null } ?: return last
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) last = e.packageName
        }
        // the record arrives with some delay: look back a little every time
        since = end - 5_000
        return last
    }
}
