package dev.absolutelr.gaming.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import androidx.core.content.res.ResourcesCompat
import dev.absolutelr.gaming.R
import dev.absolutelr.gaming.ai.Phase
import dev.absolutelr.gaming.data.HudConfig
import dev.absolutelr.gaming.data.HudItem
import dev.absolutelr.gaming.data.HudLayout
import dev.absolutelr.gaming.session.Live
import dev.absolutelr.gaming.session.temperature
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/** One cell of the HUD, already in words. [state]: 0 normal, 1 attention, 2 problem. */
class HudCell(val item: HudItem, val label: String, val value: String, val state: Int)

object HudText {
    /** What cannot be measured is shown as a dash: a HUD never fills a gap. */
    fun cells(c: HudConfig, l: Live): List<HudCell> = c.items.filter { it != HudItem.GRAPH }.map { i ->
        val v = l.vitals
        fun pct(x: Float?) = x?.let { "${it.roundToInt()}%" } ?: "–"
        when (i) {
            HudItem.FPS -> HudCell(i, "FPS", v.fps.value?.roundToInt()?.toString() ?: "–", if (l.falling) 2 else 0)
            HudItem.LOW -> HudCell(i, "1 %", l.low?.roundToInt()?.toString() ?: "–", 0)
            HudItem.CPU -> HudCell(i, "CPU", pct(v.cpu.value), 0)
            HudItem.GPU -> HudCell(i, "GPU", pct(v.gpu.value), 0)
            HudItem.TEMP -> { val t = l.temperature.first.value; HudCell(i, "", t?.let { "${it.roundToInt()}°" } ?: "–", if ((v.thermal.value?.ordinal ?: 0) >= 2) 2 else if (t != null && t >= (l.pilot?.target ?: 43f)) 1 else 0) }
            HudItem.BATTERY -> HudCell(i, "BAT", v.level.value?.let { "$it%" } ?: "–", if (!v.charging && (v.level.value ?: 100) <= 15) 1 else 0)
            HudItem.POWER -> HudCell(i, "", v.power.value?.let { String.format(Locale.getDefault(), "%.1fW", it) } ?: "–", 0)
            HudItem.RAM -> HudCell(i, "RAM", v.ramUsed.value?.let { String.format(Locale.getDefault(), "%.1fG", it / 1_073_741_824f) } ?: "–", 0)
            HudItem.HZ -> HudCell(i, "HZ", v.hz.value?.roundToInt()?.toString() ?: "–", 0)
            HudItem.TIME -> HudCell(i, "", clock(l.seconds), 0)
            HudItem.CLOCK -> HudCell(i, "", SimpleDateFormat("H:mm", Locale.getDefault()).format(Date()), 0)
            HudItem.ENGINE -> HudCell(i, "AI", l.pilot?.let { if (it.phase == Phase.OFF || it.phase == Phase.MANUAL || it.phase == Phase.YIELDED) "–" else if (it.tune.cap > 0) "${it.tune.cap}" else "ok" } ?: "–", if (l.pilot?.phase == Phase.GUARDING) 2 else 0)
            HudItem.MODE -> HudCell(i, "", l.profile.name, 0)
            HudItem.GRAPH -> error("")
        }
    }

    fun clock(s: Int) = if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

/**
 * The HUD over the game. A plain View and not Compose: it paints a few letters once per second, and that is all the work that
 * LR Gaming should be doing while somebody plays.
 */
@SuppressLint("ViewConstructor")
class HudView(context: Context, private var config: HudConfig) : View(context) {
    private var cells = emptyList<HudCell>()
    private var frames = FloatArray(0)
    private var pace = 0f
    private var notice: String? = null
    private val unit get() = resources.displayMetrics.density * config.scale
    private val regular = ResourcesCompat.getFont(context, R.font.saira_regular)
    private val medium = ResourcesCompat.getFont(context, R.font.saira_medium)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val path = Path()

    fun configure(c: HudConfig) { config = c; requestLayout(); invalidate() }

    /** [message] takes the place of the data for a moment (the timer). */
    fun show(l: Live, message: String? = null) {
        val now = HudText.cells(config, l)
        val resized = message != notice || now.map { it.value.length } != cells.map { it.value.length }
        cells = now; frames = l.frames; pace = l.pace ?: 0f; notice = message
        if (resized) requestLayout()
        invalidate()
    }

    private val graph get() = HudItem.GRAPH in config.items
    private fun valueSize() = 15f * unit
    private fun labelSize() = 10f * unit

