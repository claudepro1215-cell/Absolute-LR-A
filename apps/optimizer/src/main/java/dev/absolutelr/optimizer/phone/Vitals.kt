package dev.absolutelr.optimizer.phone

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.view.Display
import androidx.compose.runtime.Immutable
import dev.absolutelr.adaptive.CpuLoad
import dev.absolutelr.adaptive.CpuWay
import dev.absolutelr.adaptive.IdleMeter
import dev.absolutelr.adaptive.MemoryMap
import dev.absolutelr.adaptive.Room
import dev.absolutelr.adaptive.Speeds
import dev.absolutelr.adaptive.StatMeter
import dev.absolutelr.adaptive.room
import dev.absolutelr.link.Link
import dev.absolutelr.sysinfo.BatteryReader
import dev.absolutelr.sysinfo.BatterySnapshot
import dev.absolutelr.sysinfo.CpuCluster
import dev.absolutelr.sysinfo.CpuReader
import dev.absolutelr.sysinfo.GpuReader
import dev.absolutelr.sysinfo.ThermalReader
import dev.absolutelr.sysinfo.ThermalSnapshot
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/** Null is what this phone does not let be read. [way]: who told it. */
@Immutable class GpuNow(val mhz: Int?, val top: Int?, val busy: Int?)

/** The phone at one moment. */
@Immutable
class Vital(
    val at: Long, val memory: MemoryMap, val room: Room, /** kB from where this phone starts to close what waits */ val threshold: Long,
    val cpu: CpuLoad?, val clusters: List<CpuCluster>, val gpu: GpuNow?, val battery: BatterySnapshot, val thermal: ThermalSnapshot, /** bytes */ val free: Long, val size: Long, val hz: Int,
) {
    /** What goes in or out of the battery. The sign depends on the maker: which of the two it is, the cable tells. */
    val watts: Float? get() = battery.powerW.value?.let(::abs)?.takeIf { it > 0.02f }
    val celsius: Float? get() = battery.temperatureC.value?.takeIf { it > 0f }
    val level: Int? get() = battery.levelPercent.value
    val plugged: Boolean get() = battery.source.value.let { it != null && it != "Batería" }
}

/** Reads it. Cheap: some tens of small files and two questions to Android. Never from the main thread. */
class Vitals(context: Context) {
    private val app = context.applicationContext
    private val activity = app.getSystemService(ActivityManager::class.java)
    private val displays = app.getSystemService(DisplayManager::class.java)
    private val batteries = BatteryReader(app)
    private val heat = ThermalReader(app)
    private val cpus = CpuReader()
    private val gpus = GpuReader()
    private val stat = StatMeter()
    private val idle = IdleMeter()
    private var speeds: List<Speeds?> = emptyList()

    /** For each core, its states of rest: the file with the time and the one with the times. */
    private val rests: List<List<Pair<File, File>>> by lazy {
        (0 until Runtime.getRuntime().availableProcessors()).map { c -> File("/sys/devices/system/cpu/cpu$c/cpuidle").list().orEmpty().filter { it.startsWith("state") }.sorted().map { File("/sys/devices/system/cpu/cpu$c/cpuidle/$it/time") to File("/sys/devices/system/cpu/cpu$c/cpuidle/$it/usage") } }
            .takeIf { all -> all.isNotEmpty() && all.all { s -> s.isNotEmpty() && s.all { (t, n) -> number(t) != null && number(n) != null } } }.orEmpty()
    }

    /** [linked]: something of the bridge is already in sight, and it may be asked too. */
    @Synchronized
    fun read(linked: Boolean): Vital {
        val m = memory(); val info = ActivityManager.MemoryInfo().also { activity.getMemoryInfo(it) }
        val clusters = cpus.read().clusters.value.orEmpty().filter { (it.maxMhz ?: 0) > 0 }
        val disk = try { StatFs(Environment.getDataDirectory().path) } catch (_: Exception) { null }
        return Vital(
            System.currentTimeMillis(), m, room(m.available, m.total, info.threshold / 1024, info.lowMemory), info.threshold / 1024, cpu(linked, clusters), clusters, gpu(linked), batteries.read(), heat.read(),
            disk?.availableBytes ?: 0, disk?.totalBytes ?: 0, displays?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate?.roundToInt() ?: 0,
        )
    }

    fun memory(): MemoryMap = MemoryMap.parse(text("/proc/meminfo"))
    /** The middle one of three: one reading alone comes and goes by some MB. */
    fun available(): Long = List(3) { if (it > 0) Thread.sleep(120); memory().available }.sorted()[1]

    private fun cpu(linked: Boolean, clusters: List<CpuCluster>): CpuLoad? {
        if (linked && Link.usable) Link.file("/proc/stat")?.let { t -> stat.push(t)?.let { return it } }
        // near the highest speed that it is allowed right now
        fun fast(c: Int): Boolean = clusters.firstOrNull { c in it.cpus }?.let { g -> val now = g.curMhz; val top = g.maxMhz; now != null && top != null && now >= top * 0.75f } == true
        rest()?.let { (t, n) -> return idle.push(t, n, SystemClock.uptimeMillis() * 1000, ::fast) }
        val now = File("/sys/devices/system/cpu/cpufreq").list().orEmpty().filter { it.startsWith("policy") }.sorted().map { Speeds.parse(text("/sys/devices/system/cpu/cpufreq/$it/stats/time_in_state").orEmpty()) }
        val old = speeds; speeds = now
        val effort = if (old.size == now.size) now.zip(old).mapNotNull { (a, b) -> if (a == null || b == null) null else a.since(b)?.effort } else emptyList()
        return if (effort.isEmpty()) null else CpuLoad(CpuWay.SPEED, effort.average().toFloat() * 100, emptyList())
    }

    /** µs of rest of each core and how many times, since the phone started. Null: it does not let it be read. */
    fun rest(): Pair<LongArray, LongArray>? = if (rests.isEmpty()) null else LongArray(rests.size) { c -> rests[c].sumOf { number(it.first) ?: 0 } } to LongArray(rests.size) { c -> rests[c].sumOf { number(it.second) ?: 0 } }

    private fun gpu(linked: Boolean): GpuNow? {
        val own = gpus.read()
        fun far(f: String) = if (linked && Link.usable) Link.file("/sys/class/kgsl/kgsl-3d0/$f")?.trim() else null
        val mhz = own.curMhz.value ?: far("gpuclk")?.toLongOrNull()?.let { (it / 1_000_000).toInt() }
        val busy = own.busyPercent.value ?: far("gpu_busy_percentage")?.filter(Char::isDigit)?.toIntOrNull()
        val top = text("/sys/class/kgsl/kgsl-3d0/max_gpuclk")?.trim()?.toLongOrNull()?.let { (it / 1_000_000).toInt() } ?: far("max_gpuclk")?.toLongOrNull()?.let { (it / 1_000_000).toInt() }
        return if (mhz == null && busy == null) null else GpuNow(mhz, top, busy)
    }

    /** How long each group of cores has been at each speed since the phone started. */
    fun history(): List<Speeds?> = File("/sys/devices/system/cpu/cpufreq").list().orEmpty().filter { it.startsWith("policy") }.sortedBy { it.removePrefix("policy").toIntOrNull() ?: 0 }.map { Speeds.parse(text("/sys/devices/system/cpu/cpufreq/$it/stats/time_in_state").orEmpty()) }

    private fun text(path: String): String? = try { File(path).readText() } catch (_: Exception) { null }
    private fun number(f: File): Long? = try { f.readText().trim().toLongOrNull() } catch (_: Exception) { null }
}
