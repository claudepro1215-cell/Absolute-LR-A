package dev.absolutelr.wall

import android.app.WallpaperColors
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceHolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** What the person chose for the wallpaper. */
data class Style(val tone: Tone = Tone.TITANIUM, val pace: Float = 1f)

/** Where it is kept: the app writes it and the wallpaper, which Android starts on its own, reads it. */
class Styles(c: Context) {
    private val p: SharedPreferences = c.getSharedPreferences("wall", Context.MODE_PRIVATE)
    var style: Style
        get() = Style(Tone.entries.firstOrNull { it.name == p.getString("tone", null) } ?: Tone.TITANIUM, p.getFloat("pace", 1f).coerceIn(0.3f, 2f))
        set(s) { p.edit().putString("tone", s.tone.name).putFloat("pace", s.pace).apply() }
    fun listen(l: SharedPreferences.OnSharedPreferenceChangeListener) = p.registerOnSharedPreferenceChangeListener(l)
    fun deaf(l: SharedPreferences.OnSharedPreferenceChangeListener) = p.unregisterOnSharedPreferenceChangeListener(l)
}

/**
 * The hole of the picture of ABSOLUTE LR, alive, as a wallpaper of Android: for the lock screen, the home or both, which is chosen in the screen
 * of Android that sets it. It draws at the size of the screen, on its own thread and only while it is seen: with the screen off or with an
 * app on top it does nothing, and after a while it gives its memory back.
 */
class HoleWallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = Hole()

    private inner class Hole : Engine() {
        private val loop = Loop(this@HoleWallpaper)
        private val styles = Styles(this@HoleWallpaper)
        // the preferences only hold it weakly: it has to be kept here
        private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> loop.dress(styles.style); notifyColorsChanged() }

        override fun onCreate(h: SurfaceHolder) {
            super.onCreate(h)
            setTouchEventsEnabled(false)
            loop.dress(styles.style)
            styles.listen(changes)
        }
        override fun onVisibilityChanged(visible: Boolean) = loop.show(visible)
        override fun onSurfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) { super.onSurfaceChanged(h, format, w, height); loop.window(h.surface) }
        override fun onSurfaceDestroyed(h: SurfaceHolder) { loop.windowGone(); super.onSurfaceDestroyed(h) }
        override fun onDestroy() { styles.deaf(changes); loop.finish(); super.onDestroy() }

        /** Dark, so that the clock of the lock screen is written in white. */
        override fun onComputeColors(): WallpaperColors = when (styles.style.tone) {
            Tone.TITANIUM -> WallpaperColors(Color.valueOf(0xFF1B2A4A.toInt()), Color.valueOf(0xFFC9D3E6.toInt()), Color.valueOf(0xFF8A7466.toInt()))
            Tone.ULTRAMARINE -> WallpaperColors(Color.valueOf(0xFF141C7A.toInt()), Color.valueOf(0xFF5B8CFF.toInt()), Color.valueOf(0xFFBFD0FF.toInt()))
        }
    }

    companion object { fun name(c: Context) = ComponentName(c, HoleWallpaper::class.java) }
}

