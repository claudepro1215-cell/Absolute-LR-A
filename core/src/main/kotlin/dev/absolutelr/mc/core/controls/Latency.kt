package dev.absolutelr.mc.core.controls

import kotlinx.serialization.Serializable

/** How long the touches of a session took from the moment the panel reported them until they were handed to the game. */
@Serializable
data class TouchStats(val events: Long, val medianMs: Double, val p95Ms: Double, val worstMs: Double, /** Time spent in the controls themselves, per event. */ val handlerUs: Double)

/** Counts into fixed buckets of 0.25 ms: it does not allocate, so it can stay on while playing. */
class LatencyMeter {
    private val buckets = IntArray(400)
    private var events = 0L
    private var worst = 0L
    private var handler = 0L

    fun add(latencyNs: Long, handlerNs: Long) {
        val n = latencyNs.coerceAtLeast(0)
        buckets[(n / 250_000).toInt().coerceAtMost(buckets.size - 1)]++
        events++; handler += handlerNs
        if (n > worst) worst = n
    }

    private fun at(share: Double): Double {
        var left = (events * share).toLong().coerceAtLeast(1)
        for (i in buckets.indices) { left -= buckets[i]; if (left <= 0) return (i + 0.5) * 0.25 }
        return buckets.size * 0.25
    }

    fun stats(): TouchStats? = if (events == 0L) null else TouchStats(events, at(0.5), at(0.95), worst / 1e6, handler / 1e3 / events)
}
