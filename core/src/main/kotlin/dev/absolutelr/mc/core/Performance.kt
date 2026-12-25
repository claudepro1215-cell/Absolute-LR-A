package dev.absolutelr.mc.core

import kotlinx.serialization.Serializable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * Statistics of a run of frames, from the time between one frame and the next.
 *
 * Lows are the average FPS of the slowest 1% and 0.1% of the frames, which is how most benchmark tools define them.
 */
@Serializable
data class FrameStats(
    val frames: Int,
    val seconds: Double,
    val averageFps: Double,
    val low1Fps: Double,
    val low01Fps: Double,
    val medianMs: Double,
    val p95Ms: Double,
    val p99Ms: Double,
    val worstMs: Double,
    /** Frames that took more than twice the median of their second and at least 8 ms more than it: a visible hitch. */
    val stutters: Int,
    /** Average change between consecutive frames. Two runs with the same FPS can differ here, and it is what "smooth" means. */
    val jitterMs: Double,
) {
    companion object {
        /** null when there are too few frames for the numbers to mean anything. */
        fun of(timestampsNs: LongArray): FrameStats? {
            if (timestampsNs.size < 120) return null
            val ms = DoubleArray(timestampsNs.size - 1) { (timestampsNs[it + 1] - timestampsNs[it]) / 1e6 }
            val sorted = ms.sortedArray()
            val seconds = ms.sum() / 1000
            fun low(share: Double): Double {
                val n = ceil(sorted.size * share).toInt().coerceAtLeast(1)
                var sum = 0.0
                for (i in sorted.size - n until sorted.size) sum += sorted[i]
                return 1000 * n / sum
            }
            var jitter = 0.0
            for (i in 1 until ms.size) jitter += abs(ms[i] - ms[i - 1])
            return FrameStats(
                timestampsNs.size, seconds, ms.size / seconds, low(0.01), low(0.001),
                percentile(sorted, 0.5), percentile(sorted, 0.95), percentile(sorted, 0.99), sorted.last(),
                stutters(ms), jitter / (ms.size - 1),
            )
        }

        fun percentile(sorted: DoubleArray, p: Double): Double = sorted[(ceil(sorted.size * p).toInt() - 1).coerceIn(sorted.indices)]

        private fun stutters(ms: DoubleArray): Int {
            var count = 0
            var start = 0
            while (start < ms.size) {
                var end = start
                var sum = 0.0
                while (end < ms.size && sum < 1000) sum += ms[end++]
                val median = percentile(ms.copyOfRange(start, end).apply { sort() }, 0.5)
                for (i in start until end) if (ms[i] > 2 * median && ms[i] - median > 8) count++
                start = end
            }
            return count
        }
    }
}

/** frames.bin: little-endian int64 nanoseconds, one per presented frame. */
object FrameFile {
    fun read(file: File): LongArray {
        if (!file.isFile) return LongArray(0)
        val bytes = file.readBytes()
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer()
        return LongArray(bytes.size / 8) { buffer.get() }
    }

    fun encode(timestamps: LongArray, count: Int = timestamps.size): ByteArray {
        val b = ByteBuffer.allocate(count * 8).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) b.putLong(timestamps[i])
        return b.array()
    }
}

@Serializable
data class GcStats(val pauses: Int, val totalMs: Double, val worstMs: Double, val fullCollections: Int)

object GcLog {
    // [12.345s][info][gc] GC(7) Pause Young (Normal) (G1 Evacuation Pause) 240M->96M(512M) 4.812ms
    private val unified = Regex("""GC\(\d+\) .*?(Pause \w+).*?(\d+[.,]\d+)ms\s*$""")

    // 1.234: [GC (Allocation Failure) [PSYoungGen: …], 0.0312 secs]
    private val java8 = Regex("""\[(Full GC|GC)\b.*?([\d.]+) secs\]""")

    fun parse(lines: Sequence<String>): GcStats {
        var n = 0; var total = 0.0; var worst = 0.0; var full = 0
        fun add(ms: Double, isFull: Boolean) { n++; total += ms; if (ms > worst) worst = ms; if (isFull) full++ }
        for (line in lines) {
            val u = unified.find(line)
            if (u != null) {
                add(u.groupValues[2].replace(',', '.').toDouble(), u.groupValues[1] == "Pause Full")
                continue
            }
            java8.find(line)?.let { add(it.groupValues[2].toDouble() * 1000, it.groupValues[1] == "Full GC") }
        }
        return GcStats(n, total, worst, full)
    }

