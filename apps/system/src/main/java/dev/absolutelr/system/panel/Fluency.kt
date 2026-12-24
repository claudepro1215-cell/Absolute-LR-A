package dev.absolutelr.system.panel

import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import java.util.Locale
import kotlin.math.roundToInt

/**
 * How the movement of the panel went, in the words of the renderer of Android: for each frame, how long it took and how long it
 * had. [late] are the ones that did not make it. [firstMs]: from the finger to the first frame ready.
 */
data class Fluid(val times: Int, val frames: Int, val late: Int, val median: Float, val high: Float, val worst: Float, val hz: Int, val firstMs: Int) {
    val lateShare: Float get() = if (frames == 0) 0f else 100f * late / frames
    fun text(): String {
        fun n(x: Float) = String.format(Locale("es", "AR"), "%.1f", x)
        return "$frames cuadros en $times movimientos · $late tarde (${n(lateShare)} %) · mitad en ${n(median)} ms, 95 % en ${n(high)} ms, el peor ${n(worst)} ms"
    }
}

/** Collects the frames only while the panel moves: at rest it is not even registered. */
class Fluency(private val window: Window) : Window.OnFrameMetricsAvailableListener {
    private val main = Handler(Looper.getMainLooper())
    private val took = FloatArray(4096)
    private var frames = 0
    private var late = 0
    private var times = 0
    private var from = 0L
    private var to = 0L
    private var on = false
    private var first = 0
    private val stop = Runnable { off() }

    fun begin() {
        main.removeCallbacks(stop)
        from = System.nanoTime(); to = Long.MAX_VALUE
        if (!on) try { window.addOnFrameMetricsAvailableListener(this, main); on = true } catch (_: Exception) { }
    }

    /** The numbers of a frame arrive a little after it: waits for them. */
    fun end() { times++; to = System.nanoTime(); main.removeCallbacks(stop); main.postDelayed(stop, 120) }

    fun off() { main.removeCallbacks(stop); if (on) try { window.removeOnFrameMetricsAvailableListener(this) } catch (_: Exception) { }; on = false }

    fun started(ms: Int) { first = ms }

    fun clear() { frames = 0; late = 0; times = 0 }

    override fun onFrameMetricsAvailable(w: Window, m: FrameMetrics, dropped: Int) {
        val at = m.getMetric(FrameMetrics.VSYNC_TIMESTAMP)
        // the very first one creates the surface: it is told apart, as the time to the first frame
        if (at < from || at > to || m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return
        val total = m.getMetric(FrameMetrics.TOTAL_DURATION)
        took[frames % took.size] = total / 1e6f
        frames++
        if (total > m.getMetric(FrameMetrics.DEADLINE)) late++
    }

    fun read(hz: Float): Fluid? {
        if (frames == 0) return null
        val a = took.copyOf(minOf(frames, took.size)).apply { sort() }
        return Fluid(times, frames, late, a[a.size / 2], a[(a.size * 95 / 100).coerceAtMost(a.size - 1)], a.last(), hz.roundToInt(), first)
    }
}
