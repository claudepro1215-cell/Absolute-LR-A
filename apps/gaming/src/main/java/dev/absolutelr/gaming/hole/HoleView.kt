package dev.absolutelr.gaming.hole

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.roundToInt

/** What the interface can ask of the hole. Kept apart from the view so that screens do not depend on it. */
class HoleControl {
    internal var view: HoleView? = null
    internal var pose = Pose()
    internal var mood = Mood.REST

    fun aim(p: Pose) { pose = p; view?.tell { aim(p) } }
    fun feel(m: Mood) { mood = m; view?.tell { feel(m) } }
    fun pulse(strength: Float = 0.5f) { view?.tell { pulse(strength) } }
    fun redshift() { view?.tell { redshift() } }
    /** Falls through the horizon; [then] runs on the main thread when the screen is black, or at once if there is no hole. */
    fun dive(then: () -> Unit) { val v = view; if (v == null || !v.working) then() else v.dive(then) }
    fun surface() { view?.tell { surface() } }
    fun touched() { view?.touched() }
    /** While the laboratory measures, the hole asks for as little as possible, and always the same. */
    var modest = false
}

/**
 * The hole on screen. It has its own thread, so a busy interface does not make it stutter, and the opposite. It lives only
 * while it can be seen: when the app leaves the screen, the thread ends and every texture is freed.
 */
class HoleView(context: Context, private val control: HoleControl, private val quality: HoleQuality, private val reduced: Boolean, private val onUnsupported: () -> Unit) : SurfaceView(context), SurfaceHolder.Callback {
    private val main = Handler(Looper.getMainLooper())
    private val power = context.getSystemService(PowerManager::class.java)
    private var loop: Loop? = null
    val working: Boolean get() = loop?.drawing == true

    init {
        holder.addCallback(this)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        control.view = this
    }

    internal fun tell(action: Rig.() -> Unit) { loop?.let { l -> l.handler.post { l.rig.action(); l.wake() } } }
    fun touched() { loop?.let { it.lastTouch = System.nanoTime() } }

    fun dive(then: () -> Unit) {
        val l = loop ?: return then()
        l.handler.post { l.onBlack = { main.post(then) }; l.rig.dive(); l.wake() }
    }

    override fun surfaceCreated(h: SurfaceHolder) { }

    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) {
        val l = loop
        if (l == null) loop = Loop(h.surface, w, height).also { it.start() } else l.handler.post { l.size(w, height) }
    }

    override fun surfaceDestroyed(h: SurfaceHolder) { loop?.quit(); loop = null }

    /** Pixels to draw for a level of quality; even numbers, which every enlarger likes. */
    private fun scaled(t: Tier): Pair<Int, Int> {
        // the size of the view, not of the buffer; with a ceiling for tablets
        val k = t.scale * minOf(1f, 2712f / maxOf(width, height, 1))
        return ((width * k / 2).roundToInt() * 2).coerceAtLeast(64) to ((height * k / 2).roundToInt() * 2).coerceAtLeast(64)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // before the surface exists: the first frame already has the right size
        val (a, b) = scaled(loop?.governor?.tier ?: Governor(quality).tier)
        holder.setFixedSize(a, b)
    }

    private inner class Loop(private val window: Surface, private var w: Int, private var h: Int) : Choreographer.FrameCallback {
        private val thread = HandlerThread("lr-hole", Process.THREAD_PRIORITY_DISPLAY)
        lateinit var handler: Handler
        val rig = Rig(control.pose)
        val governor = Governor(quality)
        private val renderer = HoleRenderer(context)
        @Volatile var drawing = false
        @Volatile var lastTouch = System.nanoTime()
        var onBlack: (() -> Unit)? = null
        private var last = 0L
        private var due = 0L
        private var checked = 0L
        private var scheduled = false
        private var stillFrames = 0
        private val saver = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { conditions() } }
        private val heat = PowerManager.OnThermalStatusChangedListener { conditions() }

        fun start() {
            thread.start()
            handler = Handler(thread.looper)
            handler.post {
                rig.feel(control.mood)
                if (!renderer.start(window)) { main.post(onUnsupported); return@post }
                drawing = true
                context.registerReceiver(saver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), null, handler)
                power.addThermalStatusListener({ it.run() }, heat)
                conditions()
                wake()
            }
        }

        fun size(nw: Int, nh: Int) { w = nw; h = nh; stillFrames = 0; wake() }

        private fun conditions() {
            handler.post {
                val before = governor.tier
                governor.conditions(power.currentThermalStatus, power.isPowerSaveMode)
                if (governor.tier != before) rescale()
            }
        }

        private fun rescale() { val t = governor.tier; android.util.Log.i("LrHole", "quality: $t"); main.post { if (loop === this) scaled(t).let { holder.setFixedSize(it.first, it.second) } } }

        fun wake() { stillFrames = 0; if (!scheduled && drawing) { scheduled = true; last = 0L; Choreographer.getInstance().postFrameCallback(this) } }

        override fun doFrame(now: Long) {
            scheduled = false
            if (!drawing) return
            // the display may go at 120: draw only when it is this level's turn
            val idle = now - lastTouch
            val fps = when { governor.exhausted && rig.still && renderer.refined -> 2; control.modest -> 15; !rig.still -> maxOf(governor.tier.fps, 30); idle > 90_000_000_000L -> 20; idle > 15_000_000_000L -> minOf(governor.tier.fps, 30); else -> governor.tier.fps }
            val period = 1_000_000_000L / fps
            if (now + 2_000_000L < due) { again(); return }
            val gap = if (last == 0L) period else now - last
            val late = last != 0L && gap > period * 1.6f
            due = if (due == 0L || now - due > period) now + period else due + period
            last = now
            rig.step(gap / 1e9f, reduced)
            // the canvas can still have the old size for a frame or two: the texture decides, the display enlarges
            if (!renderer.draw(rig, w, h, governor.tier)) { drawing = false; return }
            if (rig.still && governor.frame(late)) rescale()
            if (rig.diveDone) onBlack?.let { onBlack = null; it() }
            // still picture: once the light is refined there is nothing left to do until something is asked
            if (quality == HoleQuality.STILL && rig.still && renderer.refined && ++stillFrames > 2) return
            again()
        }

        private fun again() { if (!scheduled) { scheduled = true; Choreographer.getInstance().postFrameCallback(this) } }

        /** Waits for the thread: the surface stops being valid when this returns. */
        fun quit() {
            val done = java.util.concurrent.CountDownLatch(1)
            handler.post {
                if (drawing) { drawing = false; try { context.unregisterReceiver(saver) } catch (_: IllegalArgumentException) { }; power.removeThermalStatusListener(heat) }
                Choreographer.getInstance().removeFrameCallback(this)
                renderer.stop()
                onBlack?.let { onBlack = null; it() } // nobody should wait for a hole that is gone
                done.countDown()
            }
            done.await(700, java.util.concurrent.TimeUnit.MILLISECONDS)
            thread.quitSafely()
        }
    }
}