    fun read(file: File): GcStats? = if (file.isFile) file.useLines { parse(it) } else null
}

/** One row per second. null means the phone does not let an app read it, and it is shown as such. */
@Serializable
data class Sample(
    val atMs: Long,
    val memoryMb: Int? = null,
    val cpuPercent: Double? = null,
    val busiestThread: String? = null,
    val busiestThreadPercent: Double? = null,
    val batteryC: Double? = null,
    val thermalStatus: Int? = null,
    /** 1.0 is the point where Android starts to cut performance. */
    val thermalHeadroom: Double? = null,
    val bigCoreMhz: Int? = null,
    val gpuMhz: Int? = null,
    val gpuBusyPercent: Int? = null,
    val batteryMa: Int? = null,
)

@Serializable
data class SessionMeta(
    val id: String,
    val startedAt: Long,
    val instance: Instance,
    val renderer: Renderer,
    val java: Int,
    val heapMb: Int,
    val width: Int,
    val height: Int,
    val device: String,
    val android: String,
    val app: String,
    val demo: Boolean,
    val packs: List<String> = emptyList(),
    /** What the game said it draws with, which is not always what was asked: without the features it needs, Vulkan falls back to OpenGL. */
    val graphics: String? = null,
    /** Why Iris turned the pack off, in its own words. A session like this did not run with shaders, whatever was chosen. */
    val shaderProblem: String? = null,
    /** From the panel's report of a touch to the moment it was handed to the game. Null = nobody touched the screen. */
    val touch: dev.absolutelr.mc.core.controls.TouchStats? = null,
    /** Which controls were in use. */
    val controls: String? = null,
    /** Milliseconds since the start of the process for each thing that happened: jvm, firstFrame, resourcesLoaded… */
    val milestones: Map<String, Long> = emptyMap(),
    val exitCode: Int? = null,
    val endedAt: Long? = null,
)

@Serializable
data class SessionReport(
    val meta: SessionMeta,
    val frames: FrameStats?,
    val gc: GcStats?,
    val peakMemoryMb: Int?,
    val averageCpuPercent: Double?,
    val startBatteryC: Double?,
    val endBatteryC: Double?,
    val worstThermalStatus: Int?,
    /** FPS of the last minute against the first: under 0.9 the phone is losing speed as it heats up. */
    val sustained: Double?,
    val samples: Int,
    /** Frames left out because the game was still loading. */
    val skippedSeconds: Int,
) {
    companion object {
        /** Loading and generating the world is measured apart (milestones); mixing it in would hide the play. */
        const val WARMUP_SECONDS = 20

        fun build(dir: File): SessionReport? {
            val metaFile = File(dir, "meta.json").takeIf { it.isFile } ?: return null
            val meta = try { LenientJson.decodeFromString(SessionMeta.serializer(), metaFile.readText()) } catch (e: Exception) { return null }
            val samples = File(dir, "samples.jsonl").takeIf { it.isFile }?.useLines { lines ->
                lines.mapNotNull { runCatching { compactJson.decodeFromString(Sample.serializer(), it) }.getOrNull() }.toList()
            }.orEmpty()
            return of(meta, FrameFile.read(File(dir, "frames.bin")), samples, GcLog.read(File(dir, "gc.log")))
        }

        fun of(meta: SessionMeta, all: LongArray, samples: List<Sample>, gc: GcStats?): SessionReport {
            val from = all.firstOrNull()?.plus(WARMUP_SECONDS * 1_000_000_000L) ?: 0
            val play = all.dropWhile { it < from }.toLongArray()
            val enough = play.size >= 120
            val used = if (enough) play else all
            return SessionReport(
                meta, FrameStats.of(used), gc,
                samples.mapNotNull { it.memoryMb }.maxOrNull(),
                samples.mapNotNull { it.cpuPercent }.takeIf { it.isNotEmpty() }?.average(),
                samples.firstNotNullOfOrNull { it.batteryC }, samples.lastOrNull { it.batteryC != null }?.batteryC,
                samples.mapNotNull { it.thermalStatus }.maxOrNull(), sustained(used), samples.size, if (enough) WARMUP_SECONDS else 0,
            )
        }

        private fun sustained(t: LongArray): Double? {
            val minute = 60_000_000_000L
            if (t.isEmpty() || t.last() - t.first() < 5 * minute) return null
            val first = t.count { it < t.first() + minute }
            val last = t.count { it > t.last() - minute }
            return if (first == 0) null else last.toDouble() / first
        }

        val compactJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; explicitNulls = false }
    }
}

