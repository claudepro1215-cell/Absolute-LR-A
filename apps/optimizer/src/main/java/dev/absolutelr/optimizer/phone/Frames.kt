package dev.absolutelr.optimizer.phone

import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import java.util.Locale

/** How the frames of this session went, in the words of the renderer of Android. [late]: the ones that were not ready in time. */
data class Fluency(val frames: Int, val late: Int, val median: Float, val high: Float, val hz: Int) {
    val share: Float get() = if (frames == 0) 0f else 100f * late / frames
    private fun n(x: Float) = String.format(Locale("es", "AR"), "%.1f", x)
    fun text(): String = "$frames cuadros a $hz Hz · ${n(share)} % tarde · mitad en ${n(median)} ms, 95 % en ${n(high)} ms"
}

/** Counts the frames that the app draws while it is in sight. Android hands the numbers over; nothing is drawn to measure it. */
class Frames : Window.OnFrameMetricsAvailableListener {
    private val took = FloatArray(4096)
    private var frames = 0
    private var late = 0
    private var window: Window? = null
    private var thread: HandlerThread? = null

    fun start(w: Window) {
        if (window === w) return
        window?.let(::stop)
        try {
            val t = HandlerThread("lr-cuadros").apply { start() }
            w.addOnFrameMetricsAvailableListener(this, Handler(t.looper))
            thread = t; window = w
        } catch (_: Exception) { }
    }
    /** The window that leaves may not be the one that is being counted any more. */
    fun stop(w: Window) {
        if (window !== w) return
        try { w.removeOnFrameMetricsAvailableListener(this) } catch (_: Exception) { }
        thread?.quitSafely(); thread = null; window = null
    }

    @Synchronized
    override fun onFrameMetricsAvailable(w: Window, m: FrameMetrics, dropped: Int) {
        if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return // it makes the surface: it is part of opening, not of moving
        val total = m.getMetric(FrameMetrics.TOTAL_DURATION)
        took[frames % took.size] = total / 1e6f
        frames++
        if (total > m.getMetric(FrameMetrics.DEADLINE)) late++
    }

    @Synchronized
    fun read(hz: Int): Fluency? {
        if (frames < 30) return null
        val a = took.copyOf(minOf(frames, took.size)).apply { sort() }
        return Fluency(frames, late, a[a.size / 2], a[(a.size * 95 / 100).coerceAtMost(a.size - 1)], hz)
    }
    @Synchronized
    fun clear() { frames = 0; late = 0 }
}
