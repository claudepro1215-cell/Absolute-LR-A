package dev.absolutelr.gaming.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.graphics.SweepGradient
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings.canDrawOverlays
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.absolutelr.gaming.App
import dev.absolutelr.gaming.data.Settings
import dev.absolutelr.gaming.data.Side
import dev.absolutelr.gaming.session.Live
import dev.absolutelr.gaming.ui.HorizonTheme
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Everything that LR Gaming draws over a game. Each piece is a window of its own, as small as it can be, and exists only
 * while it is used: the panel is not kept hidden, it is created when opened and destroyed when closed. None of them takes the
 * focus, because many games pause when they lose it. Main thread only.
 */
class Overlays(service: Context) {
    private val app = App.get(service)
    // a context that knows it draws over other apps: gets the real size and orientation of the screen
    private val context: Context = service.createDisplayContext(service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)).createWindowContext(LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    private val wm = context.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val density get() = context.resources.displayMetrics.density
    private fun dp(v: Float) = (v * density).roundToInt()

    val anchor = Anchor(context)
    val tools = Tools(this, app)

    private var hud: HudView? = null
    private var handle: View? = null
    private var panel: ComposeView? = null
    private var owner: Owner? = null
    private var edges = emptyList<View>()
    private var curtain: View? = null
    private var dot: View? = null
    private var live: Live? = null
    private var hudWanted = true
    private var applied: Settings? = null
    private var notice: String? = null
    private var noticeUntil = 0
    private var nextNotice = 0

    val panelOpen: Boolean get() = panel != null

    private fun params(w: Int, h: Int, extra: Int = 0, block: LayoutParams.() -> Unit = {}) = LayoutParams(w, h, LayoutParams.TYPE_APPLICATION_OVERLAY, LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or extra, PixelFormat.TRANSLUCENT).apply {
        layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0 // the whole screen, also under the bars of the system
        gravity = Gravity.TOP or Gravity.START
        block()
    }

    private fun add(v: View, p: LayoutParams): Boolean = try { wm.addView(v, p); true } catch (_: Exception) { false }
    private fun remove(v: View?) { if (v != null) try { wm.removeViewImmediate(v) } catch (_: Exception) { } }
    private fun screen(): Rect = wm.currentWindowMetrics.bounds

    // ------------------------------------------------------------ life

    fun open(l: Live) {
        live = l
        val conf = app.store.game(l.pkg)
        val s = app.store.settings.value
        hudWanted = conf.hud ?: s.hud.enabled
        tools.edges.value = conf.edges ?: s.edges
        tools.timer.value = conf.timer ?: s.timer
        nextNotice = tools.timer.value * 60
        tools.hud.value = hudWanted
    }

    /** Once per second. Out of the game nothing is shown: the overlays belong to the game, not to the phone. */
    fun update(l: Live) {
        live = l
        if (!canDrawOverlays(context)) { close(); return }
        val s = app.store.settings.value
        if (!l.inGame) { hide(); return }
        if (applied != s) { applied = s; hud?.let { remove(it) }; hud = null; remove(handle); handle = null }
        if (l.seconds >= nextNotice && nextNotice > 0) { notice = "${nextNotice / 60} min jugando"; noticeUntil = l.seconds + 7; nextNotice += tools.timer.value * 60 }
        if (l.seconds > noticeUntil) notice = null
        val showHud = (hudWanted && s.hud.items.isNotEmpty()) || notice != null
        if (showHud && hud == null) addHud(s) else if (!showHud && hud != null) { remove(hud); hud = null }
        hud?.show(l, notice)
        if (s.handle && handle == null) addHandle(s)
        if (tools.edges.value != edges.isNotEmpty()) guard(tools.edges.value)
        tools.live.value = l
    }

    fun hide() {
        closePanel(); unlock()
        remove(hud); hud = null; remove(handle); handle = null; applied = null
        guard(false); showDot(false)
    }

    fun close() { hide(); anchor.close(); live = null }

    /** Something that has to be known while playing, for a few seconds, where the HUD is. */
    fun say(text: String) { notice = text; noticeUntil = (live?.seconds ?: 0) + 7; live?.let(::update) }

    fun setTimer(minutes: Int) { nextNotice = if (minutes == 0) 0 else ((live?.seconds ?: 0) / (minutes * 60) + 1) * minutes * 60 }

    // ------------------------------------------------------------ HUD

    fun setHud(on: Boolean) { hudWanted = on; tools.hud.value = on; live?.let(::update) }

    private fun addHud(s: Settings) {
        val h = s.hud
        val v = HudView(context, h)
        val b = screen()
        val p = params(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, if (h.through) LayoutParams.FLAG_NOT_TOUCHABLE else 0) {
            alpha = h.effectiveOpacity
            title = "LR Gaming HUD"
            // from the nearest corner: when it grows, it grows inwards
            val right = h.x > 0.66f
            val middle = h.x in 0.34f..0.66f
            val low = h.y > 0.5f
            gravity = (if (middle) Gravity.CENTER_HORIZONTAL else if (right) Gravity.END else Gravity.START) or (if (low) Gravity.BOTTOM else Gravity.TOP)
            x = if (middle) ((h.x - 0.5f) * b.width()).roundToInt() else ((if (right) 1f - h.x else h.x) * b.width()).roundToInt()
            y = ((if (low) 1f - h.y else h.y) * b.height()).roundToInt()
        }
        if (!h.through) v.setOnClickListener { openPanel() }
        if (add(v, p)) hud = v
    }

    // ------------------------------------------------------------ handle

    private fun addHandle(s: Settings) {
        val left = s.handleSide == Side.LEFT
        val b = screen()
        val v = HandleView(context, left)
        val p = params(dp(24f), dp(76f)) { title = "LR Gaming acceso"; gravity = Gravity.TOP or (if (left) Gravity.START else Gravity.END); y = (s.handleY * (b.height() - dp(76f))).roundToInt() }
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var from = Point()
        var y0 = 0
        var moving = false
        val hold = Runnable { moving = true; v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); v.lit = true }
        @SuppressLint("ClickableViewAccessibility")
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { from = Point(e.rawX.toInt(), e.rawY.toInt()); y0 = p.y; moving = false; v.lit = true; main.postDelayed(hold, 450) }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - from.x
                    val dy = e.rawY - from.y
                    if (moving) { p.y = (y0 + dy).toInt().coerceIn(0, screen().height() - v.height); try { wm.updateViewLayout(v, p) } catch (_: Exception) { } } else if (hypot(dx, dy) > slop) {
                        main.removeCallbacks(hold)
                        // a swipe inwards opens it, like the edge panels people already know
                        if ((if (left) dx else -dx) > slop && abs(dx) > abs(dy)) { v.lit = false; openPanel() }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(hold)
                    v.lit = false
                    if (moving) { val y = p.y.toFloat() / (screen().height() - v.height).coerceAtLeast(1); app.store.settings { it.copy(handleY = y.coerceIn(0f, 1f)) }; applied = app.store.settings.value } else if (e.actionMasked == MotionEvent.ACTION_UP && hypot(e.rawX - from.x, e.rawY - from.y) <= slop) openPanel()
                }
            }
            true
        }
        if (add(v, p)) handle = v
    }

    // ------------------------------------------------------------ panel

    private class Owner : LifecycleOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
        fun start() { saved.performRestore(null); registry.currentState = Lifecycle.State.RESUMED }
        fun stop() { registry.currentState = Lifecycle.State.DESTROYED }
    }

    fun togglePanel() { if (panel != null) tools.closing.value = true else openPanel() }

    fun openPanel() {
        if (panel != null || curtain != null || !canDrawOverlays(context)) return
        val l = live ?: return
        tools.refresh(l)
        val o = Owner().also { it.start() }
        val v = ComposeView(context).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent { HorizonTheme(app.store.settings.value.reducedMotion) { Panel(tools) { closePanel() } } }
        }
        if (add(v, params(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT) { title = "LR Gaming panel" })) { panel = v; owner = o } else o.stop()
    }

    fun closePanel() {
        val v = panel ?: return
        panel = null
        remove(v)
        owner?.stop(); owner = null
        tools.closing.value = false
    }

    // ------------------------------------------------------------ touch

    /** Two strips that swallow what the palms touch, and ask Android not to start its back gesture there. */
    private fun guard(on: Boolean) {
        edges.forEach(::remove)
        edges = emptyList()
        if (!on) return
        val w = dp(18f)
        edges = listOf(Gravity.START, Gravity.END).mapNotNull { side ->
            val v = object : View(context) {
                override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(c, l, t, r, b); systemGestureExclusionRects = listOf(Rect(0, 0, width, height)) }
            }
            @SuppressLint("ClickableViewAccessibility")
            v.setOnTouchListener { _, _ -> true }
            v.takeIf { add(it, params(w, LayoutParams.MATCH_PARENT) { gravity = Gravity.TOP or side; title = "LR Gaming bordes" }) }
        }
        // the handle must stay above
        handle?.let { remove(it); handle = null }
    }

    /** The game stays on screen and nothing touches it, until the ring is held. */
    fun lock() {
        closePanel()
        if (curtain != null) return
        val v = CurtainView(context) { unlock() }
        if (add(v, params(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT) { title = "LR Gaming bloqueo" })) curtain = v
    }

    private fun unlock() { remove(curtain); curtain = null }

    fun showDot(on: Boolean) {
        remove(dot); dot = null
        tools.dot.value = on
        if (!on) return
        val v = object : View(context) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: Canvas) { val x = width / 2f; p.color = 0xFF030102.toInt(); c.drawCircle(x, x, x, p); p.color = 0xFFFF4A44.toInt(); c.drawCircle(x, x, x * 0.62f, p) }
        }
        if (add(v, params(dp(7f), dp(7f), LayoutParams.FLAG_NOT_TOUCHABLE) { gravity = Gravity.CENTER; alpha = 0.8f; title = "LR Gaming punto" })) dot = v
    }
}

