package dev.absolutelr.system.phone

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.Immutable
import dev.absolutelr.system.link.Link
import dev.absolutelr.system.link.LinkService
import dev.absolutelr.system.link.Order
import dev.absolutelr.system.link.Orders
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

/** By where a mode was changed. */
enum class Way(val title: String) {
    PROVIDER("la función interna de Xiaomi (root)"),
    BUTTON("el botón original de HyperOS"),
    KEY("el estado propio de HyperOS"),
    ANDROID("el ahorro de Android"),
}

/** How a change ended, measured. [reacted]: HyperOS did its part by itself, which is what tells a real change from a written number. */
@Immutable
data class Outcome(
    val want: Boolean, val done: Boolean, val way: Way?, val ms: Int, val denied: Boolean = false, val reacted: Boolean = false,
    val before: List<Int> = emptyList(), val after: List<Int> = emptyList(),
)

/**
 * The battery modes of the phone. On HyperOS they are the ones of Xiaomi: what its own panel shows is what is read and what is
 * changed, so both always agree. Android keeps a saver of its own that HyperOS does not look at; turning on only that one is what
 * version 0.1 did, and why its button seemed to work and did not.
 *
 * Nothing here touches frequencies or temperatures. The limits of the processor are read, never written, to be able to say
 * whether the mode really changed something.
 */
class Modes(private val c: Context, private val memory: SharedPreferences) {
    private val power = c.getSystemService(PowerManager::class.java)
    private val r get() = c.contentResolver

    /** Null: nobody ever wrote it on this phone. */
    private fun key(name: String): Int? = try { Settings.System.getString(r, name)?.toIntOrNull() } catch (_: Exception) { null }

    /** The phone has the power centre of Xiaomi. */
    val native: Boolean by lazy {
        key(SAVE) != null || try { c.packageManager.resolveContentProvider(CENTRE, 0) != null } catch (_: Exception) { false } ||
            (Build.MANUFACTURER.equals("Xiaomi", true) && try { c.packageManager.getPackageInfo(SECURITY, 0); true } catch (_: Exception) { false })
    }

    val saver: Boolean get() = if (!native) power.isPowerSaveMode else when (key(SAVE)) { null -> power.isPowerSaveMode && !extreme; else -> key(SAVE) == 1 && !extreme }
    val performance: Boolean get() = key(FAST) == 1
    /** Another thing: the one that leaves the phone with a handful of apps. It is shown, and never changed from here. */
    val extreme: Boolean get() = key(EXTREME) == 1

    /** What to watch to know that somebody else changed it. */
    val watched: List<Uri> get() = listOf(SAVE, FAST, EXTREME, BALANCED).map(Settings.System::getUriFor) + Settings.Global.getUriFor("low_power")

    private val _last = mutableMapOf<String, Outcome>()
    /** The last change of each mode, for the report. */
    val last: Map<String, Outcome> get() = _last

    // ------------------------------------------------------------ changing

    private suspend fun until(limitMs: Int, done: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + limitMs
        while (!done()) { if (SystemClock.uptimeMillis() >= end) return false; delay(60) }
        return true
    }

    private suspend fun ask(o: Order, want: Boolean) = Link.call(o.of(want).first())

    suspend fun saver(want: Boolean): Outcome {
        val t = SystemClock.uptimeMillis()
        var denied = false
        var way: Way? = null
        var reacted = false
        if (!native) {
            denied = ask(Orders.SAVER, want) == LinkService.DENIED
            if (until(3000) { power.isPowerSaveMode == want }) way = Way.ANDROID
        } else {
            for ((w, o) in buildList { if (Link.root) add(Way.PROVIDER to Orders.MI_ROOT_SAVER); add(Way.KEY to Orders.MI_SAVER) }) {
                if (ask(o, want) == LinkService.DENIED) denied = true
                if (until(1500) { saver == want }) { way = w; break }
            }
            if (way != null) {
                // HyperOS takes Android's saver with it. If it does not, the other half is changed too, and never one without the other
                reacted = until(1200) { power.isPowerSaveMode == want }
                if (!reacted) { ask(Orders.SAVER, want); until(800) { power.isPowerSaveMode == want } }
                if (want && performance) { delay(300); if (performance) ask(Orders.MI_PERFORMANCE, false) }
                // still there a moment later: some conditions make HyperOS go back
                delay(400)
            }
        }
        return Outcome(want, way != null && saver == want, way, (SystemClock.uptimeMillis() - t).toInt(), denied, reacted).also { _last["saver"] = it }
    }