enum class Verdict { BETTER, WORSE, SAME, NOT_COMPARABLE }

data class Line(val name: String, val before: Double, val after: Double, val unit: String, val higherIsBetter: Boolean, val verdict: Verdict)

/**
 * Before and after of a change, over several sessions of each.
 *
 * A difference counts only when it is larger than what the sessions of one same side differ among themselves, and at
 * least 3%. With a single session per side there is no way to know that, and the comparison says so instead of guessing.
 */
class Comparison(val before: List<SessionReport>, val after: List<SessionReport>) {
    /** Why the two sides cannot be compared; empty when everything that must match, matches. */
    val problems: List<String> = buildList {
        fun <T> same(what: String, pick: (SessionReport) -> T) { if ((before + after).map(pick).distinct().size > 1) add(what) }
        if (before.isEmpty() || after.isEmpty()) { add("falta una de las dos partes"); return@buildList }
        same("teléfono") { it.meta.device }
        same("versión del juego") { it.meta.instance.versionId }
        same("resolución") { it.meta.width to it.meta.height }
        same("packs") { it.meta.packs.sorted() }
        val heat = (before + after).mapNotNull { it.startBatteryC }
        if (heat.size > 1 && heat.max() - heat.min() > 4) add("temperatura al empezar (${"%.0f".format(heat.min())} a ${"%.0f".format(heat.max())} °C)")
    }

    val enough = before.size >= 3 && after.size >= 3

    val lines: List<Line> = if (before.isEmpty() || after.isEmpty()) emptyList() else buildList {
        fun line(name: String, unit: String, higher: Boolean, pick: (SessionReport) -> Double?) {
            val a = before.mapNotNull(pick); val b = after.mapNotNull(pick)
            if (a.isEmpty() || b.isEmpty()) return
            add(Line(name, a.average(), b.average(), unit, higher, judge(a, b, higher)))
        }
        line("FPS promedio", "", true) { it.frames?.averageFps }
        line("1 % más lento", "FPS", true) { it.frames?.low1Fps }
        line("0,1 % más lento", "FPS", true) { it.frames?.low01Fps }
        line("Tirones por minuto", "", false) { r -> r.frames?.let { it.stutters / (it.seconds / 60) } }
        line("Variación entre cuadros", "ms", false) { it.frames?.jitterMs }
        line("Hasta el primer cuadro", "ms", false) { it.meta.milestones["firstFrame"]?.toDouble() }
        line("Hasta cargar recursos", "ms", false) { it.meta.milestones["resourcesLoaded"]?.toDouble() }
        line("Memoria máxima", "MB", false) { it.peakMemoryMb?.toDouble() }
        line("Pausa de GC más larga", "ms", false) { it.gc?.worstMs }
        line("CPU", "%", false) { it.averageCpuPercent }
        line("Ritmo al final", "×", true) { it.sustained }
    }

    private fun judge(a: List<Double>, b: List<Double>, higher: Boolean): Verdict {
        if (problems.isNotEmpty() || !enough) return Verdict.NOT_COMPARABLE
        val diff = b.average() - a.average()
        val noise = 2 * sqrt(variance(a) / a.size + variance(b) / b.size) // about 95% confidence
        val floor = abs(a.average()) * 0.03
        if (abs(diff) <= maxOf(noise, floor)) return Verdict.SAME
        return if ((diff > 0) == higher) Verdict.BETTER else Verdict.WORSE
    }

    private fun variance(x: List<Double>): Double = if (x.size < 2) 0.0 else x.average().let { m -> x.sumOf { (it - m) * (it - m) } / (x.size - 1) }

    /** The rule of the project: something has to improve and nothing important may get worse. */
    val worthKeeping: Boolean get() = lines.any { it.verdict == Verdict.BETTER } && lines.none { it.verdict == Verdict.WORSE }
}
