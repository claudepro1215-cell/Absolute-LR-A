package dev.absolutelr.system.panel

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.absolutelr.system.App
import dev.absolutelr.system.data.Zone
import dev.absolutelr.system.ui.LivePanel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.roundToInt

/** How the last opening went, measured on the phone itself. [firstMs]: until the first frame was ready to draw. [late]: frames that missed their turn. */
data class Opening(val firstMs: Int, val frames: Int, val late: Int, val hz: Int)

/**
 * Two windows. The strip is a transparent piece over the status bar that waits for the finger; the panel is the rest, and while
 * it is closed it has no surface: it costs memory, not work. The panel follows the finger, and a spring ends the movement.
 *
 * It stays out of the way with the phone locked, lying down, or with the status bar hidden by an app: there HyperOS answers as always.
 */
@SuppressLint("ViewConstructor")
class PanelWindow(private val service: AccessibilityService, private val app: App) : Host {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val lock = service.getSystemService(KeyguardManager::class.java)
    private val scope = CoroutineScope(AndroidUiDispatcher.Main + SupervisorJob())
    private val density get() = service.resources.displayMetrics.density
    private val slop = ViewConfiguration.get(service).scaledTouchSlop

    private var awake = service.getSystemService(PowerManager::class.java).isInteractive
    private var strip: Strip? = null
    private var frame: Frame? = null
    private var progress by mutableFloatStateOf(0f)
    private var shown = false
    private var move: Job? = null
    /** Android can blur what is behind (battery saver and some versions of HyperOS turn it off): without it, the panel is more solid. */
    private var blur by mutableStateOf(false)
    private val blurNews = Consumer<Boolean> { blur = it }
    private val deck = Deck(app, this)

    private val travel get() = wm.currentWindowMetrics.bounds.height() * 0.40f

    init {
        blur = wm.isCrossWindowBlurEnabled
        wm.addCrossWindowBlurEnabledListener(blurNews)
        scope.launch { app.prefs.look.map { it.zone }.distinctUntilChanged().collect { arrange() } }
        // ready before the first time, in a quiet moment
        scope.launch { delay(1200); if (frame == null && wanted()) prepare() }
    }

    private fun params(w: Int, h: Int, flags: Int, name: String) = LayoutParams(w, h, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or flags, PixelFormat.TRANSLUCENT).apply {
        layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0 // the whole screen, also under the bars of the system
        gravity = Gravity.TOP or Gravity.END
        title = name
    }

    // ------------------------------------------------------------ the strip

    private fun upright() = service.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    private fun wanted() = awake && upright() && !lock.isKeyguardLocked && app.prefs.look.value.zone != Zone.OFF

    /** Puts each thing where it has to be for how the phone is now. */
    fun arrange() {
        val old = strip
        strip = null
        if (old != null) try { wm.removeViewImmediate(old) } catch (_: Exception) { }
        watchBar(wanted())
        if (!wanted()) { shut(); if (!upright()) forget(); return }
        val m = wm.currentWindowMetrics
        val high = m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top.coerceAtLeast((24 * density).toInt())
        val wide = if (app.prefs.look.value.zone == Zone.FULL) LayoutParams.MATCH_PARENT else m.bounds.width() / 2
        val s = Strip(service)
        try { wm.addView(s, s.place.apply { width = wide; height = high }); strip = s } catch (_: Exception) { }
    }

    fun screen(on: Boolean) { awake = on; if (!on) shut(); arrange() }

