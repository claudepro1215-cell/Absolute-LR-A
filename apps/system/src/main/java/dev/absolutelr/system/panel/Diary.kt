package dev.absolutelr.system.panel

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What has to outlive the process to know why the service ended: when it connected, whether it was let go of in order, and the last
 * fault of this app. The rest is written down by Android ([ApplicationExitInfo]); this only reads it. It watches nothing and never
 * wakes anything up: it is written when the service connects or disconnects, and read when somebody looks.
 */
class Diary(private val c: Context, private val p: SharedPreferences) {
    private val am = c.getSystemService(ActivityManager::class.java)

    /** Android keeps this mark next to the end of the process: it tells whether the service was connected at that moment. */
    private fun mark(connected: Boolean) { try { am.setProcessStateSummary((if (connected) ON else NO).toByteArray()) } catch (_: Exception) { } }

    fun begin() = mark(false)

    fun connected() {
        mark(true)
        p.edit().putLong("connected", System.currentTimeMillis()).remove("ended").remove("by_hand").apply()
    }

    /** Let go of in order. [byHand]: the permission is no longer given. */
    fun ended(byHand: Boolean) {
        mark(false)
        p.edit().putLong("ended", System.currentTimeMillis()).putBoolean("by_hand", byHand).apply()
    }

    /** A fault of this app, whether it closed it or not. [now]: the process is about to end, it cannot wait. */
    fun fault(where: String, e: Throwable, now: Boolean = false) {
        val at = generateSequence(e) { it.cause }.take(8).last().let { r -> "$r" + r.stackTrace.let { all -> all.take(1) + all.drop(1).take(60).filter { "absolutelr" in it.className }.take(3) }.joinToString("") { "\n  $it" } }
        val w = p.edit().putString("fault", "${date(System.currentTimeMillis())} · $where\n${at.take(700)}")
        if (now) w.commit() else w.apply()
    }

    val fault: String? get() = p.getString("fault", null)
    val since: Long get() = p.getLong("connected", 0)

    // ------------------------------------------------------------ what Android wrote down (never from the main thread)

    fun exits(max: Int = 12): List<Exit> = try {
        am.getHistoricalProcessExitReasons(c.packageName, 0, max).filter { it.processName == c.packageName }.map { x ->
            val said = x.description.orEmpty()
            Exit(x.timestamp, Cause.of(x.reason, said), x.reason, said, x.processStateSummary?.let { String(it) == ON }, if (x.reason == ApplicationExitInfo.REASON_ANR) stuckAt(x) else null)
        }.sortedByDescending { it.at }
    } catch (_: Exception) { emptyList() }

    /** Where the main thread was when the app stopped answering. */
    private fun stuckAt(x: ApplicationExitInfo): String? = try {
        x.traceInputStream?.bufferedReader()?.useLines { all -> all.take(4000).dropWhile { !it.startsWith("\"main\"") }.drop(1).takeWhile { it.isNotBlank() }.map { it.trim() }.filter { it.startsWith("at ") }.take(6).joinToString("\n  ") }?.ifEmpty { null }
    } catch (_: Exception) { null }

    fun ending(): Ending = Ending.of(since, p.getLong("ended", 0), p.getBoolean("by_hand", false), exits(4).firstOrNull(), System.currentTimeMillis() - SystemClock.elapsedRealtime(), PanelService.running.value)

    // ------------------------------------------------------------ the card in the recent apps

    /**
     * The type of the service should be enough for HyperOS to spare it when its card is taken away. If in this phone it is not (it is
     * known because it happened, with the service connected and this version), the app stops leaving a card behind.
     */
    val cardless: Boolean get() = p.getBoolean("cardless", false)

    fun learn() { if (!cardless && exits().any { it.connected == true && it.cause.recents }) p.edit().putBoolean("cardless", true).apply() }

    companion object {
        private const val ON = "connected"
        private const val NO = "-"
        fun date(at: Long): String = SimpleDateFormat("d/M HH:mm", Locale.ROOT).format(Date(at))
    }
}
