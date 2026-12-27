package dev.absolutelr.system.panel

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Region
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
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
import androidx.compose.runtime.getValue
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
import dev.absolutelr.system.R
import dev.absolutelr.system.data.Zone
import dev.absolutelr.system.ui.LivePanel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.roundToInt

/** A test of the movement, done by the phone itself: what it opened and closed, how it went, and the memory before and after. */
data class Trial(val cycles: Int, val fluid: Fluid?, val memoryBefore: Int, val memoryAfter: Int)

/**
 * Two windows. The strip is a transparent piece over the status bar that waits for the finger; the panel is the rest, and while
 * it is closed it has no surface: it costs memory, not work. The panel follows the finger, and springs end the movement ([Stage]).
 *
 * The strip is above everything of the system, also above the island of HyperOS: what it touches there, the island never hears. So while
 * the island may be on the screen ([Island][dev.absolutelr.system.phone.Island]) its place is not of the strip, and Android gives those
 * touches to whoever is below, as if LR were not there.
 *
 * It stays out of the way with the phone lying down, or with the status bar hidden by an app: there HyperOS answers as always. With the phone
 * locked it is there too, if the person wants it: what is private stays hidden and what needs the phone open asks for the lock first
 * ([Lock][dev.absolutelr.system.phone.Lock]). And as it does not leave with the lock, it does not have to come back after it: the first gesture is its own.
 */
@SuppressLint("ViewConstructor")
class PanelWindow(private val service: AccessibilityService, private val app: App, private val placed: (Place) -> Unit) : Host {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val lock = app.lock
    private val scope = CoroutineScope(AndroidUiDispatcher.Main + SupervisorJob())
    private val density get() = service.resources.displayMetrics.density
    private val slop = ViewConfiguration.get(service).scaledTouchSlop

    private var awake = service.getSystemService(PowerManager::class.java).isInteractive
    private var strip: Strip? = null
    private var frame: Frame? = null
    private var shown = false
    /** Android can blur what is behind (battery saver and some versions of HyperOS turn it off): without it, the panel is more solid. */
    private var blur by mutableStateOf(false)
    private val blurNews = Consumer<Boolean> { blur = it; if (shown) haze(stage.now) }
    private val deck = Deck(app, this)
    private val look get() = app.prefs.look.value

    private var high = wm.currentWindowMetrics.bounds.height() * 0.40f
    private val stage = Stage(scope, { high }, ::moved, ::rested)

    init {
        blur = wm.isCrossWindowBlurEnabled
        wm.addCrossWindowBlurEnabledListener(blurNews)
        scope.launch { app.prefs.look.map { Triple(it.zone, it.notices, it.lock) }.distinctUntilChanged().collect { arrange() } }
        scope.launch { app.prefs.look.map { it.room to it.island }.distinctUntilChanged().collect { strip?.carve() } }
        scope.launch { app.island.there.collect { strip?.carve() } }
        // ready before the first time, in a quiet moment
        soon()
    }

    private var preparing: Job? = null

    /**
     * What the first opening needs, done before anybody asks for it: the panel itself, which is given back when memory is short, and the
     * notifications, which Android may have let go of.
     */
    private fun soon() {
        preparing?.cancel()
        preparing = scope.launch { delay(900); if (!wanted()) return@launch; if (notices()) app.notices.ready(); if (frame == null) prepare() }
    }

    private fun params(w: Int, h: Int, flags: Int, name: String) = LayoutParams(w, h, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or flags, PixelFormat.TRANSLUCENT).apply {
        layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0 // the whole screen, also under the bars of the system
        gravity = Gravity.TOP or Gravity.END
        title = name
    }

    // ------------------------------------------------------------ the strip

    private fun upright() = service.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    private fun wanted() = awake && upright() && (look.lock || !lock.look()) && look.zone != Zone.OFF
    /** The page of the notifications: only if the person gave access to them and wants it. */
    private fun notices() = look.notices && app.notices.allowed()