    /** Digits all as wide as the widest one: the text does not dance when a number changes. */
    private fun digit() = ink.measureText("8") * 1.0f
    private fun widthOf(s: String): Float { var w = 0f; val d = digit(); for (ch in s) w += if (ch.isDigit()) d else ink.measureText(ch.toString()); return w }
    private fun Canvas.fixed(s: String, x: Float, y: Float): Float {
        var at = x
        val d = digit()
        for (ch in s) { val t = ch.toString(); val w = ink.measureText(t); if (ch.isDigit()) { drawText(t, at + (d - w) / 2, y, ink); at += d } else { drawText(t, at, y, ink); at += w } }
        return at
    }

    private fun value() { ink.typeface = medium; ink.textSize = valueSize() }
    private fun label() { ink.typeface = regular; ink.textSize = labelSize() }
    private fun cellWidth(c: HudCell): Float { label(); val a = if (c.label.isEmpty()) 0f else ink.measureText(c.label) + 4f * unit; value(); return a + widthOf(c.value) }

    override fun onMeasure(w: Int, h: Int) {
        val u = unit
        val (a, b) = when {
            notice != null -> { value(); ink.measureText(notice) + 20f * u to 26f * u }
            config.layout == HudLayout.ROW -> {
                val text = cells.sumOf { cellWidth(it).toDouble() }.toFloat() + 12f * u * (cells.size - 1).coerceAtLeast(0)
                val g = if (graph) 74f * u + (if (cells.isEmpty()) 0f else 12f * u) else 0f
                text + g + 20f * u to 26f * u
            }
            else -> maxOf(cells.maxOfOrNull { cellWidth(it) } ?: 0f, if (graph) 74f * u else 0f) + 22f * u to cells.size * 20f * u + (if (graph) 30f * u else 0f) + 10f * u
        }
        setMeasuredDimension(ceil(a).toInt().coerceAtLeast(1), ceil(b).toInt().coerceAtLeast(1))
    }

    override fun onDraw(c: Canvas) {
        val u = unit
        if (cells.isEmpty() && !graph && notice == null) return
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        val r = minOf(13f * u, height / 2f)
        fill.color = if (config.contrast) 0xFF000000.toInt() else 0xE6080405.toInt()
        c.drawRoundRect(box, r, r, fill)
        notice?.let { value(); ink.color = WHITE; c.drawText(it, 10f * u, 18.4f * u, ink); return }
        if (config.layout == HudLayout.ROW) {
            var x = 10f * u
            for (cell in cells) { x = c.cell(cell, x, 18.4f * u) + 12f * u }
            if (graph) c.graph(x, 5f * u, 74f * u, 16f * u)
        } else {
            var y = 19f * u
            for (cell in cells) {
                label(); ink.color = if (config.contrast) WHITE else SOFT
                if (cell.label.isNotEmpty()) c.drawText(cell.label, 11f * u, y, ink)
                value(); ink.color = tone(cell.state)
                c.fixed(cell.value, width - 11f * u - widthOf(cell.value), y)
                y += 20f * u
            }
            if (graph) c.graph(11f * u, y - 10f * u, width - 22f * u, 22f * u)
        }
    }

    private fun Canvas.cell(cell: HudCell, x: Float, y: Float): Float {
        var at = x
        if (cell.label.isNotEmpty()) { label(); ink.color = if (config.contrast) WHITE else SOFT; drawText(cell.label, at, y, ink); at += ink.measureText(cell.label) + 4f * unit }
        value(); ink.color = tone(cell.state)
        return fixed(cell.value, at, y)
    }

    /** Frame by frame: a flat line is a fluid game, a peak is a hitch. The middle is the usual pace. */
    private fun Canvas.graph(x: Float, y: Float, w: Float, h: Float) {
        if (frames.size < 2 || pace <= 0f) { line.color = SOFT; line.strokeWidth = unit; drawLine(x, y + h / 2, x + w, y + h / 2, line); return }
        path.rewind()
        for (i in frames.indices) {
            val px = x + w * i / (frames.size - 1)
            val py = y + h - h * (frames[i] / (pace * 3f)).coerceIn(0.04f, 1f)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        line.color = if (config.contrast) WHITE else FLARE
        line.strokeWidth = 1.2f * unit
        drawPath(path, line)
    }

    private fun tone(state: Int) = when (state) { 2 -> 0xFFFFA22E.toInt(); 1 -> 0xFFFFCB7D.toInt(); else -> WHITE }

    private companion object { const val WHITE = 0xFFFBF4F2.toInt(); const val SOFT = 0xFFC9A9A5.toInt(); const val FLARE = 0xFFFF4A44.toInt() }
}
