package dev.absolutelr.camera.preview

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Follows what was touched while it, or the phone, moves: focus and exposure can stay with it.
 *
 * Works on small copies of the viewfinder ([w]×[h], ARGB), several times per second, in two steps:
 *  1. How the whole picture moved, which is how the phone moved. That alone keeps the place on a blank wall or along an edge.
 *  2. The patch most like the one that was touched, near there: shape by normalised correlation (indifferent to brightness)
 *     and colour, so it does not jump to a similar shape next to it. That is what follows a subject that moves by itself.
 * When the subject leaves, or something covers it for long, it says so.
 */
class SubjectTracker(first: IntArray, private val w: Int, private val h: Int, u: Float, v: Float) {
    /** Where the subject is now, 0..1. */
    var u = u; private set
    var v = v; private set
    /** How much it looks like what is being followed: 1 = the same. */
    var score = 1f; private set
    /** There is something to recognise at the touched point. If not, only the movement of the phone is followed. */
    val textured: Boolean

    private var luma = FloatArray(w * h)
    private var before = FloatArray(w * h)
    private val red = FloatArray(w * h)
    private val blue = FloatArray(w * h)
    private val pl = FloatArray(N * N)
    private val pr = FloatArray(N * N)
    private val pb = FloatArray(N * N)
    /** Middle of the patch, in pixels; [ox], [oy]: from there to the touched point, when that was too close to the edge. */
    private var cx: Float
    private var cy: Float
    private val ox: Float
    private val oy: Float
    /** Movement of the subject by itself, apart from the phone. */
    private var vx = 0f
    private var vy = 0f
    /** 0 = the patch is only in one place; 1 = it slides unnoticed in some direction, like an edge. */
    private var loose = 0f
    /** Steps in which the place was not known, forgotten little by little. */
    private var doubt = 0f

    init {
        planes(first)
        val x = (u * w).coerceIn(0f, w - 1f)
        val y = (v * h).coerceIn(0f, h - 1f)
        cx = inX(x)
        cy = inY(y)
        ox = x - cx
        oy = y - cy
        learn(cx.roundToInt(), cy.roundToInt(), 1f)
        textured = spread(pl) > FLAT || spread(pr) + spread(pb) > FLAT
        if (textured) loose = looseness(cx.roundToInt(), cy.roundToInt())
    }

    private fun inX(x: Float) = x.coerceIn(R.toFloat(), w - 1f - R)
    private fun inY(y: Float) = y.coerceIn(R.toFloat(), h - 1f - R)

    /** The zoom changed by [k]: everything moved away from the centre of the picture. */
    fun rescale(k: Float) {
        cx = inX(w / 2f + (cx - w / 2f) * k)
        cy = inY(h / 2f + (cy - h / 2f) * k)
        vx = 0f; vy = 0f
        // the next picture cannot be compared with one of another size
        zoomed = true
    }
    private var zoomed = false

    /** Looks for the subject in the next picture. False when it is lost. */
    fun next(argb: IntArray): Boolean {
        val t = before; before = luma; luma = t
        planes(argb)
        val sure = !zoomed && movement()
        zoomed = false
        val mx = if (sure) moveX else 0f
        val my = if (sure) moveY else 0f
        val gx = cx + mx + vx
        val gy = cy + my + vy
        if (gx < -EDGE || gy < -EDGE || gx > w - 1 + EDGE || gy > h - 1 + EDGE) return false  // out of the picture
        if (!textured) {
            score = if (sure) 1f else 0f
            if (!sure) return unsure()
            doubt = max(0f, doubt - CALM)
            place(gx, gy)
            return true
        }
        // between pixels nothing changes in a still picture: keep the exact place instead of rounding it on every step
        val ix = inX(gx).roundToInt()
        val iy = inY(gy).roundToInt()
        val reach = if (sure) REACH / 2 else REACH
        val pull = FAR + if (sure) HOLD * loose else 0f
        var bx = ix
        var by = iy
        var best = -9f
        fun look(x: Int, y: Int, step: Int) {
            if (x < R || y < R || x > w - 1 - R || y > h - 1 - R) return
            val s = likeness(x, y, step) - pull * hypot(x - gx, y - gy)
            if (s > best) { best = s; bx = x; by = y }
        }
        for (dy in -reach..reach step 2) for (dx in -reach..reach step 2) look(ix + dx, iy + dy, 2)
        val qx = bx
        val qy = by
        best = -9f
        for (dy in -2..2) for (dx in -2..2) look(qx + dx, qy + dy, 1)
        score = likeness(bx, by, 1)
        // an edge that slides, in a picture that does not say how it moved: the place is not known
        if (score < LOST || (!sure && loose > 0.6f)) {
            vx = 0f; vy = 0f
            if (sure) place(gx, gy)  // hidden, but the scene still says where it was
            return unsure()
        }
        doubt = max(0f, doubt - CALM)
        fun at(x: Int, y: Int) = likeness(x, y, 1) - pull * hypot(x - gx, y - gy)
        fun top(a: Float, b: Float, c: Float): Float { val d = a - 2 * b + c; return if (d < -1e-6f) (0.5f * (a - c) / d).coerceIn(-0.5f, 0.5f) else 0f }
        val fx = bx + if (bx > R && bx < w - 1 - R) top(at(bx - 1, by), best, at(bx + 1, by)) else 0f
        val fy = by + if (by > R && by < h - 1 - R) top(at(bx, by - 1), best, at(bx, by + 1)) else 0f
        // a patch that slides along an edge says nothing about the subject moving by itself
        val own = (1f - loose) * 0.6f
        vx = own * (fx - cx - mx)
        vy = own * (fy - cy - my)
        place(fx, fy)
        // it turns, comes closer and changes with the light: learn slowly, and only when sure
        if (score > SURE) learn(bx, by, 0.1f)
        return true
    }