    /** Puts each thing where it has to be for how the phone is now. */
    fun arrange() {
        val on = wanted()
        watchBar(on)
        if (on) app.island.watch() else app.island.unwatch()
        if (!on) { takeDown(); shut(); if (!upright()) forget(); placed(Place.RESTING); return }
        val m = wm.currentWindowMetrics
        high = m.bounds.height() * 0.40f
        val tall = m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top.coerceAtLeast((24 * density).toInt())
        val wide = if (look.zone == Zone.FULL || notices()) LayoutParams.MATCH_PARENT else m.bounds.width() / 2
        // The one that is there stays there. Until 0.2.7 it was taken away and put again with every news of the phone, and a gesture that came in
        // the middle found nobody and opened the panel of HyperOS
        val old = strip
        if (old != null && old.isAttachedToWindow) {
            try {
                if (old.place.width != wide || old.place.height != tall) { old.place.width = wide; old.place.height = tall; wm.updateViewLayout(old, old.place) }
                old.carve(); placed(Place.LISTENING); listen(); return
            } catch (_: Exception) { }
        }
        takeDown()
        val s = Strip(service)
        // if Android says no, it is not listening, and it is said so; the next change of the phone tries again
        try { wm.addView(s, s.place.apply { width = wide; height = tall }); strip = s; placed(Place.LISTENING); Trail.add("strip there, $wide×$tall", "franja puesta"); listen() } catch (e: Exception) { Log.e(TAG, "no place for the strip", e); app.diary.fault("al poner la franja del gesto", e); placed(Place.FAILED) }
    }

    private fun takeDown() {
        looking?.cancel()
        val s = strip ?: return
        strip = null
        try { wm.removeViewImmediate(s) } catch (_: Exception) { }
        Trail.add("strip gone", "franja fuera")
    }

    fun screen(on: Boolean, present: Boolean) {
        awake = on
        lock.screen(on, present)
        if (!on) { shut(); app.notices.forget() } else if (present) app.notices.changed()
        arrange()
        if (on) soon()
        Trail.add("screen ${if (on) "on" else "off"}, unlocked $present, locked ${lock.on.value}, strip ${strip != null}", if (!on) "pantalla apagada" else if (present) "desbloqueado" else if (lock.on.value) "pantalla encendida, bloqueado" else "pantalla encendida")
    }

    private inner class Strip(c: Context) : View(c) {
        val place = params(0, 0, LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL, "LR Panel borde")
        private var from = 0f
        private var pulling = false
        private var speed: VelocityTracker? = null
        private var side = 0f
        /** What is left to the island, in pixels of the screen; null if the strip has all of it. */
        private var hole: IntRange? = null

        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

        override fun onAttachedToWindow() { super.onAttachedToWindow(); carve() }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(changed, l, t, r, b); if (changed) carve() }

        /** Says to Android which part of the strip takes the finger. The rest is for the windows below, and among them is the island. */
        fun carve() {
            val room = when (look.room) { IslandRoom.ALWAYS -> true; IslandRoom.NEVER -> false; IslandRoom.AUTO -> app.island.there.value }
            val next = if (room) islandPlace() else null
            val before = hole
            hole = next
            val screen = wm.currentWindowMetrics.bounds.width()
            val left = if (place.width == LayoutParams.MATCH_PARENT) 0 else screen - place.width
            val mine = Region(0, 0, screen - left, place.height)
            if (next != null) mine.op(Rect(next.first - left, 0, next.last - left, place.height), Region.Op.DIFFERENCE)
            // never null, which on some versions leaves the last one that there was
            rootSurfaceControl?.setTouchableRegion(mine)
            span = islandPlace().let { "de ${it.first} a ${it.last}, en una pantalla de $screen" }
            if (next != before) Log.i(TAG, if (next == null) "strip whole" else "strip leaves ${next.first}..${next.last} of $screen to the island")
        }

        val away: Boolean get() = place.flags and LayoutParams.FLAG_NOT_TOUCHABLE != 0

