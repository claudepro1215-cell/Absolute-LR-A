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
import android.os.SystemClock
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
data class HoleStatus(
    val fps: Int = 0, val width: Int = 0, val height: Int = 0, val brake: Brake = Brake.NONE, val resting: Boolean = false, val rhythm: Rhythm = Rhythm(),
)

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
    private val main = Handler(Looper.getMainLooper())
    private val power = context.getSystemService(PowerManager::class.java)
    @Volatile private var look = HoleLook()
    private val loop = Loop() // after [look]: it reads it

    /** 0 = home, 1 = inside the app box. Can be written on every frame of a gesture. */
    @Volatile var depth = 0f
        set(value) { if (value != field) { field = value; loop.nudge() } }

    /** The last second. Asking for it turns on the measuring of the graphics chip, for as long as somebody keeps asking. */
    val status: HoleStatus get() { askedAt = SystemClock.uptimeMillis(); return measured }
    @Volatile private var measured = HoleStatus()
    @Volatile private var askedAt = 0L

    private var released = false
    /** Refreshes per second of the display, for when Android does not say it with the frame. */
    @Volatile private var refresh = 60f

    override fun onAttachedToWindow() { super.onAttachedToWindow(); display?.refreshRate?.let { if (it > 1f) refresh = it } }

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
    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) { val s = h.surface; loop.post { window(s) } }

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
    private inner class Loop : Choreographer.VsyncCallback {
        private val thread = HandlerThread("lr-hole", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
        val handler = Handler(thread.looper)
        val rig = Rig()
        val renderer = HoleRenderer(context)
        private var governor = Governor(look.power)
        @Volatile var tier = governor.tier; private set
        var shown = false; private set
        private var surface: Surface? = null
        private var unsupported = false
        private var retries = 0

        @Volatile private var scheduled = false
        /** Sleeping until the next frame is due: a gesture may wake it before. */
        @Volatile private var napping = false
        private val pacer = Pacer()
        private val meter = Meter()
        private var last = 0L
        private var seen = 0L
        private var drawnDepth = 0f
        private var counted = 0
        private var seconds = 0
        private var countFrom = 0L
        private var hiddenAt = 0L

        private val receiver = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { conditions() } }
        private val heat = PowerManager.OnThermalStatusChangedListener { conditions() }
        private var listening = false
        private val tick = Runnable { napping = false; Choreographer.getInstance().postVsyncCallback(this) }

        fun post(action: Loop.() -> Unit) { handler.post { if (thread.isAlive) action() } }

        fun nudge() { if (napping || !scheduled) handler.post { if (napping) { handler.removeCallbacks(tick); pacer.reset(); tick.run() } else wake() } }

        // ------------------------------------------------------------ surface and visibility

        fun window(s: Surface) {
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
            if (on) {
                // each time that it is seen again after a while is a new chance: what went slow, or failed, was then
                if (hiddenAt > 0L && SystemClock.elapsedRealtime() - hiddenAt > FORGIVE_MS) governor = Governor(look.power)
                conditions(); wake()
            } else { hiddenAt = SystemClock.elapsedRealtime(); rest(); handler.postDelayed(forget, KEEP_MS) }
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
            scheduled = true; last = 0L; seen = 0L; counted = 0; countFrom = 0L; seconds = 0
            pacer.reset(); meter.reset()
            Choreographer.getInstance().postVsyncCallback(this)
        }

        private fun rest() {
            Choreographer.getInstance().removeVsyncCallback(this)
            handler.removeCallbacks(tick)
            scheduled = false; napping = false
            measured = measured.copy(fps = 0, resting = true)
        }

        override fun onVsync(data: Choreographer.FrameData) {
            if (!scheduled || surface == null) { scheduled = false; return }
            val now = data.frameTimeNanos
            // from one refresh to the next, as the display is going now: it changes by itself between 60 and 120 per second
            val lines = data.frameTimelines
            var beat = if (lines.size > 1) lines[1].expectedPresentationTimeNanos - lines[0].expectedPresentationTimeNanos else 0L
            if (beat !in 3_000_000L..50_000_000L) beat = (1e9 / refresh).toLong()

            val travelling = abs(depth - drawnDepth) > 0.0005f || !rig.still
            val still = look.power == Power.STILL
            // the person is inside the list: the hole is dimmed behind it, and what matters most is that the list moves well
            val inside = depth > 0.98f && !travelling
            val fps = when { travelling && tier != Tier.SAVER -> maxOf(tier.fps, 60); inside -> minOf(tier.fps, 60); else -> tier.fps }
            if (!pacer.turn(now, beat, fps)) { again(now); return }

            var due = data.preferredFrameTimeline.expectedPresentationTimeNanos
            if (due <= now || due - now > 200_000_000L) due = now + 2 * beat
            if (due <= seen) due = seen + beat // never two at the same time, nor back
            val step = if (seen == 0L) pacer.stride * beat else due - seen
            seen = due
            val gap = if (last == 0L) 0L else now - last
            last = now
            val late = gap > 0L && pacer.late(gap, beat)

            val d = depth
            rig.step(step / 1e9f, d, look.pace, look.calm, still)
            drawnDepth = d
            renderer.timing = SystemClock.uptimeMillis() - askedAt < 2_500L
            if (!renderer.draw(rig, look, tier, due)) { lost(); return }
            if (gap > 0L) meter.frame(gap / 1e6f, late, renderer.cpuMs)
            if (renderer.gpuMs > 0f) meter.gpu(renderer.gpuMs)
            count(now)
            // the first second does not count: everything else on the phone is also arriving
            if (!travelling && !inside && seconds > 0 && gap > 0L && governor.frame(late)) settle()
            if (still && rig.still && abs(depth - drawnDepth) <= 0.0005f) { rest(); return }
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
                retries = 0 // a whole second going well: the stumbles of before do not count any more
                measured = HoleStatus(((counted - 1) * 1e9 / t).roundToInt(), renderer.canvasW, renderer.canvasH, governor.brake, rhythm = meter.read())
                counted = 1; countFrom = now
                if (++seconds == 5) measured.let { Log.i(TAG, "${it.fps}/s at ${it.width}×${it.height}, $tier, ${it.brake}, ${it.rhythm}") }
            }
        }

        private fun again(now: Long) {
            val wait = pacer.wait(now) / 1_000_000L
            if (wait > 20L) { napping = true; handler.postDelayed(tick, wait - 12L) } else Choreographer.getInstance().postVsyncCallback(this)
        }

        fun finish() {
            handler.post { shown = false; listen(false); rest(); renderer.stop(); surface = null; thread.quitSafely() }
        }
    }

    private companion object { const val TAG = "LrHole"; const val KEEP_MS = 90_000L; const val FORGIVE_MS = 300_000L }
}