    private fun unsure(): Boolean { doubt += 1f; return doubt < PATIENCE }

    private fun place(x: Float, y: Float) {
        cx = x; cy = y
        u = ((x + ox) / w).coerceIn(0f, 1f)
        v = ((y + oy) / h).coerceIn(0f, 1f)
    }

    private fun planes(argb: IntArray) {
        for (i in luma.indices) {
            val c = argb[i]
            val r = (c shr 16 and 255).toFloat()
            val g = (c shr 8 and 255).toFloat()
            val b = (c and 255).toFloat()
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            luma[i] = y; red[i] = r - y; blue[i] = b - y
        }
    }

    // ------------------------------------------------------------------ the picture

    private var moveX = 0f
    private var moveY = 0f
    private val blockX = IntArray(BLOCKS)
    private val blockY = IntArray(BLOCKS)
    private val blockAt = FloatArray(BLOCKS)      // mean of the block
    private val blockCap = FloatArray(BLOCKS)     // difference that means "it is not there"

    /**
     * How the whole picture moved since the last one: the displacement that explains most of a grid of blocks. Each block has
     * a limited say, so things that move by themselves do not decide. False if no displacement explains the picture, or if
     * several do (a few parallel edges on a blank background).
     */
    private fun movement(): Boolean {
        val per = (B + 1) * (B + 1)
        var n = 0
        for (j in 0 until ROWS) for (i in 0 until COLS) {
            // the place with most detail of each cell of the grid
            val x0 = (w * (i + 0.5f) / COLS).roundToInt()
            val y0 = (h * (j + 0.5f) / ROWS).roundToInt()
            var most = 3f  // below this it is blank: it fits anywhere
            var found = false
            for (sy in -7..7 step 7) for (sx in -7..7 step 7) {
                val x = (x0 + sx).coerceIn(B, w - 1 - B)
                val y = (y0 + sy).coerceIn(B, h - 1 - B)
                var m = 0f
                for (dy in -B..B step 2) for (dx in -B..B step 2) m += before[(y + dy) * w + x + dx]
                m /= per
                var d = 0f
                for (dy in -B..B step 2) for (dx in -B..B step 2) d += abs(before[(y + dy) * w + x + dx] - m)
                d /= per
                if (d > most) { most = d; found = true; blockX[n] = x; blockY[n] = y; blockAt[n] = m; blockCap[n] = min(d * 0.8f, 26f) }
            }
            if (found) n++
        }
        if (n < 4) return false
        /** Mean difference of the blocks at a displacement, each limited to its cap and relative to it: 0 = perfect, 1 = nothing fits. */
        fun cost(dx: Int, dy: Int): Float {
            var sum = 0f
            for (k in 0 until n) {
                val x = blockX[k] + dx
                val y = blockY[k] + dy
                if (x < B || y < B || x >= w - B || y >= h - B) { sum += 1f; continue }
                var m = 0f
                for (py in -B..B step 2) { val row = (y + py) * w + x; for (px in -B..B step 2) m += luma[row + px] }
                m = m / per - blockAt[k]
                var d = 0f
                for (py in -B..B step 2) {
                    val a = (blockY[k] + py) * w + blockX[k]
                    val b = (y + py) * w + x
                    for (px in -B..B step 2) d += abs(luma[b + px] - m - before[a + px])
                }
                sum += min(d / per / blockCap[k], 1f)
            }
            return sum / n
        }
        // start from how it was moving: a pan is steady
        val sx = moveX.roundToInt()
        val sy = moveY.roundToInt()
        var bx = 0
        var by = 0
        var best = cost(0, 0)
        for (dy in -REACH..REACH step 2) for (dx in -REACH..REACH step 2) { val c = cost(sx / 2 * 2 + dx, sy / 2 * 2 + dy); if (c < best) { best = c; bx = sx / 2 * 2 + dx; by = sy / 2 * 2 + dy } }
        val qx = bx
        val qy = by
        for (dy in -1..1) for (dx in -1..1) { val c = cost(qx + dx, qy + dy); if (c < best) { best = c; bx = qx + dx; by = qy + dy } }
        var clear = 1f
        for ((dx, dy) in AROUND) clear = min(clear, cost(bx + dx, by + dy) - best)
        if (best > 0.72f || clear < 0.09f) { moveX = 0f; moveY = 0f; return false }
        fun low(a: Float, b: Float, c: Float): Float { val d = a - 2 * b + c; return if (d > 1e-5f) (0.5f * (a - c) / d).coerceIn(-0.5f, 0.5f) else 0f }
        moveX = bx + low(cost(bx - 1, by), best, cost(bx + 1, by))
        moveY = by + low(cost(bx, by - 1), best, cost(bx, by + 1))
        return true
    }