    /** The original button is among the ones that the person has in the panel of HyperOS: only those can be touched from outside. */
    private fun buttonThere() = try { "PerformanceModeTileService" in Settings.Secure.getString(r, "sysui_qs_tiles").orEmpty() } catch (_: Exception) { false }

    suspend fun performance(want: Boolean): Outcome {
        if (want && saver) saver(false) // one excludes the other, also in the panel of Xiaomi
        val t = SystemClock.uptimeMillis()
        val before = limits()
        val balanced = key(BALANCED)
        var denied = false
        var way: Way? = null
        val ways = buildList {
            if (Link.root) add(Way.PROVIDER to Orders.MI_ROOT_PERFORMANCE)
            if (buttonThere() && !memory.getBoolean(DEAF, false)) add(Way.BUTTON to Orders.MI_BUTTON)
            add(Way.KEY to Orders.MI_PERFORMANCE)
        }
        for ((w, o) in ways) {
            if (performance == want) break
            if (ask(o, want) == LinkService.DENIED) denied = true
            // the button may have to start the app of Xiaomi first: changing it by another way in the meantime would undo it
            if (until(if (w == Way.BUTTON) 2600 else 1500) { performance == want }) { way = w; break }
            if (w == Way.BUTTON) memory.edit().putBoolean(DEAF, true).apply()
        }
        if (way != null) {
            delay(500)
            // the three modes exclude each other; if HyperOS did not move the third one, it stays as its own panel leaves it
            if (way == Way.KEY && balanced != null && performance == want && key(BALANCED) == balanced && balanced == (if (want) 1 else 0)) ask(Orders.MI_BALANCED, !want)
            if (performance == want) until(1200) { limits() != before }
        }
        val after = limits()
        return Outcome(want, way != null && performance == want, way, (SystemClock.uptimeMillis() - t).toInt(), denied, before.isNotEmpty() && after != before, before, after).also { _last["performance"] = it }
    }

    /** Version 0.1 could leave Android's saver on with the one of HyperOS off. Once, and only in that case. True if there was something to put right. */
    suspend fun tidy(): Boolean {
        if (!native || !Link.usable || memory.getBoolean(TIDY, false)) return false
        val left = key(SAVE) == 0 && !extreme && power.isPowerSaveMode
        if (left) { ask(Orders.SAVER, false); until(1500) { !power.isPowerSaveMode } }
        memory.edit().putBoolean(TIDY, true).apply()
        return left
    }

    // ------------------------------------------------------------ the screens of Xiaomi

    /** Where the person can do it by hand, the most precise first. */
    val screens: List<Intent> get() = listOf(
        Intent("com.miui.securitycenter.action.POWER_SETTINGS").setPackage(SECURITY),
        Intent().setComponent(ComponentName(SECURITY, "com.miui.powercenter.PowerMainActivity")),
        Intent("com.miui.powercenter.POWER_SAVE").setPackage(SECURITY),
    )

    companion object {
        const val SECURITY = "com.miui.securitycenter"
        private const val CENTRE = "com.miui.powercenter.powersaver"
        private const val SAVE = "POWER_SAVE_MODE_OPEN"
        private const val FAST = "POWER_PERFORMANCE_MODE_OPEN"
        private const val BALANCED = "POWER_BALANCED_MODE_OPEN"
        private const val EXTREME = "POWER_SUPERSAVE_MODE_OPEN"
        private const val TIDY = "modes.tidy"
        private const val DEAF = "modes.deaf"
        const val NEWS = "miui.intent.action.POWER_SAVE_MODE_CHANGED"

        /** The highest frequency that the system allows now to each group of cores, in MHz. Only read. Empty if Android does not show it. */
        fun limits(): List<Int> = try {
            File("/sys/devices/system/cpu/cpufreq").listFiles { f -> f.name.startsWith("policy") }.orEmpty().sortedBy { it.name.removePrefix("policy").toIntOrNull() ?: 0 }
                .mapNotNull { try { File(it, "scaling_max_freq").readText().trim().toInt() / 1000 } catch (_: Exception) { null } }
        } catch (_: Exception) { emptyList() }

        fun ghz(all: List<Int>) = if (all.isEmpty()) "no visible" else all.joinToString(" · ") { String.format(Locale("es", "AR"), "%.2f", it / 1000f) } + " GHz"
    }
}