/** The thread of the wallpaper. Everything in it happens there, except its public functions. */
private class Loop(private val context: Context) : Choreographer.VsyncCallback {
    private val thread = HandlerThread("lr-wall", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val power = context.getSystemService(PowerManager::class.java)
    private val rig = Rig()
    private val renderer = HoleRenderer(context)
    private val budget = Budget()
    private val pacer = Pacer()
    private var style = Style()

    private var surface: Surface? = null
    private var shown = false
    private var running = false
    private var unsupported = false
    private var falls = 0
    private var last = 0L
    private var seen = 0L
    private var drawn = 0
    private var since = 0L

    private val receiver = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) = conditions() }
    private val heat = PowerManager.OnThermalStatusChangedListener { conditions() }
    private var listening = false
    private val tick = Runnable { if (running) Choreographer.getInstance().postVsyncCallback(this) }
    /** Nobody has looked at it for a while: that memory is worth more to whoever is being used. What it drew last stays on its surface. */
    private val forget = Runnable { if (!shown) renderer.stop() }

    fun dress(s: Style) { handler.post { style = s; wake() } }

    fun show(on: Boolean) {
        handler.post {
            if (on == shown) return@post
            shown = on
            listen(on)
            handler.removeCallbacks(forget)
            if (on) {
                budget.again()
                conditions()
                rig.pulse(0.30f) // light runs through the disk as the screen comes on
                wake()
            } else { rest(); handler.postDelayed(forget, KEEP_MS) }
        }
    }

    fun window(s: Surface) {
        handler.post {
            if (unsupported || !s.isValid) return@post
            if (surface !== s) { rest(); renderer.detach(); surface = s; rig.appear() }
            try { s.setFrameRate(Budget.HIGH.toFloat(), Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) } catch (_: Exception) { }
            wake()
        }
    }

    /** Waits for the thread: the surface stops being valid when this returns. */
    fun windowGone() {
        val done = CountDownLatch(1)
        if (handler.post { rest(); surface = null; renderer.detach(); done.countDown() }) done.await(500, TimeUnit.MILLISECONDS)
    }

    fun finish() { handler.post { shown = false; listen(false); rest(); surface = null; handler.removeCallbacksAndMessages(null); renderer.stop(); thread.quitSafely() } }

    private fun listen(on: Boolean) {
        if (on == listening) return
        listening = on
        if (on) {
            context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), null, handler, Context.RECEIVER_NOT_EXPORTED)
            power.addThermalStatusListener({ handler.post(it) }, heat)
        } else {
            try { context.unregisterReceiver(receiver) } catch (_: IllegalArgumentException) { }
            power.removeThermalStatusListener(heat)
        }
    }

    private fun conditions() = budget.conditions(power.currentThermalStatus, power.isPowerSaveMode)

    /** The context and the surface, whichever is missing. */
    private fun ready(): Boolean {
        val s = surface ?: return false
        if (renderer.attached) return true
        if (!s.isValid) return false
        val ok = if (renderer.alive) try { renderer.attach(s); true } catch (e: Exception) { Log.w(TAG, "surface: ${e.message}"); renderer.stop(); renderer.start(s) } else renderer.start(s)
        if (!ok) give(s)
        return ok
    }

    /** This phone cannot draw it: a dark sky, and nothing else is tried. */
    private fun give(s: Surface) {
        unsupported = true
        rest(); renderer.stop()
        try { s.lockCanvas(null)?.let { it.drawColor(0xFF020409.toInt()); s.unlockCanvasAndPost(it) } } catch (_: Exception) { }
    }

    private fun wake() {
        if (running || !shown || unsupported || !ready()) return
        running = true
        last = 0L; seen = 0L; drawn = 0; since = System.nanoTime()
        pacer.reset()
        Choreographer.getInstance().postVsyncCallback(this)
    }

    private fun rest() {
        if (running && drawn > 0) Log.i(TAG, "seen for ${(System.nanoTime() - since) / 1_000_000} ms, $drawn frames, asking for ${budget.fps}/s, ${renderer.canvasW}×${renderer.canvasH}")
        running = false
        Choreographer.getInstance().removeVsyncCallback(this)
        handler.removeCallbacks(tick)
    }

    override fun onVsync(data: Choreographer.FrameData) {
        if (!running) return
        val now = data.frameTimeNanos
        val lines = data.frameTimelines
        var beat = if (lines.size > 1) lines[1].expectedPresentationTimeNanos - lines[0].expectedPresentationTimeNanos else 0L
        if (beat !in 3_000_000L..50_000_000L) beat = 16_666_667L
        if (!pacer.turn(now, beat, budget.fps)) { again(now); return }

        var due = data.preferredFrameTimeline.expectedPresentationTimeNanos
        if (due <= now || due - now > 200_000_000L) due = now + 2 * beat
        if (due <= seen) due = seen + beat // never two at the same time, nor back
        val step = if (seen == 0L) pacer.stride * beat else due - seen
        seen = due
        val gap = if (last == 0L) 0L else now - last
        last = now
        rig.step(step / 1e9f, pace = style.pace)
        if (!renderer.draw(rig, style.tone, due)) { lost(); return }
        drawn++
        if (drawn == 1) Log.i(TAG, "first frame ${(System.nanoTime() - since) / 1_000_000} ms after being seen")
        if (drawn > 120) falls = 0
        if (gap > 0L) budget.frame(pacer.late(gap, beat))
        again(now)
    }

    private fun again(now: Long) {
        val wait = pacer.wait(now) / 1_000_000L
        if (wait > 20L) handler.postDelayed(tick, wait - 12L) else Choreographer.getInstance().postVsyncCallback(this)
    }

    /** The system took the context away (a reset of the driver). It is started again, but not for ever. */
    private fun lost() {
        val s = surface
        rest()
        renderer.stop()
        if (s == null || !s.isValid) return
        if (++falls > 2) give(s) else wake()
    }

    private companion object { const val TAG = "LrWall"; const val KEEP_MS = 5 * 60_000L }
}