        fun let(through: Boolean) {
            val flags = if (through) place.flags or LayoutParams.FLAG_NOT_TOUCHABLE else place.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            if (flags == place.flags || !isAttachedToWindow) return
            Trail.add("strip ${if (through) "lets through" else "listens"}", if (through) "franja apartada: una app oculta la barra" else "franja atenta")
            place.flags = flags
            try { wm.updateViewLayout(this, place) } catch (_: Exception) { }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN && hidden()) { step(); return false }
            // in coordinates of the screen: the strip does not move, but the finger leaves it at once
            val copy = MotionEvent.obtain(e).apply { setLocation(e.rawX, e.rawY) }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // each finger comes when it wants; the display may be resting by then
                    requestUnbufferedDispatch(e)
                    from = e.rawY; side = e.rawX; pulling = false; speed = VelocityTracker.obtain().apply { addMovement(copy) }
                    if (!shown && notices() && e.rawX < wm.currentWindowMetrics.bounds.width() / 2f) app.notices.warm()
                }
                MotionEvent.ACTION_MOVE -> {
                    speed?.addMovement(copy)
                    val dy = e.rawY - from - slop
                    if (!pulling && dy > 0) {
                        pulling = true
                        if (look.haptics) performHapticFeedback(HapticFeedbackConstants.GESTURE_START)
                        if (!shown) stage.startAt(notices() && e.rawX < wm.currentWindowMetrics.bounds.width() / 2f)
                        // closing and caught on the way: it goes on from where it is, without a jump
                        from += -stage.now * high
                        show()
                        // Android did not give it a window: this finger has nothing to pull, and the movement must not be left waiting for it
                        if (!shown) { pulling = false; from = Float.POSITIVE_INFINITY }
                    }
                    if (pulling) stage.hold((e.rawY - from - slop) / high)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val cancelled = e.actionMasked == MotionEvent.ACTION_CANCEL
                    if (cancelled) Trail.add("the system took the finger away at ${stage.now}", "el sistema se llevó el dedo")
                    val v = speed?.run { addMovement(copy); computeCurrentVelocity(1000); yVelocity } ?: 0f
                    speed?.recycle(); speed = null
                    // it pulled nothing: if it was in the place of the island, the island was there and nobody had said so. This touch is lost; the next one is its own
                    if (!pulling && hole == null && look.room == IslandRoom.AUTO && side.toInt() in islandPlace()) app.island.touched()
                    if (pulling) go(Pull.opens(stage.now, v / density, cancelled), v)
                    // a tap over an app that hides the bar and is seen over the lock (the camera): it was for that app, and so are the next ones
                    else if (!barVisible()) step()
                    pulling = false
                }
            }
            copy.recycle()
            return true
        }
    }

    /** Around the camera, which is where HyperOS puts it. */
    private fun islandPlace(): IntRange = wm.currentWindowMetrics.let { m -> IslandSigns.place(m.bounds.width(), m.windowInsets.displayCutout?.boundingRectTop?.takeIf { !it.isEmpty }?.centerX(), look.island) }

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
        // only a help: without it the panel works the same, see [step]
        val c = try { app.createDisplayContext(app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)).createWindowContext(LayoutParams.TYPE_APPLICATION_OVERLAY, null) } catch (_: Exception) { return }
        val w = c.getSystemService(WindowManager::class.java)
        val v = object : View(c) {
            override fun onApplyWindowInsets(i: WindowInsets): WindowInsets { post { listen() }; return super.onApplyWindowInsets(i) }
        }
        val p = LayoutParams(1, 1, LayoutParams.TYPE_APPLICATION_OVERLAY, HIDDEN or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply { fitInsetsTypes = 0; gravity = Gravity.TOP or Gravity.START; title = "LR Panel aviso" }
        try { w.addView(v, p); probe = w to v } catch (_: Exception) { }
    }

    /** Nobody said that the bar had hidden: this touch is lost, but the ones that follow reach the app. */
    private fun step() {
        val s = strip ?: return
        s.let(through = true)
        looking?.cancel()
        looking = scope.launch { delay(if (lock.look()) 4000 else 250); listen() }
    }

    /** With the phone locked the bar may be drawn by the lock screen itself, and what Android says of it is not enough to step aside. */
    private fun hidden() = !barVisible() && !lock.look()

    private var looking: Job? = null

    /**
     * Steps aside or comes back, by how the bar is. Android tells that it changed by one way and answers how it is by another, and for a moment the second
     * may still say what was before. Until 0.2.7 it was looked at once: if that was the moment, the strip stayed aside until something else
     * changed, the first gesture opened the panel of HyperOS, and that was what brought LR back for the second one.
     */
    private fun listen() {
        val s = strip ?: return
        looking?.cancel()
        s.let(through = hidden())
        looking = scope.launch {
            for (wait in longArrayOf(60, 120, 300, 600)) { delay(wait); s.let(through = hidden()) }
            // and while it is aside it keeps looking, so that nothing can leave it there
            while (s.away) { delay(if (probe != null) 1500 else 500); s.let(through = hidden()) }
        }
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

    /**
     * A dialog, only because its window can blur what is behind it with each frame and in the same step as the drawing. The other
     * way (a flag of the window) is a trip to the system for each change: 0.1 did it in seven steps, and they were noticeable.
     */
    private inner class Frame : Dialog(service, R.style.Theme_LrSystem_Panel) {
        val owner = Owner()
        val win = window!!
        val decor: View = win.decorView
        val fluency = Fluency(win)
        val place: LayoutParams = win.attributes
        /** As fluid as the screen allows, while there is a finger or something moving. */
        private val fastest: Float = service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).let { d -> d.supportedModes.filter { it.physicalWidth == d.mode.physicalWidth }.maxOfOrNull { it.refreshRate } ?: 0f }
        private var radius = -1
        private val made = SystemClock.uptimeMillis()
        /** Just made: it is attached in the next turn. */
        val young: Boolean get() = SystemClock.uptimeMillis() - made < 1000
        private var rest: Job? = null
        var touch = 0f to 0f

        init {
            val root = object : FrameLayout(service) {
                override fun dispatchTouchEvent(e: MotionEvent): Boolean {
                    touch = e.x to e.y
                    if (e.actionMasked == MotionEvent.ACTION_DOWN) lively() else if (e.actionMasked == MotionEvent.ACTION_UP) quiet()
                    return super.dispatchTouchEvent(e)
                }
            }
            root.setViewTreeLifecycleOwner(owner)
            root.setViewTreeSavedStateRegistryOwner(owner)
            root.addView(ComposeView(service).apply { setContent { LivePanel(app, deck, stage, { blur }, over = true) } })
            setCancelable(false)
            win.setBackgroundDrawable(ColorDrawable(0))
            win.setDecorFitsSystemWindows(false)
            place.copyFrom(params(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, HIDDEN or LayoutParams.FLAG_HARDWARE_ACCELERATED or LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS, "LR Panel"))
            place.windowAnimations = 0
            win.attributes = place
            setContentView(root)
            decor.visibility = View.GONE
        }

        override fun dispatchKeyEvent(e: KeyEvent): Boolean {
            if (e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP && !e.isCanceled) this@PanelWindow.close(); return true }
            return super.dispatchKeyEvent(e)
        }

        fun update() { win.attributes = place }

        fun lively() { rest?.cancel(); if (shown && place.preferredRefreshRate != fastest) { place.preferredRefreshRate = fastest; update() } }

        /** Nothing moves and nobody touches: the hole does not need every refresh that the screen can give. */
        fun quiet() { rest?.cancel(); rest = scope.launch { delay(2600); if (shown && place.preferredRefreshRate != 0f) { place.preferredRefreshRate = 0f; update() } } }
        fun still() { rest?.cancel() }
        fun willBeLively() { place.preferredRefreshRate = fastest }

        fun haze(p: Float) {
            val k = if (blur) p.coerceIn(0f, 1f) else 0f
            if (look.smooth) {
                if (place.blurBehindRadius != 0) { place.blurBehindRadius = 0; place.flags = place.flags and LayoutParams.FLAG_BLUR_BEHIND.inv(); update() }
                val r = (k * BLUR).roundToInt()
                if (r != radius) { radius = r; win.setBackgroundBlurRadius(r) }
            } else {
                if (radius > 0) win.setBackgroundBlurRadius(0)
                radius = 0
                val r = (k * 6).roundToInt() * 14
                if (r != place.blurBehindRadius) {
                    place.flags = if (r > 0) place.flags or LayoutParams.FLAG_BLUR_BEHIND else place.flags and LayoutParams.FLAG_BLUR_BEHIND.inv()
                    place.blurBehindRadius = r
                    update()
                }
            }
        }
    }

    private fun prepare(): Frame? {
        frame?.let { f ->
            if (f.decor.isAttachedToWindow || f.young) return f
            // Android took its window away: it is made again, instead of pulling on something that is not there
            Trail.add("the window of the panel was gone", "la ventana del panel no estaba: se hizo otra")
            shown = false; forget()
        }
        return try { Frame().also { it.owner.go(Lifecycle.State.CREATED); it.show(); frame = it } } catch (e: Exception) { Log.w(TAG, "no window for the panel", e); Trail.add("no window for the panel", "Android no dio la ventana del panel"); null }
    }

    /** Lets go of the panel to give its memory back. The next time it is made again. */
    fun forget() {
        val f = frame ?: return
        if (shown) return
        frame = null
        f.owner.go(Lifecycle.State.DESTROYED)
        try { f.dismiss() } catch (_: Exception) { }
    }

    private fun show() {
        val f = prepare() ?: return
        f.fluency.begin()
        if (shown) return
        val begun = System.nanoTime()
        shown = true
        Trail.add("comes", if (stage.onNotices) "se abre en notificaciones" else "se abre en controles")
        f.decor.visibility = View.VISIBLE
        f.willBeLively()
        f.update()
        f.owner.go(Lifecycle.State.RESUMED)
        app.phone.watch(); app.media.watch(); if (notices()) app.notices.watch()
        f.decor.doOnPreDraw { f.fluency.started(((System.nanoTime() - begun) / 1_000_000).toInt()) }
    }

    private fun hide() {
        val f = frame ?: return
        if (!shown) return
        shown = false
        Trail.add("gone", "cerrado")
        f.still()
        f.haze(0f)
        f.owner.go(Lifecycle.State.CREATED)
        f.decor.visibility = View.GONE
        f.place.flags = f.place.flags or HIDDEN
        f.place.preferredRefreshRate = 0f
        f.update()
        app.phone.unwatch(); app.media.unwatch(); app.notices.unwatch()
        gone.forEach { it() }; gone.clear()
    }

    /**
     * With the panel open, the touches and the back button are its own. While it is being pulled they are of the strip, which has
     * the finger; and once it leaves, of whatever is below, or of the strip again if somebody pulls before it is gone.
     */
    private fun focus(on: Boolean) {
        val f = frame ?: return
        val flags = if (on) f.place.flags and HIDDEN.inv() else f.place.flags or HIDDEN
        if (flags != f.place.flags) { f.place.flags = flags; f.update() }
    }

    // ------------------------------------------------------------ the movement

    /** Things that wait until the panel is no longer in the way: half closed, or gone. */
    private val leaving = mutableListOf<() -> Unit>()
    private val gone = mutableListOf<() -> Unit>()

    private fun haze(p: Float) { if (shown) frame?.haze(p) }

    private fun moved(p: Float) {
        haze(p)
        if (leaving.isNotEmpty() && !stage.open && p < 0.42f) { val l = leaving.toList(); leaving.clear(); l.forEach { it() } }
    }

    private fun rested(open: Boolean) {
        val f = frame ?: return
        f.fluency.end()
        fluid = f.fluency.read(f.decor.display?.refreshRate ?: 0f) ?: fluid
        if (open) f.quiet() else hide()
        resting?.complete(Unit); resting = null
    }

    private var resting: CompletableDeferred<Unit>? = null

    private fun calm() = Settings.Global.getFloat(service.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    private fun go(open: Boolean, velocity: Float) {
        if (!shown) return
        Log.i(TAG, "${if (open) "opens" else "closes"} from ${stage.now} at ${velocity.roundToInt()} px/s")
        // from the moment that it is going to open, the back button is its own: whoever regrets it does not wait for the end
        focus(open)
        if (open) leaving.clear()
        frame?.lively()
        frame?.fluency?.begin()
        stage.pace = look.speed
        if (calm()) { stage.jump(open); moved(stage.now); rested(open) } else stage.send(open, velocity)
    }

    /** The person may have given a permission since the last time. */
    fun refresh() { arrange() }

    fun open(notices: Boolean = false) { if (awake && !lock.look()) { if (!shown) stage.startAt(notices && notices()); show(); go(true, 0f) } }

    /** At once, without movement: the screen went off, or the phone was turned. */
    private fun shut() { if (shown) { Log.i(TAG, "shut"); leaving.clear(); focus(false); stage.jump(false); frame?.fluency?.off(); hide() } }

    override fun close() { if (shown) go(false, 0f) }

    override fun global(action: Int): Boolean = when (action) {
        // a capture without the panel in it
        AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT -> { if (shown) { gone += { scope.launch { delay(120); service.performGlobalAction(action) } }; close() } else service.performGlobalAction(action); true }
        // the one of HyperOS starts to come down when this one is half gone: they cross, instead of waiting for each other
        AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS -> { if (shown) { leaving += { service.performGlobalAction(action) }; close() } else service.performGlobalAction(action); true }
        else -> service.performGlobalAction(action)
    }

    override fun origin(): ActivityOptions? = frame?.let { f -> val d = (56 * density).toInt(); ActivityOptions.makeClipRevealAnimation(f.decor, f.touch.first.toInt() - d / 2, f.touch.second.toInt() - d / 2, d, d) }

    override fun drag(dy: Float): Float { frame?.lively(); return stage.drag(dy) }
    override fun release(velocity: Float) { if (shown) go(if (abs(velocity) > 500 * density) velocity > 0 else stage.now > 0.72f, velocity) }
    override fun slide(dx: Float, width: Float) = stage.slide(dx, width)
    override fun turn(notices: Boolean, velocity: Float) = stage.turn(notices, velocity)

    fun destroy() {
        shut()
        scope.cancel()
        wm.removeCrossWindowBlurEnabledListener(blurNews)
        watchBar(false)
        app.island.unwatch()
        takeDown()
        forget()
    }

    // ------------------------------------------------------------ measuring

    private suspend fun rest(open: Boolean) { val d = CompletableDeferred<Unit>(); resting = d; go(open, 0f); withTimeoutOrNull(3000) { d.await() } }

    /** Opens and closes the panel [cycles] times and says how it went. It has an end, and stops by itself if the screen goes off. */
    fun measure(cycles: Int, then: (Trial) -> Unit) {
        scope.launch {
            fun memory() = Debug.MemoryInfo().also(Debug::getMemoryInfo).totalPss / 1024
            prepare()?.fluency?.clear()
            val before = memory()
            var done = 0
            repeat(cycles) {
                if (!awake || lock.look()) return@repeat
                show(); rest(true); delay(260); rest(false); delay(180)
                done++
            }
            val r = frame?.let { it.fluency.read(it.decor.display?.refreshRate ?: 0f) } ?: fluid
            delay(600)
            then(Trial(done, r, before, memory()).also { trial = it })
        }
    }

    companion object {
        private const val HIDDEN = LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE
        private const val BLUR = 84f
        private const val TAG = "LrPanel"
        /** Since the panel was made, and the last test. */
        @Volatile var fluid: Fluid? = null; private set
        @Volatile var trial: Trial? = null; private set
        /** Where the place of the island was the last time that it was looked at, in words. */
        @Volatile var span: String? = null; private set
    }
}