    // ------------------------------------------------------------------ the subject

    private fun learn(x: Int, y: Int, k: Float) {
        for (j in 0 until N) for (i in 0 until N) {
            val s = (y + j - R) * w + x + i - R
            val d = j * N + i
            pl[d] += k * (luma[s] - pl[d]); pr[d] += k * (red[s] - pr[d]); pb[d] += k * (blue[s] - pb[d])
        }
    }

    private fun spread(p: FloatArray): Float { val m = p.average().toFloat(); var s = 0f; for (x in p) s += (x - m) * (x - m); return sqrt(s / p.size) }

    /** How well the patch fits in other places near its own, wherever it fits best: along an edge, or on the next bar of a fence. */
    private fun looseness(x: Int, y: Int): Float {
        var most = 0f
        for (far in 1..3) for ((dx, dy) in AROUND) {
            val a = x + dx * (far + 1) / 2; val b = y + dy * (far + 1) / 2
            if (a >= R && b >= R && a <= w - 1 - R && b <= h - 1 - R) most = max(most, likeness(a, b, 1))
        }
        return ((most - 0.45f) / 0.35f).coerceIn(0f, 1f)
    }

    /** 1 = same shape and colour. Points near the middle count more: the corners of the patch are often background. */
    private fun likeness(x: Int, y: Int, step: Int): Float {
        var n = 0f; var a = 0f; var b = 0f; var aa = 0f; var bb = 0f; var ab = 0f; var colour = 0f
        var j = 0
        while (j < N) {
            var i = 0
            val row = (y + j - R) * w + x - R
            while (i < N) {
                val d = j * N + i
                val s = row + i
                val k = WEIGHT[d]
                val p = pl[d]
                val q = luma[s]
                n += k; a += k * p; b += k * q; aa += k * p * p; bb += k * q * q; ab += k * p * q
                colour += k * (abs(red[s] - pr[d]) + abs(blue[s] - pb[d]))
                i += step
            }
            j += step
        }
        val va = max(0f, aa / n - (a / n) * (a / n)) + NOISE
        val vb = max(0f, bb / n - (b / n) * (b / n)) + NOISE
        val shape = (ab / n - (a / n) * (b / n) + NOISE * 0.5f) / sqrt(va * vb)
        // a much flatter or much busier place is something else, whatever its correlation says
        val busy = sqrt(min(va, vb) / max(va, vb))
        return shape * (0.55f + 0.45f * busy) * (0.45f + 0.55f * exp(-colour / n / 26f))
    }

    companion object {
        /** Radius of the patch and distance that things can move between pictures, in pixels. */
        private const val R = 8
        private const val REACH = 16
        private const val N = 2 * R + 1
        /** Grid of blocks that measures the movement of the phone, and their radius. */
        private const val COLS = 5
        private const val ROWS = 6
        private const val BLOCKS = COLS * ROWS
        private const val B = 6
        private const val EDGE = 3f
        private const val FLAT = 5f
        private const val NOISE = 9f
        private const val FAR = 0.004f
        private const val HOLD = 0.05f
        private const val LOST = 0.42f
        private const val SURE = 0.72f
        private const val PATIENCE = 6f
        private const val CALM = 0.2f
        private val WEIGHT = FloatArray(N * N) { val x = it % N - R; val y = it / N - R; exp(-1.1f * (x * x + y * y) / (R * R)) }
        private val AROUND = listOf(5 to 0, -5 to 0, 0 to 5, 0 to -5, 4 to 4, -4 to -4, 4 to -4, -4 to 4)
    }
}
