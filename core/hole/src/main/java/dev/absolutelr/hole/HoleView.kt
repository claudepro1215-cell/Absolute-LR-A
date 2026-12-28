package dev.absolutelr.hole

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.roundToInt

/**
 * The hole on screen, as a surface behind the interface. It draws on its own thread, so a busy interface does not make it
 * stutter, nor the opposite, and the display hardware enlarges it: it never redraws the interface.
 *
 * What it costs, by situation:
 *  - out of sight: nothing. The thread sleeps; its textures stay for a minute and a half, so that coming home soon does not
 *    start again from zero, or until Android asks for memory ([trim]);
 *  - at rest with [Power.STILL]: nothing, once the picture is drawn;
 *  - otherwise, the frames of its [Tier], each lasting the same number of refreshes of the display ([Pacer]). If there is time between them,
 *    the thread sleeps instead of waking with every refresh.
 *
 * Android says when each frame is going to be seen. The matter is drawn where it has to be at that moment, and the frame is handed over with that
 * time written on it: how long it takes to draw does not show in the movement.
 */
class HoleView(context: Context, private val onUnsupported: () -> Unit) : SurfaceView(context), SurfaceHolder.Callback {
    private val engine = HoleEngine(context, ::fit) { onUnsupported() }
    private var released = false

    /** 0 = home, 1 = inside the app box. Can be written on every frame of a gesture. */
    var depth: Float
        get() = engine.depth
        set(value) { engine.depth = value }
    val status: HoleStatus get() = engine.status

    init {
        holder.addCallback(this)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun dress(l: HoleLook) = engine.dress(l)
    fun aim(p: Pose) = engine.aim(p)
    fun pulse(strength: Float = 0.5f) = engine.pulse(strength)
    fun invite() = engine.invite()
    fun show(visible: Boolean) = engine.show(visible)
    fun trim() = engine.trim()

    /** The view is not coming back. */
    fun release() { if (!released) { released = true; engine.finish() } }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); display?.refreshRate?.let { if (it > 1f) engine.refresh = it } }
    override fun surfaceCreated(h: SurfaceHolder) { }
    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) = engine.open(h.surface)
    override fun surfaceDestroyed(h: SurfaceHolder) = engine.close()
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fit(engine.tier) // before the surface exists: the first frame already has the right size
    }

    /** Pixels to draw for a level of quality; even numbers, which every enlarger likes. */
    private fun fit(t: Tier) {
        if (width == 0 || height == 0) return
        val k = t.scale * minOf(1f, 2712f / maxOf(width, height)) // with a ceiling for tablets
        holder.setFixedSize(((width * k / 2).roundToInt() * 2).coerceAtLeast(64), ((height * k / 2).roundToInt() * 2).coerceAtLeast(64))
    }
}
