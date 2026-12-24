package dev.absolutelr.hole

/**
 * Which refreshes of the display get a frame. A picture lasts a whole number of refreshes, always the same one: 60 per second on a
 * display of 120 is one yes and one no, and never two of one and three of the next, which the eye takes for a stumble.
 */
class Pacer {
    private var due = 0L
    /** Refreshes that each frame lasts. */
    var stride = 1; private set

    fun reset() { due = 0L }

    /** [now] = time of this refresh, [beat] = from one to the next, both in ns. [fps] = as many as wanted at most, or the nearest above. */
    fun turn(now: Long, beat: Long, fps: Int): Boolean {
        val before = stride
        stride = maxOf(1, (1e9 / (fps.toDouble() * beat) + 0.25).toInt())
        // when it goes faster it does not wait for what the slower one had promised
        if (due != 0L && stride >= before && now + beat / 2 < due) return false
        due = now + stride * beat
        return true
    }

    /** How long until the next one, in ns. */
    fun wait(now: Long): Long = due - now

    /** [gap] since the frame before: true if at least one refresh went by without the frame that it had to have. */
    fun late(gap: Long, beat: Long): Boolean = gap > stride * beat + beat / 2
}

/** What was measured over the last frames: times between them in ms, how many came late, and what the phone spent on each. */
data class Rhythm(val median: Float = 0f, val p99: Float = 0f, val worst: Float = 0f, val late: Int = 0, val frames: Int = 0, val cpu: Float = 0f, val gpu: Float = 0f)

/** Keeps the last [size] intervals. It allocates nothing while it listens. */
class Meter(private val size: Int = 600) {
    private val gaps = FloatArray(size)
    private val lates = BooleanArray(size)
    private val sorted = FloatArray(size)
    private var next = 0
    private var count = 0
    private var cpu = 0f
    private var gpu = 0f

    fun reset() { next = 0; count = 0; cpu = 0f; gpu = 0f }

    fun frame(gapMs: Float, late: Boolean, cpuMs: Float) {
        gaps[next] = gapMs; lates[next] = late
        next = (next + 1) % size
        if (count < size) count++
        cpu = if (cpu == 0f) cpuMs else cpu * 0.95f + cpuMs * 0.05f
    }

    /** Time of the graphics chip. It arrives some frames later, and not on every phone. */
    fun gpu(ms: Float) { gpu = if (gpu == 0f) ms else gpu * 0.9f + ms * 0.1f }

    fun read(): Rhythm {
        if (count == 0) return Rhythm()
        System.arraycopy(gaps, 0, sorted, 0, count)
        java.util.Arrays.sort(sorted, 0, count)
        var n = 0
        for (i in 0 until count) if (lates[i]) n++
        return Rhythm(sorted[count / 2], sorted[minOf(count - 1, count * 99 / 100)], sorted[count - 1], n, count, cpu, gpu)
    }
}
