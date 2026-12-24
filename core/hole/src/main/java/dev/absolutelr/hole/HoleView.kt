package dev.absolutelr.hole

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** What the hole is really doing, measured. [fps] is what was drawn in the last second; 0 while it rests. [cost]: ms for each frame, only known for [HoleGlass]. */
data class HoleStatus(val fps: Int = 0, val width: Int = 0, val height: Int = 0, val brake: Brake = Brake.NONE, val resting: Boolean = false, val cost: Float = 0f)

/**
 * The hole on screen, as a surface behind the interface. It draws on its own thread, so a busy interface does not make it
 * stutter, nor the opposite, and the display hardware enlarges it: it never redraws the interface.
 *
 * What it costs, by situation:
 *  - out of sight: nothing. The thread sleeps; its textures stay for a minute and a half, so that coming home soon does not
 *    start again from zero, or until Android asks for memory ([trim]);
 *  - at rest with [Power.STILL]: nothing, once the picture is finished;
 *  - otherwise, the frames per second of its [Tier]. Between frames the thread sleeps instead of waking with every refresh.
 */
class HoleView(context: Context, private val onUnsupported: () -> Unit) : SurfaceView(context), SurfaceHolder.Callback {
    private val loop = HoleEngine(context, false, Pose(), HoleLook(), { resize(it) }, { }, onUnsupported)

    /** 0 = home, 1 = inside the app box. Can be written on every frame of a gesture. */
    var depth: Float
        get() = loop.depth
        set(value) { if (value != loop.depth) { loop.depth = value; loop.nudge() } }

    val status: HoleStatus get() = loop.status

    private var released = false

    init {
        holder.addCallback(this)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun dress(l: HoleLook) {
        val was = loop.look
        if (l == was) return
        val again = l.power != was.power || l.autoSave != was.autoSave || l.floor != was.floor
        loop.look = l
        loop.post { if (again) budget(); wake() }
    }

    fun aim(p: Pose) = loop.post { rig.aim(p); wake() }
    fun pulse(strength: Float = 0.5f) = loop.pulse(strength)

    /** Follows the activity: false when it leaves the screen. */
    fun show(visible: Boolean) = loop.post { visible(visible) }

    /** Android is short of memory and nobody is looking: textures and context go. */
    fun trim() = loop.post { if (!shown) renderer.stop() }

    /** The view is not coming back. */
    fun release() {
        if (released) return
        released = true
        loop.finish()
    }

    override fun surfaceCreated(h: SurfaceHolder) { }
    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) { val s = h.surface; loop.post { window(s, w, height) } }

    /** Waits for the thread: the surface stops being valid when this returns. */
    override fun surfaceDestroyed(h: SurfaceHolder) {
        val done = CountDownLatch(1)
        if (loop.handler.post { loop.windowGone(); done.countDown() }) done.await(600, TimeUnit.MILLISECONDS)
    }

    private fun resize(t: Tier) { if (width > 0) scaled(t, width, height).let { holder.setFixedSize(it.first, it.second) } }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // before the surface exists: the first frame already has the right size
        val (a, b) = scaled(loop.tier, w, h)
        holder.setFixedSize(a, b)
    }
}
