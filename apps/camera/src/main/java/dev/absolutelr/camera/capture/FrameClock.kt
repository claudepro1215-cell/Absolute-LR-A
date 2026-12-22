package dev.absolutelr.camera.capture

/** Frame timing of the viewfinder, from the camera's own timestamps: real frames, not the refresh rate of the screen. */
class FrameClock(private val window: Int = 120) {
    private val deltas = LongArray(window)
    private var count = 0
    private var last = 0L
    private var lastNumber = -1L
    @Volatile var total = 0L
        private set
    @Volatile var dropped = 0L
        private set

    data class Report(val fps: Float, val worstMs: Float, val jitterMs: Float, val frames: Long, val dropped: Long)

    @Synchronized fun onFrame(timestampNs: Long, frameNumber: Long) {
        if (last != 0L && timestampNs > last) {
            deltas[count % window] = timestampNs - last
            count++
        }
        if (lastNumber >= 0 && frameNumber > lastNumber + 1) dropped += frameNumber - lastNumber - 1
        last = timestampNs
        lastNumber = frameNumber
        total++
    }

    @Synchronized fun onDropped(n: Long = 1) { dropped += n }

    @Synchronized fun reset() { count = 0; last = 0L; lastNumber = -1L; total = 0; dropped = 0 }

    @Synchronized fun report(): Report? {
        val n = minOf(count, window)
        if (n < 5) return null
        val d = deltas.copyOf(n).also { it.sort() }
        val mean = d.average()
        val jitter = d.sumOf { kotlin.math.abs(it - mean) } / n
        return Report((1e9 / mean).toFloat(), d.last() / 1e6f, (jitter / 1e6).toFloat(), total, dropped)
    }

    /** Median frame time of the window, ns. */
    @Synchronized fun medianNs(): Long? {
        val n = minOf(count, window)
        if (n < 5) return null
        return deltas.copyOf(n).also { it.sort() }[n / 2]
    }
}

/** Small summary of repeated measurements (latencies, focus times…). */
class Samples(private val limit: Int = 60) {
    private val v = ArrayDeque<Float>()
    @Synchronized fun add(x: Float) { v.addLast(x); while (v.size > limit) v.removeFirst() }
    @get:Synchronized val size: Int get() = v.size
    @get:Synchronized val last: Float? get() = v.lastOrNull()
    @Synchronized fun percentile(p: Float): Float? = if (v.isEmpty()) null else v.sorted()[((v.size - 1) * p + 0.5f).toInt().coerceIn(0, v.size - 1)]
    val median: Float? get() = percentile(0.5f)
    @Synchronized fun clear() = v.clear()
}
