package dev.absolutelr.mc.controls

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import dev.absolutelr.mc.core.controls.Act
import dev.absolutelr.mc.core.controls.Bindings
import dev.absolutelr.mc.core.controls.GameInput
import dev.absolutelr.mc.core.controls.GameKey
import dev.absolutelr.mc.core.controls.Layout
import dev.absolutelr.mc.core.controls.MoveStyle
import dev.absolutelr.mc.core.controls.Placer
import dev.absolutelr.mc.core.controls.Preset
import dev.absolutelr.mc.core.controls.Presets
import dev.absolutelr.mc.core.controls.Screen
import dev.absolutelr.mc.core.controls.TouchEngine
import dev.absolutelr.mc.core.controls.TouchHost
import dev.absolutelr.mc.design.Hues
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The screen of the game without the game: shows a profile exactly where it will be, and lets it be rearranged or tried. Trying uses
 * the same engine as playing; what it would send to Minecraft is reported in words through [onTry].
 */
@SuppressLint("ViewConstructor")
class EditorView(context: Context) : View(context), GameInput, TouchHost {
    var onSelect: (Act?) -> Unit = {}
    var onEdit: (Layout) -> Unit = {}
    var onTry: (String) -> Unit = {}
    var onDrag: (Boolean) -> Unit = {}

    private val dp = resources.displayMetrics.density
    private val main = Handler(Looper.getMainLooper())
    private val painter = ControlPainter(dp)
    private val engine = TouchEngine(this, this)
    private var layout = Presets.of(Preset.CUSTOM)
    private var screen = Screen(1, 1, dp)
    private var selected: Act? = null
    private var trying = false
    private var playing = true

    /** Hidden controls are shown, faint, so that they can be brought back. */
    private var showHidden = true

    fun show(layout: Layout, selected: Act?, trying: Boolean, playing: Boolean) {
        val rebuild = layout != this.layout || trying != this.trying || playing != this.playing || engine.count == 0
        this.layout = layout; this.selected = selected; this.trying = trying; this.playing = playing
        if (rebuild) rebuild()
        invalidate()
    }