/** A piece of the hole coming out of the edge: small, still, and recognisable. */
@SuppressLint("ViewConstructor")
private class HandleView(context: Context, private val left: Boolean) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var lit = false; set(v) { field = v; invalidate() }

    // swiping from here must open the panel, not go back
    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(c, l, t, r, b); systemGestureExclusionRects = listOf(Rect(0, 0, width, height)) }

    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val x = if (left) -7f * d else width + 7f * d
        val y = height / 2f
        val r = 19f * d
        p.style = Paint.Style.FILL; p.shader = null
        p.color = 0xD9030102.toInt()
        c.drawCircle(x, y, r, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = (if (lit) 3f else 2f) * d
        p.shader = SweepGradient(x, y, intArrayOf(0xFF8E0814.toInt(), 0xFFFF4A44.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF4A44.toInt(), 0xFF8E0814.toInt()), if (left) floatArrayOf(0f, 0.7f, 0.86f, 0.95f, 1f) else floatArrayOf(0f, 0.4f, 0.62f, 0.8f, 1f))
        p.alpha = if (lit) 255 else 170
        c.drawCircle(x, y, r, p)
        p.alpha = 255
    }
}

/** Swallows every touch. Holding the ring for a moment ends it. */
@SuppressLint("ViewConstructor")
private class CurtainView(context: Context, private val onEnd: () -> Unit) : View(context) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val font = androidx.core.content.res.ResourcesCompat.getFont(context, dev.absolutelr.gaming.R.font.saira_medium)
    private var since = 0L
    private var shownAt = System.currentTimeMillis()
    private val cx get() = width / 2f
    private val cy get() = height - 58f * d

    init { contentDescription = "Toques bloqueados. Mantené presionado el anillo para volver a jugar" }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { shownAt = System.currentTimeMillis(); if (hypot(e.x - cx, e.y - cy) < 46f * d) since = shownAt; invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { since = 0L; invalidate() }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        val now = System.currentTimeMillis()
        // the instructions fade so as not to cover the game; any touch brings them back
        val fresh = (1f - (now - shownAt - 2600) / 500f).coerceIn(0f, 1f)
        val a = maxOf(0.22f, fresh)
        val r = 20f * d
        p.shader = null; p.style = Paint.Style.FILL; p.color = 0xFF030102.toInt(); p.alpha = (200 * a).toInt()
        c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = 0xFFFFA39B.toInt(); p.alpha = (150 * a).toInt()
        c.drawCircle(cx, cy, r, p)
        if (since > 0) {
            val k = ((now - since) / 750f).coerceIn(0f, 1f)
            p.color = 0xFFFFFFFF.toInt(); p.strokeWidth = 3f * d
            c.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * k, false, p)
            if (k >= 1f) { performHapticFeedback(HapticFeedbackConstants.CONFIRM); post(onEnd); return }
        }
        if (fresh > 0f) {
            p.style = Paint.Style.FILL; p.typeface = font; p.textSize = 15f * d; p.textAlign = Paint.Align.CENTER; p.color = 0xFFFBF4F2.toInt(); p.alpha = (255 * fresh).toInt()
            p.setShadowLayer(6f * d, 0f, 0f, 0xFF000000.toInt())
            c.drawText("Toques bloqueados. Mantené presionado para seguir jugando", cx, cy - 32f * d, p)
            p.clearShadowLayer()
        }
        if (since > 0 || fresh > 0f) postInvalidateOnAnimation()
    }
}
