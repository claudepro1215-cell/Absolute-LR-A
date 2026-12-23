package dev.absolutelr.gaming.perf

/**
 * Frames of another app, as the Android compositor (SurfaceFlinger) saw them reach the screen.
 * `dumpsys SurfaceFlinger --latency <layer>` prints the refresh period and the last 128 frames: when the app wanted each one,
 * when it was really shown, and when it was ready. The second column is the only one used here: it is what the eye saw.
 */
object Latency {
    /** [tail]: ms between the moment when the game handed a frame over and the moment when the GPU had finished it. null = this phone does not say. */
    class Dump(val refreshNs: Long, val presents: LongArray, val tail: Float? = null)

    fun parse(text: String): Dump? {
        val lines = text.lineSequence().iterator()
        val refresh = (if (lines.hasNext()) lines.next().trim().toLongOrNull() else null) ?: return null
        val out = ArrayList<Long>(128)
        val tails = ArrayList<Float>(128)
        while (lines.hasNext()) {
            val parts = lines.next().trim().split('\t', ' ').filter { it.isNotEmpty() }
            if (parts.size < 3) continue
            val shown = parts[1].toLongOrNull() ?: continue
            // 0 = empty slot, MAX = drawn but still not on screen
            if (shown > 0 && shown != Long.MAX_VALUE) out += shown
            val asked = parts[0].toLongOrNull() ?: 0L; val ready = parts[2].toLongOrNull() ?: 0L
            if (asked > 0 && ready != Long.MAX_VALUE && ready >= asked && ready - asked < 500_000_000L) tails += (ready - asked) / 1e6f
        }
        out.sort()
        // all zeros: this game's pictures come without the mark of the GPU
        return Dump(refresh, out.toLongArray(), if (tails.size >= 16 && tails.count { it > 0.2f } > tails.size / 2) median(tails) else null)
    }

    private val state = Regex("^RequestedLayerState\\{(.+?) parentId=")
    private val noise = listOf("Background for", "Bounds for", "ActivityRecord{", "Task=", "Splash Screen", "Letterbox", "Snapshot", "Leash", "animation-leash", "InputSink", "ActivityRecordInputSink", "Dim layer")

    /** Layers of [pkg] that can be the game's picture, best first. Names change between Android versions; this accepts them all. */
    fun candidates(list: String, pkg: String): List<String> = list.lineSequence()
        .map { it.trim() }
        .map { state.find(it)?.groupValues?.get(1) ?: it }
        .filter { name -> (name.contains("$pkg/") || name.contains("[$pkg")) && noise.none { name.contains(it, ignoreCase = true) } }
        .distinct()
        .sortedBy {
            when {
                it.contains("SurfaceView") && it.contains("(BLAST)") -> 0
                it.contains("SurfaceView") -> 1
                else -> 2
            }
        }
        .toList()

    /** The layer that has something moving: a game may keep old surfaces alive. */
    fun liveliest(dumps: Map<String, Dump>): String? = dumps.entries.filter { it.value.presents.size > 1 }
        .maxWithOrNull(compareBy({ it.value.presents.last() / 1_000_000_000L }, { e -> e.value.presents.count { it > e.value.presents.last() - 1_000_000_000L } }))?.key
}

/** What the last instant looked like. [fps] is null until two frames have been seen. */
class Pulse(val fps: Float?, val frames: FloatArray)

/** Joins the overlapping windows of 128 frames into one continuous series, counting each frame once. */
class FrameMeter {
    private val recent = ArrayDeque<Long>()
    private var last = 0L

    fun reset() { recent.clear(); last = 0L }

    /** [now] on the same clock as the frames (CLOCK_MONOTONIC). Returns the frame times (ms) that are new. */
    fun push(presents: LongArray, now: Long): Pulse {
        val fresh = ArrayList<Float>()
        // all of what Android remembers is new: it was looked at too late and some frames were lost in between. The gap is ours, not a hitch of the game
        if (last != 0L && presents.size >= FULL && presents.first() > last) { last = presents.first(); recent.clear(); recent += last }
        for (t in presents) {
            if (t <= last) continue
            if (last != 0L) fresh += (t - last) / 1e6f
            last = t
            recent += t
        }
        while (recent.size > 1 && recent.first() < now - WINDOW_NS) recent.removeFirst()
        val fps = when {
            last == 0L -> null
            // the game stopped drawing: a menu that does not move, a loading screen, a pause
            now - last > WINDOW_NS -> 0f
            recent.size < 2 -> null
            else -> (recent.size - 1) * 1e9f / (recent.last() - recent.first())
        }
        return Pulse(fps, fresh.toFloatArray())
    }

    private companion object { const val WINDOW_NS = 1_000_000_000L; /** of 128; one or two can still be on their way to the screen */ const val FULL = 120 }
}

/** Every frame time of a session in constant memory: quarter-millisecond bins up to 125 ms, and the sum of anything longer. */
class FrameHistogram(private val bins: IntArray = IntArray(SIZE), /** ms of the frames of the last bin */ var longMs: Double = 0.0) {
    init { require(bins.size == SIZE) }

    val count: Int get() = bins.sum()

    fun add(ms: Float) {
        // over a second is not a slow frame, it is a pause
        if (ms <= 0f || ms > PAUSE_MS) return
        val i = (ms / STEP).toInt().coerceAtMost(SIZE - 1)
        bins[i]++
        if (i == SIZE - 1) longMs += ms
    }

    fun toArray(): IntArray = bins.copyOf()

    private fun mid(i: Int) = if (i == SIZE - 1 && bins[i] > 0) (longMs / bins[i]).toFloat() else (i + 0.5f) * STEP

    fun quantile(q: Float): Float? {
        val n = count
        if (n == 0) return null
        var left = (q * (n - 1)).toLong()
        for (i in bins.indices) { left -= bins[i]; if (left < 0) return mid(i) }
        return mid(SIZE - 1)
    }

    /** FPS of the slowest 1 % of the frames: what a hitch feels like. */
    fun low(share: Float = 0.01f): Float? {
        val n = count
        if (n < 100) return null
        var need = (n * share).toInt().coerceAtLeast(1)
        val take = need
        var sum = 0.0
        for (i in bins.indices.reversed()) {
            val k = minOf(bins[i], need)
            sum += k * mid(i).toDouble(); need -= k
            if (need == 0) break
        }
        return (1000.0 / (sum / take)).toFloat()
    }

    /** Share of the time (0–1) spent in frames that kept the pace: up to one and a half times the median. */
    fun steadiness(): Float? {
        val pace = quantile(0.5f) ?: return null
        var all = 0.0
        var good = 0.0
        for (i in bins.indices) { val t = bins[i] * mid(i).toDouble(); all += t; if (mid(i) <= pace * 1.5f) good += t }
        return if (all > 0) (good / all).toFloat() else null
    }

    companion object {
        const val STEP = 0.25f
        const val SIZE = 501
        const val PAUSE_MS = 1000f
    }
}