    private fun rebuild() {
        if (width == 0) return
        val cut = if (Build.VERSION.SDK_INT >= 30) rootWindowInsets?.getInsets(WindowInsets.Type.displayCutout()) else null
        screen = Screen(width, height, dp, cut?.left ?: 0, cut?.top ?: 0, cut?.right ?: 0, cut?.bottom ?: 0)
        engine.setup(if (trying || !showHidden) layout else layout.copy(items = layout.items.map { it.copy(visible = true) }), screen)
        engine.setPlaying(playing)
        engine.setHotbarUnit(if (trying && playing) unit() else 0f)
        painter.build(engine)
        held.clear(); say()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = rebuild()
    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets { rebuild(); invalidate(); return super.onApplyWindowInsets(insets) }

    val overlaps: List<Pair<Act, Act>> get() = if (width == 0) emptyList() else Placer.overlaps(layout, screen)
    val area: Screen get() = screen

    /** The game's interface at its automatic size. */
    private fun unit() = minOf(width / 320, height / 240).coerceAtLeast(1).toFloat()

    // ---- Drawing ----

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp }
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * dp; pathEffect = DashPathEffect(floatArrayOf(5 * dp, 4 * dp), 0f) }

    override fun onDraw(c: Canvas) {
        backdrop(c)
        for (i in 0 until engine.count) {
            if (!engine.shown(i)) continue
            val item = layout.item(engine.act(i)) ?: continue
            painter.draw(c, engine, i, if (item.visible) engine.opacity(i) else 0.16f)
            if (item.act == Act.MOVE && layout.move != MoveStyle.DPAD) painter.drawKnob(c, if (engine.stickOn) engine.knobX else engine.x(i), if (engine.stickOn) engine.knobY else engine.y(i), engine.r(i) * 0.43f, engine.opacity(i), engine.stickOn)
            if (!item.visible) { dash.color = Hues.FAINT; c.drawCircle(engine.x(i), engine.y(i), engine.r(i) * 1.12f, dash) }
            if (!trying && item.act == selected) frame(c, engine.x(i), engine.y(i), engine.r(i))
        }
    }

    /** Corners around what is being edited, and its distance to the edges it is tied to. */
    private fun frame(c: Canvas, x: Float, y: Float, r: Float) {
        line.color = Hues.COPPER; line.strokeWidth = 2 * dp
        val m = r + 7 * dp; val k = m * 0.42f
        for (sx in SIGNS) for (sy in SIGNS) { c.drawLine(x + sx * m, y + sy * m, x + sx * (m - k), y + sy * m, line); c.drawLine(x + sx * m, y + sy * m, x + sx * m, y + sy * (m - k), line) }
        line.strokeWidth = dp
        dash.color = Hues.COPPER
        val item = layout.item(selected!!) ?: return
        when (item.h) { dev.absolutelr.mc.core.controls.Side.START -> c.drawLine(screen.left.toFloat(), y, x - m, y, dash); dev.absolutelr.mc.core.controls.Side.END -> c.drawLine(x + m, y, (screen.width - screen.right).toFloat(), y, dash); else -> Unit }
        when (item.v) { dev.absolutelr.mc.core.controls.Side.START -> c.drawLine(x, screen.top.toFloat(), x, y - m, dash); dev.absolutelr.mc.core.controls.Side.END -> c.drawLine(x, y + m, x, (screen.height - screen.bottom).toFloat(), dash); else -> Unit }
    }

    /** Sky, ground, crosshair and hotbar: what the controls must leave free. Nothing here is from Minecraft. */
    private fun backdrop(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(0xFF1B2638.toInt())
        fill.color = 0xFF131B2A.toInt(); c.drawRect(0f, h * 0.56f, w, h, fill)
        fill.color = 0xFF0F1522.toInt(); c.drawRect(0f, h * 0.74f, w, h, fill)
        line.color = 0x66F2F4FA
        if (!playing) { val iw = 176 * unit(); val ih = 166 * unit(); fill.color = 0x33F2F4FA; c.drawRect(w / 2 - iw / 2, h / 2 - ih / 2, w / 2 + iw / 2, h / 2 + ih / 2, fill); return }
        c.drawLine(w / 2 - 9 * dp, h / 2, w / 2 + 9 * dp, h / 2, line); c.drawLine(w / 2, h / 2 - 9 * dp, w / 2, h / 2 + 9 * dp, line)
        val u = unit(); val left = w / 2 - 91 * u; val top = h - 22 * u
        fill.color = 0x55000000; c.drawRect(left, top, left + 182 * u, h, fill)
        for (i in 0..9) c.drawLine(left + i * 182 * u / 9, top, left + i * 182 * u / 9, h, line)
        c.drawLine(left, top, left + 182 * u, top, line)
    }

    // ---- Editing ----

    private var grabX = 0f; private var grabY = 0f
    private var startX = 0f; private var startY = 0f
    private var dragging = false
    private var spread = 0f
    private var sizeBefore = 0f

    private fun hit(x: Float, y: Float): Int {
        var best = -1; var d = 1f
        for (i in 0 until engine.count) if (engine.shown(i)) { val n = hypot(x - engine.x(i), y - engine.y(i)) / (engine.r(i) + 6 * dp); if (n < d) { d = n; best = i } }
        return best
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (trying) { test(e); return true }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val i = hit(e.x, e.y)
                selected = if (i < 0) null else engine.act(i)
                onSelect(selected)
                dragging = false
                if (i >= 0) { startX = e.x; startY = e.y; grabX = e.x - engine.x(i); grabY = e.y - engine.y(i) }
                invalidate()
            }
            MotionEvent.ACTION_POINTER_DOWN -> selected?.let { a -> spread = hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0)); sizeBefore = layout.item(a)!!.size; dragging = false }
            MotionEvent.ACTION_MOVE -> selected?.let { a ->
                val item = layout.item(a) ?: return true
                if (e.pointerCount >= 2 && spread > 0) {
                    val now = hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0))
                    change(layout.with(item.copy(size = (sizeBefore * now / spread).roundToInt().toFloat().coerceIn(Layout.MIN_SIZE, Layout.MAX_SIZE))))
                } else if (spread == 0f) {
                    if (!dragging && hypot(e.x - startX, e.y - startY) > 6 * dp) { dragging = true; onDrag(true) }
                    if (dragging) change(layout.with(snap(Placer.at(item, e.x - grabX, e.y - grabY, layout, screen))))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { spread = 0f; if (dragging) { dragging = false; onDrag(false) } }
        }
        return true
    }

    /** Lines up with another control when it is within 5 dp of it, and otherwise goes by steps of 2 dp. */
    private fun snap(i: dev.absolutelr.mc.core.controls.Item): dev.absolutelr.mc.core.controls.Item {
        val others = layout.items.filter { it.act != i.act && it.visible && it.act.shows(playing) }
        fun near(v: Float, all: List<Float>) = all.minByOrNull { abs(it - v) }?.takeIf { abs(it - v) <= 5f } ?: ((v / 2).roundToInt() * 2f)
        return i.copy(dx = near(i.dx, others.filter { it.h == i.h }.map { it.dx }), dy = near(i.dy, others.filter { it.v == i.v }.map { it.dy }))
    }

    private fun change(l: Layout) { if (l == layout) return; layout = l; rebuild(); invalidate(); onEdit(l) }

    // ---- Trying ----

    private fun test(e: MotionEvent) {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> engine.down(e.getPointerId(i), e.getX(i), e.getY(i), e.eventTime)
            MotionEvent.ACTION_MOVE -> for (p in 0 until e.pointerCount) engine.move(e.getPointerId(p), e.getX(p), e.getY(p), e.eventTime)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> engine.up(e.getPointerId(i), e.eventTime)
            MotionEvent.ACTION_CANCEL -> engine.releaseAll()
        }
    }

    private val held = LinkedHashSet<String>()
    private var turned = false
    private val names = GameKey.entries.associate { it.code to words.getValue(it) } + mapOf(Bindings.ESCAPE to "Escape", Bindings.F1 to "F1", Bindings.F3 to "F3")

    private fun say() = onTry((held + if (turned) listOf("mirar") else emptyList()).joinToString(" + "))
    private fun change(code: Int, down: Boolean) { val n = names[code] ?: "tecla $code"; if (down) held += n else held -= n; say() }

    override fun key(code: Int, down: Boolean) = change(code, down)
    override fun mouse(button: Int, down: Boolean) = change(Bindings.mouse(button), down)
    private val still = Runnable { turned = false; say() }
    override fun look(dx: Float, dy: Float) { if (!turned) { turned = true; say() }; main.removeCallbacks(still); main.postDelayed(still, 180) }
    override fun cursor(x: Float, y: Float) = Unit
    override fun scroll(steps: Float) = onTry("rueda")

    private val timers = Array(TouchEngine.TIMERS) { Runnable { engine.timer(it, SystemClock.uptimeMillis()) } }
    override fun after(timer: Int, ms: Long) { main.removeCallbacks(timers[timer]); main.postDelayed(timers[timer], ms) }
    override fun cancel(timer: Int) = main.removeCallbacks(timers[timer])
    override fun redraw() = invalidate()
    override fun knob() = invalidate()
    override fun haptic(strong: Boolean) { if (layout.haptics && trying) performHapticFeedback(if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.VIRTUAL_KEY) }
    override fun special(act: Act) = onTry(act.label.lowercase())

    private companion object {
        val SIGNS = floatArrayOf(-1f, 1f)
        val words = mapOf(
            GameKey.FORWARD to "adelante", GameKey.BACK to "atrás", GameKey.LEFT to "izquierda", GameKey.RIGHT to "derecha", GameKey.JUMP to "saltar", GameKey.SNEAK to "agacharse",
            GameKey.SPRINT to "correr", GameKey.INVENTORY to "inventario", GameKey.DROP to "soltar", GameKey.SWAP to "otra mano", GameKey.CHAT to "chat", GameKey.PERSPECTIVE to "perspectiva",
            GameKey.ATTACK to "atacar", GameKey.USE to "usar", GameKey.PICK to "elegir bloque",
        ) + (1..9).associate { GameKey.entries[GameKey.SLOT1.ordinal + it - 1] to "espacio $it" }
    }
}
