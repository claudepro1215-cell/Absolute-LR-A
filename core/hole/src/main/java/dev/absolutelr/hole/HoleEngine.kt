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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the hole is really doing, measured. [fps] is what was drawn in the last second; 0 while it rests. */
data class HoleStatus(
    val fps: Int = 0, val width: Int = 0, val height: Int = 0, val brake: Brake = Brake.NONE, val resting: Boolean = false, val rhythm: Rhythm = Rhythm(),
)

/**
 * The thread, the clock and the budget of a hole, for whatever surface shows it: [HoleView], behind an interface, or a wallpaper of Android. Everything in it
 * runs on its thread, except [post], [nudge], [finish] and the few properties that say otherwise.
 *
 * [onTier] and [onUnsupported] arrive on the main thread; the second one brings the surface that is left without a picture, if there still is one.
 */
class HoleEngine(private val context: Context, private val onTier: (Tier) -> Unit, private val onUnsupported: (Surface?) -> Unit) : Choreographer.VsyncCallback {
    private val main = Handler(Looper.getMainLooper())
    private val power = context.getSystemService(PowerManager::class.java)
    @Volatile private var look = HoleLook()

    /** 0 = home, 1 = inside the app box. From any thread, on every frame of a gesture. */
    @Volatile var depth = 0f
        set(value) { if (value != field) { field = value; nudge() } }

    /** The last second. Asking for it turns on the measuring of the graphics chip, for as long as somebody keeps asking. */
    val status: HoleStatus get() { askedAt = SystemClock.uptimeMillis(); return measured }
    @Volatile private var measured = HoleStatus()
    @Volatile private var askedAt = 0L
    /** Refreshes per second of the display, for when Android does not say it with the frame. */
    @Volatile var refresh = 60f

    // ------------------------------------------------------------ from outside

    fun dress(l: HoleLook) {
        if (l == look) return
        val again = l.power != look.power || l.autoSave != look.autoSave
        look = l
        post { if (again) budget(); wake() }
    }
    /** The first time it is already there; from then on, it travels. */
    fun aim(p: Pose) = post { if (aimed) rig.aim(p) else { aimed = true; rig.place(p) }; wake() }
    fun pulse(strength: Float = 0.5f) = post { if (!look.calm && look.power != Power.STILL) { rig.pulse(strength); wake() } }
    /** Somebody passes by, now. */
    fun invite() = post { if (!look.calm && look.power != Power.STILL) { rig.visitors.call(); wake() } }
    /** Follows what shows it: false when it leaves the screen. */
    fun show(on: Boolean) = post { visible(on) }
    /** Android is short of memory and nobody is looking: textures and context go. */
    fun trim() = post { if (!shown) renderer.stop() }
    fun open(s: Surface) = post { window(s) }

    /** Waits for the thread: the surface stops being valid when this returns. */
    fun close() {
        val done = CountDownLatch(1)
        if (handler.post { windowGone(); done.countDown() }) done.await(600, TimeUnit.MILLISECONDS)
    }

    // ------------------------------------------------------------ inside

    private val thread = HandlerThread("lr-hole", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val rig = Rig(sky = Sky.shared)
    private val renderer = HoleRenderer(context)
    private var governor = Governor(look.power)
    @Volatile var tier = governor.tier; private set
    private var shown = false
    private var surface: Surface? = null
    private var unsupported = false
    private var retries = 0
    private var aimed = false
    /** Drawn since it started to be seen. */
    private var drawn = 0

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

    private fun post(action: HoleEngine.() -> Unit) { handler.post { if (thread.isAlive) action() } }

    private fun nudge() { if (napping || !scheduled) handler.post { if (napping) { handler.removeCallbacks(tick); pacer.reset(); tick.run() } else wake() } }

    // ------------------------------------------------------------ surface and visibility

    private fun window(s: Surface) {
        if (unsupported || !s.isValid) return
        if (surface !== s || !renderer.attached) {
            surface = s
            val ok = if (renderer.alive) try { renderer.attach(s); true } catch (e: Exception) { Log.w(TAG, "surface: ${e.message}"); renderer.stop(); renderer.start(s) } else renderer.start(s)
            if (!ok) { give(); return }
            // the same hole was on another surface a moment ago (the lock screen): it goes on, without a blink
            if (SystemClock.uptimeMillis() - Sky.shared.seenAt > 1_500L) rig.appear()
        }
        pace()
        wake()
    }

    private fun windowGone() { surface = null; rest(); renderer.detach() }

    private fun visible(on: Boolean) {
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

    private fun give() { unsupported = true; rest(); renderer.stop(); surface.let { s -> main.post { onUnsupported(s) } } }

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

    private fun budget() { governor = Governor(look.power); conditions() }

    private fun settle() {
        val t = governor.tier
        if (t == tier) return
        tier = t
        Log.i(TAG, "quality: $t (${governor.brake})")
        main.post { onTier(t) }
        pace()
    }

    /** Tells the display how often there will be something new, so that it can choose a slower rate if nothing else asks for more. */
    private fun pace() {
        val s = surface ?: return
        try { if (s.isValid) s.setFrameRate(tier.fps.toFloat(), Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) } catch (_: IllegalArgumentException) { }
    }

    // ------------------------------------------------------------ frames

    private fun wake() {
        if (scheduled || !shown || surface == null || unsupported) return
        rig.lead()
        drawn = 0
        scheduled = true; last = 0L; seen = 0L; counted = 0; countFrom = 0L; seconds = 0
        pacer.reset(); meter.reset()
        Choreographer.getInstance().postVsyncCallback(this)
    }

    private fun rest() {
        val scheduledBefore = scheduled
        Choreographer.getInstance().removeVsyncCallback(this)
        handler.removeCallbacks(tick)
        scheduled = false; napping = false
        if (scheduledBefore) Log.i(TAG, "rests after $drawn frames")
        rig.yieldLead()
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
        rig.step(step / 1e9f, d, look.pace, look.calm, still, look.traffic, if (renderer.canvasH > 0) renderer.canvasW.toFloat() / renderer.canvasH else 0.45f)
        drawnDepth = d
        renderer.timing = SystemClock.uptimeMillis() - askedAt < 2_500L
        if (!renderer.draw(rig, look, tier, due)) { lost(); return }
        drawn++
        Sky.shared.seenAt = SystemClock.uptimeMillis()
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

    private companion object { const val TAG = "LrHole"; const val KEEP_MS = 90_000L; const val FORGIVE_MS = 300_000L }
}
