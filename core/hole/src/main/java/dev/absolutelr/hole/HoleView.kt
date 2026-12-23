package dev.absolutelr.hole

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the hole is really doing, measured. [fps] is what was drawn in the last second; 0 while it rests. */
data class HoleStatus(val fps: Int = 0, val width: Int = 0, val height: Int = 0, val brake: Brake = Brake.NONE, val resting: Boolean = false)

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
    private val main = Handler(Looper.getMainLooper())
    private val power = context.getSystemService(PowerManager::class.java)
    @Volatile private var look = HoleLook()
    private val loop = Loop() // after [look]: it reads it

    /** 0 = home, 1 = inside the app box. Can be written on every frame of a gesture. */
    @Volatile var depth = 0f
        set(value) { if (value != field) { field = value; loop.nudge() } }

    @Volatile var status = HoleStatus(); private set

    private var released = false

    init {
        holder.addCallback(this)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun dress(l: HoleLook) {
        if (l == look) return
        val again = l.power != look.power || l.autoSave != look.autoSave
        look = l
        loop.post { if (again) budget(); wake() }
    }

    fun aim(p: Pose) = loop.post { rig.aim(p); wake() }
    fun pulse(strength: Float = 0.5f) = loop.post { if (!look.calm && look.power != Power.STILL) { rig.pulse(strength); wake() } }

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

    /** Pixels to draw for a level of quality; even numbers, which every enlarger likes. */
    private fun scaled(t: Tier, vw: Int, vh: Int): Pair<Int, Int> {
        val k = t.scale * minOf(1f, 2712f / maxOf(vw, vh, 1)) // with a ceiling for tablets
        return ((vw * k / 2).roundToInt() * 2).coerceAtLeast(64) to ((vh * k / 2).roundToInt() * 2).coerceAtLeast(64)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // before the surface exists: the first frame already has the right size
        val (a, b) = scaled(loop.tier, w, h)
        holder.setFixedSize(a, b)
    }

    /** Everything here runs on its thread, except [post], [nudge] and [finish]. */
    private inner class Loop : Choreographer.FrameCallback {
        private val thread = HandlerThread("lr-hole", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
        val handler = Handler(thread.looper)
        val rig = Rig()
        val renderer = HoleRenderer(context)
        private var governor = Governor(look.power)
        @Volatile var tier = governor.tier; private set
        var shown = false; private set
        private var surface: Surface? = null
        private var w = 0
        private var h = 0
        private var unsupported = false
        private var retries = 0

        @Volatile private var scheduled = false
        /** Sleeping until the next frame is due: a gesture may wake it before. */
        @Volatile private var napping = false
        private var last = 0L
        private var due = 0L
        private var drawnDepth = 0f
        private var counted = 0
        private var countFrom = 0L

        private val receiver = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { conditions() } }
        private val heat = PowerManager.OnThermalStatusChangedListener { conditions() }
        private var listening = false
        private val tick = Runnable { napping = false; Choreographer.getInstance().postFrameCallback(this) }

        fun post(action: Loop.() -> Unit) { handler.post { if (thread.isAlive) action() } }

        fun nudge() { if (napping || !scheduled) handler.post { if (napping) { handler.removeCallbacks(tick); due = 0L; tick.run() } else wake() } }

        // ------------------------------------------------------------ surface and visibility

        fun window(s: Surface, nw: Int, nh: Int) {
            w = nw; h = nh
            if (unsupported || !s.isValid) return
            if (surface !== s || !renderer.attached) {
                surface = s
                val ok = if (renderer.alive) try { renderer.attach(s); true } catch (e: Exception) { Log.w(TAG, "surface: ${e.message}"); renderer.stop(); renderer.start(s) } else renderer.start(s)
                if (!ok) { give(); return }
                rig.appear()
            }
            pace()
            wake()
        }

        fun windowGone() { surface = null; rest(); renderer.detach() }

        fun visible(on: Boolean) {
            if (on == shown) return
            shown = on
            listen(on)
            handler.removeCallbacks(forget)
            if (on) { conditions(); wake() } else { rest(); handler.postDelayed(forget, KEEP_MS) }
        }

        /** Someone is playing, or using another app for a while: that memory is worth more to them. */
        private val forget = Runnable { if (!shown) renderer.stop() }

        private fun give() { unsupported = true; rest(); renderer.stop(); main.post(onUnsupported) }

        // ------------------------------------------------------------ battery, heat and budget

        private fun listen(on: Boolean) {
            if (on == listening) return
            listening = on
            if (on) {
                val f = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                listOf(Intent.ACTION_BATTERY_LOW, Intent.ACTION_BATTERY_OKAY, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED).forEach(f::addAction)
                context.registerReceiver(receiver, f, null, handler)
                power.addThermalStatusListener({ handler.post(it) }, heat)
            } else {
                try { context.unregisterReceiver(receiver) } catch (_: IllegalArgumentException) { }
                power.removeThermalStatusListener(heat)
            }
        }

        private fun batteryLow(): Boolean {
            val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            return level <= 20 && i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == 0
        }

        private fun conditions() {
            governor.conditions(power.currentThermalStatus, look.autoSave && (power.isPowerSaveMode || batteryLow()))
            settle()
        }

        fun budget() { governor = Governor(look.power); conditions() }

        private fun settle() {
            val t = governor.tier
            if (t == tier) return
            tier = t
            Log.i(TAG, "quality: $t (${governor.brake})")
            main.post { if (width > 0) scaled(tier, width, height).let { holder.setFixedSize(it.first, it.second) } }
            pace()
        }

        /** Tells the display how often there will be something new, so that it can choose a slower rate if nothing else asks for more. */
        private fun pace() {
            val s = surface ?: return
            try { if (s.isValid) s.setFrameRate(tier.fps.toFloat(), Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) } catch (_: IllegalArgumentException) { }
        }

        // ------------------------------------------------------------ frames

        fun wake() {
            if (scheduled || !shown || surface == null || unsupported) return
            scheduled = true; last = 0L; due = 0L; counted = 0; countFrom = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }

        private fun rest() {
            Choreographer.getInstance().removeFrameCallback(this)
            handler.removeCallbacks(tick)
            scheduled = false; napping = false
            status = status.copy(fps = 0, resting = true)
        }

        override fun doFrame(now: Long) {
            if (!scheduled || surface == null) { scheduled = false; return }
            val travelling = abs(depth - drawnDepth) > 0.0005f || !rig.still
            val still = look.power == Power.STILL
            // the person is inside the list: the hole is almost covered and what matters is that the list moves well
            val inside = depth > 0.98f && !travelling
            val fps = when { travelling && tier != Tier.SAVER -> maxOf(tier.fps, 60); travelling -> 30; inside -> minOf(tier.fps, 12); else -> tier.fps }
            val period = 1_000_000_000L / fps
            if (now + 2_000_000L < due) { again(now); return }
            val gap = if (last == 0L) period else now - last
            val wasLate = last != 0L && !travelling && gap > period * 1.6f
            due = if (due == 0L || now - due > period) now + period else due + period
            last = now
            val d = depth
            rig.step(gap / 1e9f, d, look.pace, look.calm, still)
            drawnDepth = d
            // the canvas can still have the old size for a frame or two: the texture decides, the display enlarges
            if (!renderer.draw(rig, look, w, h, tier)) { lost(); return }
            count(now)
            if (!travelling && !inside && governor.frame(wasLate)) settle()
            if (still && rig.still && renderer.refined && abs(depth - drawnDepth) <= 0.0005f) { rest(); return }
            again(now)
        }

        /** The system took the context away (driver reset). Once or twice is recoverable; more than that, the still picture. */
        private fun lost() {
            val s = surface
            rest()
            renderer.stop()
            if (s == null || !s.isValid) return
            if (++retries > 2 || !renderer.start(s)) { give(); return }
            wake()
        }

        private fun count(now: Long) {
            if (countFrom == 0L) countFrom = now
            counted++
            val t = now - countFrom
            if (t >= 1_000_000_000L) {
                status = HoleStatus(((counted - 1) * 1e9 / t).roundToInt(), w, h, governor.brake)
                counted = 1; countFrom = now
            }
        }

        private fun again(now: Long) {
            val wait = (due - now) / 1_000_000L
            if (wait > 14L) { napping = true; handler.postDelayed(tick, wait - 7L) } else Choreographer.getInstance().postFrameCallback(this)
        }

        fun finish() {
            handler.post { shown = false; listen(false); rest(); renderer.stop(); surface = null; thread.quitSafely() }
        }
    }

    private companion object { const val TAG = "LrHole"; const val KEEP_MS = 90_000L }
}
