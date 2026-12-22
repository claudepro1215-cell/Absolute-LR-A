package dev.absolutelr.camera.phone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import dev.absolutelr.camera.store.PhotoEngine
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The bar itself: a small capsule that says which engine works, and opens into the four of them. Ordinary views, because it lives in a
 * window of its own over another app, where every millisecond of drawing is taken from the viewfinder.
 */
@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
class BarView(
    context: Context, private val engines: List<PhotoEngine>, private var engine: PhotoEngine,
    private val onPick: (PhotoEngine) -> Unit, private val onOpen: (PhotoEngine) -> Unit, private val onClose: () -> Unit,
) {
    private val c = context
    private val wm = context.getSystemService(WindowManager::class.java)
    private val prefs = context.getSharedPreferences("lr_bar", Context.MODE_PRIVATE)
    private fun dp(v: Float) = (v * c.resources.displayMetrics.density).roundToInt()

    private val ring = Ring(c)
    private val title = text(14f, WHITE, true)
    private val message = text(12.5f, 0xCCEAF3F8.toInt(), false).apply { visibility = View.GONE; setPadding(dp(14f), 0, dp(14f), dp(12f)); maxWidth = dp(236f) }
    private val list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(dp(6f), 0, dp(6f), dp(6f)) }
    private val head = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(44f); setPadding(dp(12f), 0, dp(16f), 0)
        addView(ring, LinearLayout.LayoutParams(dp(22f), dp(22f)).apply { marginEnd = dp(9f) }); addView(title)
        contentDescription = "Motor de LR"
    }
    private val root = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { setColor(GRAPHITE); cornerRadius = dp(22f).toFloat(); setStroke(dp(1f), 0x3DEAF3F8) }
        addView(head); addView(message); addView(list)
        clipToOutline = true
    }
    private val rows = LinkedHashMap<PhotoEngine, LinearLayout>()
    private var shown = false
    private var clear: Runnable? = null
    private var tap: (() -> Unit)? = null

    private val place = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START; x = prefs.getInt("x", dp(12f)); y = prefs.getInt("y", dp(150f)); setTitle("LR") }

    init {
        for (e in engines) {
            val row = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12f), dp(8f), dp(12f), dp(9f)); minimumHeight = dp(48f)
                addView(text(14f, WHITE, true).apply { text = e.label }); addView(text(11.5f, 0x99EAF3F8.toInt(), false).apply { text = SHORT[e]; maxWidth = dp(200f) })
                setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); engine = e; paint(); collapse(); onPick(e) }
                if (e.ours) setOnLongClickListener { collapse(); onOpen(e); true }
            }
            rows[e] = row
            list.addView(row, LinearLayout.LayoutParams(dp(226f), LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2f) })
        }
        list.addView(LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            fun button(t: String, f: () -> Unit) = addView(text(13f, CYAN, true).apply { text = t; gravity = Gravity.CENTER; minHeight = dp(46f); setOnClickListener { f() } }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            button("Abrir LR") { collapse(); onOpen(if (engine.ours) engine else PhotoEngine.REALIST) }
            button("Quitar barra") { onClose() }
        }, LinearLayout.LayoutParams(dp(226f), LinearLayout.LayoutParams.WRAP_CONTENT))
        head.setOnTouchListener(Drag())
        message.setOnClickListener { val f = tap; quiet(); f?.invoke() }
        paint()
    }

    private fun text(size: Float, color: Int, strong: Boolean) = TextView(c).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color); typeface = Typeface.create(if (strong) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
    }

    private fun paint() {
        title.text = engine.label
        ring.on = engine.ours
        for ((e, r) in rows) r.background = if (e == engine) GradientDrawable().apply { setColor(TITANIUM); cornerRadius = dp(16f).toFloat(); setStroke(dp(1.2f), CYAN) } else null
    }

    fun show() { if (!shown) runCatching { wm.addView(root, place); shown = true }.onFailure { android.util.Log.w("LrBar", "window", it) } }
    fun hide() { if (shown) { shown = false; collapse(); runCatching { wm.removeView(root) } } }
    fun collapse() { list.visibility = View.GONE }

    /** A line under the capsule for a few seconds. [then]: what touching it does. */
    fun say(t: String, then: (() -> Unit)? = null) {
        message.text = t; message.visibility = View.VISIBLE; tap = then
        clear?.let { root.removeCallbacks(it) }
        clear = Runnable { quiet() }.also { root.postDelayed(it, if (then != null) 12_000L else 5_000L) }
    }
    private fun quiet() { message.visibility = View.GONE; tap = null }

    /** Real progress of the photo being developed, or null when there is none. */
    fun progress(p: Float?) { ring.progress = p; title.text = if (p == null) engine.label else "${engine.label} · ${(p * 100).roundToInt()} %" }

    /** One finger on the capsule: a tap opens it, a drag moves it. */
    private inner class Drag : View.OnTouchListener {
        private var x0 = 0f; private var y0 = 0f; private var px = 0; private var py = 0; private var moved = false
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; px = place.x; py = place.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - x0; val dy = e.rawY - y0
                    if (!moved && abs(dx) + abs(dy) > dp(10f)) moved = true
                    if (moved && shown) {
                        val b = wm.currentWindowMetrics.bounds
                        place.x = (px + dx).roundToInt().coerceIn(0, (b.width() - root.width).coerceAtLeast(0)); place.y = (py + dy).roundToInt().coerceIn(0, (b.height() - root.height).coerceAtLeast(0))
                        wm.updateViewLayout(root, place)
                    }
                }
                MotionEvent.ACTION_UP -> if (moved) prefs.edit().putInt("x", place.x).putInt("y", place.y).apply() else { v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); quiet(); list.visibility = if (list.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
            }
            return true
        }
    }

    /** The ring of LR: thin when the phone's camera works alone, lit when LR takes part, closing with the real progress. */
    private class Ring(c: Context) : View(c) {
        var on = false; set(v) { field = v; invalidate() }
        var progress: Float? = null; set(v) { field = v; invalidate() }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        override fun onDraw(k: Canvas) {
            val s = width * 0.11f; val r = width / 2f - s
            p.strokeWidth = s
            val q = progress
            p.color = if (q != null) 0x40EAF3F8 else if (on) CYAN else 0x99EAF3F8.toInt()
            k.drawCircle(width / 2f, height / 2f, r, p)
            if (q != null) { p.color = CYAN; k.drawArc(width / 2f - r, height / 2f - r, width / 2f + r, height / 2f + r, -90f, 360f * q.coerceIn(0.02f, 1f), false, p) }
        }
    }

    private companion object {
        val GRAPHITE = Color.parseColor("#F0080B10")
        val TITANIUM = Color.parseColor("#18212B")
        val CYAN = Color.parseColor("#56CFE1")
        val WHITE = Color.parseColor("#EAF3F8")
        val SHORT = mapOf(
            PhotoEngine.ORIGINAL to "La cámara del teléfono, sin cambios",
            PhotoEngine.REALIST to "Color y luz como eran",
            PhotoEngine.MAX to "Más cuadros y más tiempo",
            PhotoEngine.FUSION to "Lo más fiable de las dos",
        )
    }
}
