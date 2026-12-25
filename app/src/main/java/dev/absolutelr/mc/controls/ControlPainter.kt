package dev.absolutelr.mc.controls

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import dev.absolutelr.mc.core.controls.Act
import dev.absolutelr.mc.core.controls.MoveStyle
import dev.absolutelr.mc.core.controls.TouchEngine
import dev.absolutelr.mc.design.Glyphs
import dev.absolutelr.mc.design.Hues

/**
 * How a control looks, over the game and in the editor alike. The shapes are built once per profile, in pixels: drawing only
 * paints them, without creating anything.
 */
class ControlPainter(private val density: Float) {
    private class Shape(val act: Act, val x: Float, val y: Float, val r: Float) {
        val plate = Path()
        val glyph = Path()
        val stroke = (r * 0.12f)
    }

    private val shapes = ArrayList<Shape>()
    private val cells = Array(9) { Path() }
    private val arrows = Array(4) { Path() }
    private var padX = 0f; private var padY = 0f; private var padR = 0f
    private val centre = Path()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.25f * density; color = Hues.TEXT }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.MITER; color = Hues.TEXT }

    /** A square with soft corners and one of them cut at 45 degrees, as the foot of the mark. */
    private fun plate(p: Path, x: Float, y: Float, r: Float) {
        p.rewind()
        val c = r * 0.36f; val cut = r * 0.62f
        val b = RectF(x - r, y - r, x + r, y + r)
        p.moveTo(b.left + c, b.top)
        p.lineTo(b.right - c, b.top); p.quadTo(b.right, b.top, b.right, b.top + c)
        p.lineTo(b.right, b.bottom - cut); p.lineTo(b.right - cut, b.bottom)
        p.lineTo(b.left + c, b.bottom); p.quadTo(b.left, b.bottom, b.left, b.bottom - c)
        p.lineTo(b.left, b.top + c); p.quadTo(b.left, b.top, b.left + c, b.top)
        p.close()
    }

    fun build(e: TouchEngine) {
        shapes.clear(); padR = 0f
        for (i in 0 until e.count) {
            val s = Shape(e.act(i), e.x(i), e.y(i), e.r(i))
            if (s.act == Act.MOVE) pad(s.x, s.y, s.r) else {
                plate(s.plate, s.x, s.y, s.r)
                val g = s.r * 1.12f
                Glyphs.path(Glyphs.of(s.act), s.x - g / 2, s.y - g / 2, g, into = s.glyph)
            }
            shapes += s
        }
    }

    private fun pad(x: Float, y: Float, r: Float) {
        padX = x; padY = y; padR = r
        val step = r * 2 / 3f
        val half = step / 2 - 1.5f * density
        for (i in 0 until 9) {
            val cx = x + (i % 3 - 1) * step; val cy = y + (i / 3 - 1) * step
            cells[i].rewind()
            cells[i].addRoundRect(cx - half, cy - half, cx + half, cy + half, half * 0.3f, half * 0.3f, Path.Direction.CW)
        }
        val g = step * 0.5f
        val up = "M4 16L12 8L20 16"; val down = "M4 8L12 16L20 8"; val left = "M16 4L8 12L16 20"; val right = "M8 4L16 12L8 20"
        for ((i, d) in listOf(up, down, left, right).withIndex()) {
            val cx = x + (if (i == 2) -step else if (i == 3) step else 0f); val cy = y + (if (i == 0) -step else if (i == 1) step else 0f)
            arrows[i].rewind(); Glyphs.path(d, cx - g / 2, cy - g / 2, g, into = arrows[i])
        }
        centre.rewind(); Glyphs.path("M12 4L20 12L12 20L4 12Z", x - g / 2, y - g / 2, g, into = centre)
    }

    private fun paint(p: Paint, color: Int, alpha: Float) { p.color = color; p.alpha = (alpha * 255).toInt().coerceIn(0, 255) }

    /** Everything but the thumb of the stick, which moves on its own layer. */
    fun draw(c: Canvas, e: TouchEngine) {
        for (i in shapes.indices) if (e.shown(i)) draw(c, e, i, e.opacity(i))
    }

    fun draw(c: Canvas, e: TouchEngine, i: Int, alpha: Float) {
        val s = shapes[i]
        if (s.act == Act.MOVE) { if (e.layout.move == MoveStyle.DPAD) drawPad(c, e, alpha) else drawStick(c, e, alpha); return }
        val pressed = e.pressed(i); val locked = e.locked(i)
        paint(fill, if (pressed || locked) Hues.ACCENT else Hues.BLACK, if (pressed) alpha else if (locked) alpha * 0.8f else alpha * 0.62f)
        c.drawPath(s.plate, fill)
        paint(line, Hues.TEXT, alpha * (if (pressed || locked) 0.9f else 0.38f)); c.drawPath(s.plate, line)
        paint(ink, Hues.TEXT, (alpha * 1.35f).coerceAtMost(1f)); ink.strokeWidth = s.stroke
        c.drawPath(s.glyph, ink)
    }

    private fun drawPad(c: Canvas, e: TouchEngine, alpha: Float) {
        val w = e.walking
        for (n in 0 until 9) {
            val bits = (if (n / 3 == 0) TouchEngine.UP else if (n / 3 == 2) TouchEngine.DOWN else 0) or (if (n % 3 == 0) TouchEngine.LEFTWARD else if (n % 3 == 2) TouchEngine.RIGHTWARD else 0)
            val corner = n % 3 != 1 && n / 3 != 1
            // The corners show up while walking forward or back, which is when they are useful.
            if (corner && !(w and (TouchEngine.UP or TouchEngine.DOWN) != 0 && bits and w and (TouchEngine.UP or TouchEngine.DOWN) != 0)) continue
            val on = if (n == 4) e.padCentre else w == bits
            paint(fill, if (on) Hues.ACCENT else Hues.BLACK, if (on) alpha else alpha * 0.62f); c.drawPath(cells[n], fill)
            paint(line, Hues.TEXT, alpha * (if (on) 0.9f else 0.38f)); c.drawPath(cells[n], line)
        }
        paint(ink, Hues.TEXT, (alpha * 1.35f).coerceAtMost(1f)); ink.strokeWidth = padR * 0.055f
        for (a in arrows) c.drawPath(a, ink)
        c.drawPath(centre, ink)
    }

    private fun drawStick(c: Canvas, e: TouchEngine, alpha: Float) {
        val free = e.layout.move == MoveStyle.FREE_STICK
        val x = if (free && e.stickOn) e.stickX else padX; val y = if (free && e.stickOn) e.stickY else padY
        paint(fill, Hues.BLACK, alpha * 0.5f); c.drawCircle(x, y, padR, fill)
        paint(line, Hues.TEXT, alpha * 0.45f); c.drawCircle(x, y, padR, line)
        // Where running starts.
        if (e.layout.sprintByPushing) { paint(line, Hues.ACCENT_TEXT, alpha * 0.9f); c.drawArc(x - padR, y - padR, x + padR, y + padR, 235f, 70f, false, line) }
    }

    fun drawKnob(c: Canvas, x: Float, y: Float, r: Float, alpha: Float, on: Boolean) {
        paint(fill, if (on) Hues.ACCENT else Hues.RAISED, alpha); c.drawCircle(x, y, r, fill)
        paint(line, Hues.TEXT, alpha * 0.7f); c.drawCircle(x, y, r, line)
    }

    val stickRadius get() = padR
    val stickX get() = padX
    val stickY get() = padY
}
