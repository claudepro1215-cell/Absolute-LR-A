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
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The thread, the clock and the budget of the hole, for whatever surface shows it: [HoleView] behind an interface, or
 * [HoleGlass] inside one. Everything runs on its thread, except [post], [nudge] and [finish].
 *
 * [glass]: only the light is drawn, over transparency, and it starts already open at [start], working out the paths of light
 * little by little instead of all in the first frame. [onReady] says when there is something to see.
 */
internal class HoleEngine(
    private val context: Context, private val glass: Boolean, start: Pose, @Volatile var look: HoleLook,
    private val onTier: (Tier) -> Unit, private val onReady: () -> Unit, private val onUnsupported: () -> Unit,
) : Choreographer.FrameCallback {
    private val main = Handler(Looper.getMainLooper())
    private val power = context.getSystemService(PowerManager::class.java)
    @Volatile var depth = 0f
    /** The interface is moving: the hole takes half of the turns, or none if its frames are expensive for this phone. */
    @Volatile var yielding = false
    @Volatile var status = HoleStatus(); private set
    /** The last second that was measured, also after stopping. */
    @Volatile var measured: HoleStatus? = null; private set
    /** Frames given since it was made: whoever shows it can tell whether it goes on. */
    @Volatile var frames = 0L; private set

    private val thread = HandlerThread("lr-hole", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    val handler = Handler(thread.looper)
    val rig = Rig(start, glass)
    val renderer = HoleRenderer(context, glass)
    private var governor = Governor(look.power)
    @Volatile var tier = governor.tier; private set
    var shown = false; private set
    private var surface: Surface? = null
    private var w = 0
    private var h = 0
    private var unsupported = false
    private var retries = 0
    private var told = false
    private var spent = 0f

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

    fun post(action: HoleEngine.() -> Unit) { handler.post { if (thread.isAlive) action() } }

    fun nudge() { if (napping || !scheduled) handler.post { if (napping) { handler.removeCallbacks(tick); due = 0L; tick.run() } else wake() } }

    // ------------------------------------------------------------ surface and visibility

    fun window(s: Surface, nw: Int, nh: Int) {
        w = nw; h = nh
        if (unsupported || !s.isValid) return
        if (surface !== s || !renderer.attached) {
            surface = s
            val ok = if (renderer.alive) try { renderer.attach(s); true } catch (e: Exception) { Log.w(TAG, "surface: ${e.message}"); renderer.stop(); renderer.start(s) } else renderer.start(s)
            if (!ok) { give(); return }
            if (glass) told = false else rig.appear()
        }
        pace()
        wake()
    }

    fun windowGone() { surface = null; rest(); renderer.detach() }

    fun visible(on: Boolean) {
        if (on == shown) return
        shown = on
        if (on) {
            // each time that it is seen is a new chance: what failed was then, and it may have been hours ago
            unsupported = false; retries = 0
            // whoever shows it forgot the live picture when it closed, also if the surface is still the same one
            if (glass) told = false
        }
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
        governor.conditions(power.currentThermalStatus, look.autoSave && (power.isPowerSaveMode || batteryLow()), look.floor)
        settle()
    }

    fun budget() { governor = Governor(look.power); conditions() }

    private fun settle() {
        val t = governor.tier
        if (t == tier) return
        tier = t
        Log.i(TAG, "quality: $t (${governor.brake})")
        main.post { onTier(tier) }
        pace()
    }

    /** Tells the display how often there will be something new, so that it can choose a slower rate if nothing else asks for more. */
    private fun pace() {
        val s = surface ?: return
        if (glass) return // the interface that contains it is what the display hears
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
        val fps = when { travelling && tier != Tier.SAVER -> maxOf(tier.fps, 60); travelling -> 30; inside -> minOf(tier.fps, 12); else -> if (look.limit > 0) minOf(tier.fps, look.limit) else tier.fps }.let { if (yielding) minOf(it, 30) else it }
        val period = 1_000_000_000L / fps
        if (now + 2_000_000L < due) { again(now); return }
        if (yielding && renderer.cost > 7f) { last = 0L; due = now + period; again(now); return }
        val gap = if (last == 0L) period else now - last
        val wasLate = last != 0L && !travelling && gap > period * 1.6f
        due = if (due == 0L || now - due > period) now + period else due + period
        last = now
        val d = depth
        rig.step(gap / 1e9f, d, look.pace, look.calm, still, look.alive)
        drawnDepth = d
        // the canvas can still have the old size for a frame or two: the texture decides, the display enlarges
        renderer.eager = told
        if (!renderer.draw(rig, look, w, h, tier)) { lost(); return }
        frames++
        if (glass && !told && renderer.ready) { told = true; Log.i(TAG, "ready: $w×$h, $tier"); main.post(onReady) }
        if (glass) spent = if (spent == 0f) renderer.cost else spent * 0.9f + renderer.cost * 0.1f
        count(now)
        if (!travelling && !inside && (!glass || told) && governor.frame(wasLate || (glass && renderer.cost > period / 1e6f * 0.6f))) settle()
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
            retries = 0 // a whole second going well: the stumbles of before do not count any more
            status = HoleStatus(((counted - 1) * 1e9 / t).roundToInt(), w, h, governor.brake, cost = spent)
            measured = status
            counted = 1; countFrom = now
        }
    }

    private fun again(now: Long) {
        val wait = (due - now) / 1_000_000L
        if (wait > 14L) { napping = true; handler.postDelayed(tick, wait - 7L) } else Choreographer.getInstance().postFrameCallback(this)
    }

    /** From nothing, on the same surface. */
    fun restart() {
        Log.i(TAG, "starts again: shown $shown, surface ${surface?.isValid}, attached ${renderer.attached}, scheduled $scheduled, napping $napping")
        val s = surface
        rest(); renderer.stop()
        unsupported = false; retries = 0; told = false
        if (s != null && s.isValid && renderer.start(s)) wake()
    }

    fun pulse(strength: Float) = post { if (!look.calm && look.power != Power.STILL) { rig.pulse(strength); wake() } }

    fun finish() {
        handler.post { shown = false; listen(false); rest(); renderer.stop(); surface = null; thread.quitSafely() }
    }

    private companion object { const val TAG = "LrHole"; const val KEEP_MS = 90_000L }
}

/** Pixels to draw for a level of quality; even numbers, which every enlarger likes. */
internal fun scaled(t: Tier, vw: Int, vh: Int): Pair<Int, Int> {
    val k = t.scale * minOf(1f, 2712f / maxOf(vw, vh, 1)) // with a ceiling for tablets
    return ((vw * k / 2).roundToInt() * 2).coerceAtLeast(64) to ((vh * k / 2).roundToInt() * 2).coerceAtLeast(64)
}