    private inner class Strip(c: Context) : View(c) {
        val place = params(0, 0, LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL, "LR Panel borde")
        private var from = 0f
        private var pulling = false
        private var speed: VelocityTracker? = null

        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

        fun let(through: Boolean) {
            val flags = if (through) place.flags or LayoutParams.FLAG_NOT_TOUCHABLE else place.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            if (flags == place.flags || !isAttachedToWindow) return
            place.flags = flags
            try { wm.updateViewLayout(this, place) } catch (_: Exception) { }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN && !barVisible()) { step(); return false }
            // in coordinates of the screen: the strip does not move, but the finger leaves it at once
            val copy = MotionEvent.obtain(e).apply { setLocation(e.rawX, e.rawY) }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { from = e.rawY; pulling = false; speed = VelocityTracker.obtain().apply { addMovement(copy) } }
                MotionEvent.ACTION_MOVE -> {
                    speed?.addMovement(copy)
                    val dy = e.rawY - from - slop
                    if (!pulling && dy > 0) { pulling = true; move?.cancel(); if (app.prefs.look.value.haptics) performHapticFeedback(HapticFeedbackConstants.GESTURE_START); show() }
                    if (pulling) put((dy / travel).coerceIn(0f, 1f))
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val v = speed?.run { addMovement(copy); computeCurrentVelocity(1000); yVelocity } ?: 0f
                    speed?.recycle(); speed = null
                    if (pulling) settle(e.actionMasked == MotionEvent.ACTION_UP && (if (abs(v) > 500 * density) v > 0 else progress > 0.22f), v)
                    pulling = false
                }
            }
            copy.recycle()
            return true
        }
    }

    // ------------------------------------------------------------ out of the way

    /** What Android says of the whole screen, and not of this window: one that is above the status bar is never told about it. */
    private fun barVisible() = wm.currentWindowMetrics.windowInsets.isVisible(WindowInsets.Type.statusBars())

    private var probe: Pair<WindowManager, View>? = null

    /**
     * With the bar hidden (a video, a game) the top of the screen belongs to the app. One point, transparent and below the bar,
     * is told the moment it hides. Android asks for its own permission for that; without it, see [step].
     */
    private fun watchBar(on: Boolean) {
        if (!on) { probe?.let { (w, v) -> try { w.removeViewImmediate(v) } catch (_: Exception) { } }; probe = null; return }
        if (probe != null || !Settings.canDrawOverlays(app)) return
        val c = app.createDisplayContext(app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)).createWindowContext(LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        val w = c.getSystemService(WindowManager::class.java)
        val v = object : View(c) {
            override fun onApplyWindowInsets(i: WindowInsets): WindowInsets { post { strip?.let(through = !barVisible()) }; return super.onApplyWindowInsets(i) }
        }
        val p = LayoutParams(1, 1, LayoutParams.TYPE_APPLICATION_OVERLAY, HIDDEN or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply { fitInsetsTypes = 0; gravity = Gravity.TOP or Gravity.START; title = "LR Panel aviso" }
        try { w.addView(v, p); probe = w to v } catch (_: Exception) { }
    }

    /** Nobody said that the bar had hidden: this touch is lost, but the ones that follow reach the app. */
    private fun step() {
        val s = strip ?: return
        s.let(through = true)
        if (probe == null) scope.launch { do delay(2500) while (strip === s && !barVisible()); s.let(through = false) }
    }

    // ------------------------------------------------------------ the panel

    private class Owner : LifecycleOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
        init { saved.performRestore(null) }
        fun go(s: Lifecycle.State) { registry.currentState = s }
    }

    private inner class Frame(c: Context) : FrameLayout(c) {
        val owner = Owner()
        val place = params(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, HIDDEN, "LR Panel").apply {
            // as fluid as the screen allows, and only while it is seen
            val d = c.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            preferredRefreshRate = d?.supportedModes?.filter { it.physicalWidth == d.mode.physicalWidth }?.maxOfOrNull { it.refreshRate } ?: 0f
        }

        init {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            visibility = GONE
            addView(ComposeView(c).apply { setContent { LivePanel(app, deck, { progress }, { blur }) } })
        }

        override fun dispatchKeyEvent(e: KeyEvent): Boolean {
            if (e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP && !e.isCanceled) close(); return true }
            return super.dispatchKeyEvent(e)
        }
    }

    private fun prepare(): Frame? = frame ?: Frame(service).let { f ->
        f.owner.go(Lifecycle.State.CREATED)
        try { wm.addView(f, f.place); frame = f; f } catch (_: Exception) { null }
    }

    /** Lets go of the panel to give its memory back. The next time it is made again. */
    fun forget() {
        val f = frame ?: return
        if (shown) return
        frame = null
        f.owner.go(Lifecycle.State.DESTROYED)
        try { wm.removeViewImmediate(f) } catch (_: Exception) { }
    }

    private fun update(f: Frame) { try { wm.updateViewLayout(f, f.place) } catch (_: Exception) { } }

    private fun show() {
        if (shown) return
        val begun = System.nanoTime()
        val f = prepare() ?: return
        shown = true
        first = 0; ticks = 0; late = 0; last = 0L
        f.visibility = View.VISIBLE
        f.place.flags = f.place.flags and HIDDEN.inv() or LayoutParams.FLAG_NOT_FOCUSABLE
        update(f)
        f.owner.go(Lifecycle.State.RESUMED)
        app.phone.watch(); app.media.watch()
        f.doOnPreDraw { first = ((System.nanoTime() - begun) / 1_000_000).toInt() }
    }

    private fun hide() {
        val f = frame ?: return
        if (!shown) return
        shown = false
        f.owner.go(Lifecycle.State.CREATED)
        f.visibility = View.GONE
        f.place.flags = f.place.flags or HIDDEN
        f.place.blurBehindRadius = 0
        update(f)
        app.phone.unwatch(); app.media.unwatch()
        if (ticks > 0) _opening = Opening(first, ticks, late, (f.display?.refreshRate ?: 0f).roundToInt())
    }

    /** With the panel open, the back button is its own. */
    private fun focus(on: Boolean) {
        val f = frame ?: return
        val flags = if (on) f.place.flags and LayoutParams.FLAG_NOT_FOCUSABLE.inv() else f.place.flags or LayoutParams.FLAG_NOT_FOCUSABLE
        if (flags != f.place.flags) { f.place.flags = flags; update(f) }
    }

    private var last = 0L; private var first = 0; private var ticks = 0; private var late = 0

    private fun put(p: Float) {
        progress = p
        val f = frame ?: return
        // in steps: each one is a trip to the system, and one per frame would be paid in fluidity
        val radius = if (blur) ((p.coerceIn(0f, 1f) * 6).roundToInt() * 14) else 0
        if (shown && radius != f.place.blurBehindRadius) {
            f.place.flags = if (radius > 0) f.place.flags or LayoutParams.FLAG_BLUR_BEHIND else f.place.flags and LayoutParams.FLAG_BLUR_BEHIND.inv()
            f.place.blurBehindRadius = radius
            update(f)
        }
    }

    private fun calm() = Settings.Global.getFloat(service.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    private fun settle(open: Boolean, velocity: Float) {
        move?.cancel()
        val to = if (open) 1f else 0f
        if (!open) focus(false)
        move = scope.launch {
            val turn = 1_000_000_000L / (frame?.display?.refreshRate ?: 60f).toLong().coerceAtLeast(30)
            last = 0L
            if (!calm()) animate(progress, to, velocity / travel, spring(dampingRatio = if (open) 0.88f else 1f, stiffness = 380f * app.prefs.look.value.speed, visibilityThreshold = 0.001f)) { x, _ ->
                val t = System.nanoTime()
                if (last > 0 && open) { ticks++; if (t - last > turn * 3 / 2) late++ }
                last = t
                put(x)
            }
            put(to)
            if (open) focus(true) else hide()
        }
    }

    /** The person may have given a permission since the last time. */
    fun refresh() { if (wanted()) watchBar(true) }

    fun open() { if (awake && !lock.isKeyguardLocked) { show(); settle(true, 0f) } }

    /** At once, without movement: the screen went off, or the phone was turned. */
    private fun shut() { move?.cancel(); if (shown) { focus(false); put(0f); hide() } }

    override fun close() { if (shown) settle(false, 0f) }
    override fun global(action: Int): Boolean {
        // a capture without the panel in it
        if (action == AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) { close(); scope.launch { move?.join(); delay(120); service.performGlobalAction(action) }; return true }
        if (action == AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS) { scope.launch { move?.join(); service.performGlobalAction(action) }; return true }
        return service.performGlobalAction(action)
    }

    override fun drag(dy: Float): Float {
        move?.cancel()
        val before = progress
        put((before + dy / travel).coerceIn(0f, 1f))
        return (progress - before) * travel
    }

    override fun release(velocity: Float) { if (shown) settle(if (abs(velocity) > 500 * density) velocity > 0 else progress > 0.72f, velocity) }

    fun destroy() {
        shut()
        scope.cancel()
        wm.removeCrossWindowBlurEnabledListener(blurNews)
        watchBar(false)
        val s = strip
        strip = null
        if (s != null) try { wm.removeViewImmediate(s) } catch (_: Exception) { }
        forget()
    }

    companion object {
        private const val HIDDEN = LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE
        @Volatile private var _opening: Opening? = null
        val opening: Opening? get() = _opening
    }
}
