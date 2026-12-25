package dev.absolutelr.mc.engine

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import dev.absolutelr.mc.core.FrameFile
import dev.absolutelr.mc.core.Sample
import dev.absolutelr.mc.core.SessionMeta
import dev.absolutelr.mc.core.SessionReport
import dev.absolutelr.mc.core.LenientJson
import dev.absolutelr.mc.core.writeAtomically
import java.io.File

/**
 * Measures the session from inside the game's process, once per second and at the lowest priority. A reading the phone
 * refuses is stored as absent, never as zero.
 */
class PerfRecorder(private val context: Context, private val dir: File, @Volatile var meta: SessionMeta) {
    private val framesFile = File(dir, "frames.bin")
    private val samplesFile = File(dir, "samples.jsonl")
    private val buffer = LongArray(8192)
    private val lost = LongArray(1)
    private val processStart = if (Build.VERSION.SDK_INT >= 24) Process.getStartElapsedRealtime() else SystemClock.elapsedRealtime()
    private val ticksPerSecond = Os.sysconf(OsConstants._SC_CLK_TCK).toDouble()
    @Volatile private var running = true
    private var firstFrameSeen = false
    private val thread = Thread(::loop, "lr-perf").apply { isDaemon = true }

    fun start() {
        dir.mkdirs()
        saveMeta()
        thread.start()
    }

    /** Remembers when something happened, counted from the birth of the process. Only the first time counts. */
    @Synchronized
    fun milestone(name: String) = milestoneAt(name, SystemClock.elapsedRealtime() - processStart)

    @Synchronized
    private fun milestoneAt(name: String, ms: Long) {
        if (name in meta.milestones) return
        meta = meta.copy(milestones = meta.milestones + (name to ms))
        saveMeta()
    }

    @Synchronized
    fun graphics(text: String) {
        meta = meta.copy(graphics = text)
        saveMeta()
    }

    @Synchronized
    fun touch(stats: dev.absolutelr.mc.core.controls.TouchStats?, profile: String) {
        meta = meta.copy(touch = stats, controls = profile)
        saveMeta()
    }

    @Synchronized
    fun shaderProblem(text: String?) {
        meta = meta.copy(shaderProblem = text)
        saveMeta()
    }

    @Synchronized
    fun finish(code: Int) {
        running = false
        drainFrames()
        meta = meta.copy(exitCode = code, endedAt = System.currentTimeMillis())
        saveMeta()
    }

    private fun saveMeta() = writeAtomically(File(dir, "meta.json"), LenientJson.encodeToString(SessionMeta.serializer(), meta))

    private fun loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        var tick = 0
        var lastCpu = 0L
        var lastThreads = emptyMap<Int, Long>()
        var lastAt = SystemClock.elapsedRealtime()
        while (running) {
            Thread.sleep(1000)
            if (!running) break
            drainFrames()
            val now = SystemClock.elapsedRealtime()
            val seconds = (now - lastAt) / 1000.0
            val cpu = cpuTicks(File("/proc/self/stat"))
            val threads = File("/proc/self/task").list().orEmpty().mapNotNull { it.toIntOrNull() }.associateWith { cpuTicks(File("/proc/self/task/$it/stat")) ?: 0 }
            val busiest = threads.maxByOrNull { (id, t) -> t - (lastThreads[id] ?: t) }
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val power = context.getSystemService(PowerManager::class.java)
            val sample = Sample(
                atMs = now - processStart,
                // Reading the memory walks every mapping of the process: every five seconds is enough and hardly costs.
                memoryMb = if (tick % 5 == 0) Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024 else null,
                cpuPercent = if (cpu != null && lastCpu > 0) (cpu - lastCpu) / ticksPerSecond / seconds * 100 else null,
                busiestThread = busiest?.key?.let { read("/proc/self/task/$it/comm") },
                busiestThreadPercent = busiest?.let { (id, t) -> lastThreads[id]?.let { (t - it) / ticksPerSecond / seconds * 100 } },
                batteryC = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it > Int.MIN_VALUE }?.div(10.0),
                thermalStatus = if (Build.VERSION.SDK_INT >= 29) power.currentThermalStatus else null,
                thermalHeadroom = if (Build.VERSION.SDK_INT >= 30 && tick % 10 == 0) power.getThermalHeadroom(0).toDouble().takeIf { !it.isNaN() } else null,
                bigCoreMhz = read("/sys/devices/system/cpu/cpu${Runtime.getRuntime().availableProcessors() - 1}/cpufreq/scaling_cur_freq")?.toIntOrNull()?.div(1000)?.takeIf { it > 0 },
                gpuMhz = read("/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq")?.toLongOrNull()?.div(1_000_000)?.toInt()?.takeIf { it > 0 },
                gpuBusyPercent = read("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")?.substringBefore(' ')?.toIntOrNull(),
                batteryMa = context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).takeIf { it != Int.MIN_VALUE && it != 0 }?.div(1000),
            )
            samplesFile.appendText(SessionReport.compactJson.encodeToString(Sample.serializer(), sample) + "\n")
            if (cpu != null) lastCpu = cpu
            lastThreads = threads
            lastAt = now
            tick++
        }
    }

    @Synchronized
    private fun drainFrames() {
        while (true) {
            val n = try { FrameTrace.drain(buffer, lost) } catch (e: UnsatisfiedLinkError) { return }
            if (n == 0) return
            if (!firstFrameSeen) {
                firstFrameSeen = true
                milestoneAt("firstFrame", buffer[0] / 1_000_000 - (processStart - (SystemClock.elapsedRealtime() - System.nanoTime() / 1_000_000)))
            }
            framesFile.appendBytes(FrameFile.encode(buffer, n))
            if (n < buffer.size) return
        }
    }

    /** User plus kernel time of a process or thread. The name can have spaces, so counting starts after its bracket. */
    private fun cpuTicks(stat: File): Long? = try {
        val f = stat.readText().substringAfterLast(')').trim().split(' ')
        f[11].toLong() + f[12].toLong()
    } catch (e: Exception) {
        null
    }

    private fun read(path: String): String? = try { File(path).readText().trim() } catch (e: Exception) { null }
}
