package dev.absolutelr.camera.diag

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
import dev.absolutelr.camera.capture.Samples
import dev.absolutelr.camera.process.FusionNative

/** Everything the app measures about itself. Real clocks on this phone; what was not measured stays empty. */
object Perf {
    /** ms from the start of the process to the first frame of the viewfinder. Null if the app was already running. */
    @Volatile var coldStartMs: Long? = null
    /** ms from asking for the camera to its first frame. */
    val openMs = Samples()
    /** ms to reach a mode that needs another camera session (video, portrait, the other camera). The photo modes share one, so there is nothing to time. */
    val switchMs = Samples()
    /** Middle of the exposure minus the touch, ms (negative: the photo is from before the touch). */
    val lagMs = Samples()
    /** Touch → camera free for the next photo. */
    val shotMs = Samples()
    val developMs = Samples()
    @Volatile private var processStart = Process.getStartElapsedRealtime()

    fun firstFrame() { if (processStart != 0L) { coldStartMs = SystemClock.elapsedRealtime() - processStart; processStart = 0L } }
    /** The process existed before the user opened the app (service, recovery): the number would mean nothing. */
    fun notACold() { processStart = 0L }
}

/** Frames of the interface itself (not of the camera), from the display's clock. */
class UiClock : Choreographer.FrameCallback {
    private var last = 0L
    private val v = LongArray(240)
    private var n = 0
    private var running = false

    fun start() { if (!running) { running = true; last = 0; n = 0; Choreographer.getInstance().postFrameCallback(this) } }
    fun stop() { running = false }
    override fun doFrame(t: Long) {
        if (!running) return
        if (last != 0L) { v[n % v.size] = t - last; n++ }
        last = t
        Choreographer.getInstance().postFrameCallback(this)
    }

    /** (frames per second, share of frames that took more than one and a half periods). */
    fun report(): Pair<Float, Float>? {
        val k = minOf(n, v.size)
        if (k < 20) return null
        val d = v.copyOf(k).also { it.sort() }
        val period = d[k / 2]
        return (1e9f / period) to 100f * d.count { it > period * 3 / 2 } / k
    }
}

/** Memory, processor and temperature at this moment. */
class Health(private val context: Context) {
    private var lastCpu = 0L
    private var lastAt = 0L

    data class Now(val pssMb: Int, val nativeMb: Int, val availableMb: Long, val cpuPct: Float?, val batteryC: Float?, val thermal: Int, val headroom: Float?, val currentMa: Int?, val batteryPct: Int?, val chargeMah: Float? = null) {
        val thermalLabel: String
            get() = when (thermal) {
                PowerManager.THERMAL_STATUS_NONE -> "normal"; PowerManager.THERMAL_STATUS_LIGHT -> "tibio"; PowerManager.THERMAL_STATUS_MODERATE -> "caliente"
                PowerManager.THERMAL_STATUS_SEVERE -> "muy caliente"; PowerManager.THERMAL_STATUS_CRITICAL -> "crítico"; else -> "emergencia"
            }
    }

    /** [heavy]: also the total memory of the process (takes some ms). */
    fun read(heavy: Boolean): Now {
        val power = context.getSystemService(PowerManager::class.java)
        val info = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val bat: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val cpu = runCatching { FusionNative.cpuMs() }.getOrDefault(0L)
        val at = SystemClock.elapsedRealtime()
        val pct = if (lastAt != 0L && at - lastAt > 200) 100f * (cpu - lastCpu) / (at - lastAt) else null
        lastCpu = cpu
        lastAt = at
        val mem = if (heavy) Debug.MemoryInfo().also { Debug.getMemoryInfo(it) } else null
        val bm = context.getSystemService(BatteryManager::class.java)
        val ma = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).takeIf { it != Int.MIN_VALUE && it != 0 }?.let { if (kotlin.math.abs(it) > 20_000) it / 1000 else it }
        return Now(
            pssMb = (mem?.totalPss ?: 0) / 1024, nativeMb = (Debug.getNativeHeapAllocatedSize() shr 20).toInt(), availableMb = info.availMem shr 20, cpuPct = pct,
            batteryC = bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it > 0 }?.div(10f), thermal = power.currentThermalStatus,
            headroom = power.getThermalHeadroom(10).takeIf { !it.isNaN() && it > 0f }, currentMa = ma, batteryPct = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)?.takeIf { it >= 0 },
            chargeMah = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).takeIf { it > 0 }?.div(1000f),
        )
    }
}
