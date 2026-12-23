package dev.absolutelr.camera.preview

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * How fast something moves in front of the camera, apart from the movement of the hand, from two small copies of the viewfinder. The hand
 * moves the whole picture the same way; a car, a child or a branch does not. The gyroscope cannot tell this, and it decides how long an
 * exposure may last.
 */
object SubjectMotion {
    /** [speed]: pixels of the small picture per second. [share]: part of the places with something to compare that moved. */
    class Reading(val speed: Float, val share: Float)

    private const val B = 12        // side of a block
    private const val R = 6         // furthest it is looked for
    /** Two blocks of a picture of 120×160 can be chance; three are something. */
    private const val LEAST = 3

    /** Brightness of a picture, 0..255. */
    fun luma(argb: IntArray, out: FloatArray = FloatArray(argb.size)): FloatArray {
        for (i in argb.indices) { val c = argb[i]; out[i] = ((54 * (c shr 16 and 255) + 183 * (c shr 8 and 255) + 19 * (c and 255)) shr 8).toFloat() }
        return out
    }

    fun measure(before: FloatArray, now: FloatArray, w: Int, h: Int, seconds: Float): Reading {
        if (seconds <= 0f || w < 4 * B || h < 4 * B) return Reading(0f, 0f)
        val a = soften(before, w, h)
        val b = soften(now, w, h)
        val bx = (w - 2 * R) / B
        val by = (h - 2 * R) / B
        val cost = Array(bx * by) { FloatArray((2 * R + 1) * (2 * R + 1)) }
        val seen = BooleanArray(bx * by)
        val whole = FloatArray((2 * R + 1) * (2 * R + 1))
        for (j in 0 until by) for (i in 0 until bx) {
            val x = R + i * B
            val y = R + j * B
            if (!textured(b, w, x, y)) continue
            seen[j * bx + i] = true
            val c = cost[j * bx + i]
            for (dy in -R..R) for (dx in -R..R) c[(dy + R) * (2 * R + 1) + dx + R] = difference(b, a, w, x, y, dx, dy)
            // for the movement of the whole picture each block votes the same: a big change in a few of them must not decide
            val least = c.min()
            for (k in c.indices) whole[k] += ((c[k] - least) / (least + 2f)).coerceAtMost(3f)
        }
        val total = seen.count { it }
        if (total < 6) return Reading(0f, 0f)
        val hand = whole.indices.minBy { whole[it] }
        // the hand moves by fractions of a pixel too: the bottom of the valley around the best one
        fun valley(l: Float, c: Float, r: Float): Float { val d = l - 2 * c + r; return if (d <= 1e-6f) 0f else (0.5f * (l - r) / d).coerceIn(-0.5f, 0.5f) }
        val n = 2 * R + 1
        val ix = hand % n
        val iy = hand / n
        val hx = ix - R + if (ix in 1 until n - 1) valley(whole[hand - 1], whole[hand], whole[hand + 1]) else 0f
        val hy = iy - R + if (iy in 1 until n - 1) valley(whole[hand - n], whole[hand], whole[hand + n]) else 0f
        val moved = ArrayList<Float>()
        for (k in cost.indices) {
            if (!seen[k]) continue
            val c = cost[k]
            val stay = between(b, a, w, R + k % bx * B, R + k / bx * B, hx, hy)   // what stillness costs
            val best = c.indices.minBy { c[it] }
            if (stay < 3f || stay < 1.6f * c[best] + 1f) {
                // nothing explains the change, not even moving: it went further than the search, or it is something new
                if (stay > 14f) moved += R.toFloat()
                continue
            }
            moved += hypot(best % n - R - hx, best / n - R - hy)
        }
        if (moved.size < LEAST) return Reading(0f, moved.size / total.toFloat())
        moved.sort()
        return Reading(moved[(moved.size * 3 / 4).coerceAtMost(moved.size - 1)] / seconds, moved.size / total.toFloat())
    }

    private fun textured(p: FloatArray, w: Int, x: Int, y: Int): Boolean {
        var g = 0f
        for (j in y until y + B) for (i in x until x + B) g += abs(p[j * w + i + 1] - p[j * w + i - 1]) + abs(p[(j + 1) * w + i] - p[(j - 1) * w + i])
        return g / (B * B) > 3f
    }

    /** Mean difference of a block with the one at ([dx], [dy]) of the other picture, without the change of brightness of auto-exposure or lamps. */
    private fun difference(p: FloatArray, q: FloatArray, w: Int, x: Int, y: Int, dx: Int, dy: Int): Float {
        var m = 0f
        for (j in 0 until B step 2) for (i in 0 until B step 2) m += p[(y + j) * w + x + i] - q[(y + j + dy) * w + x + i + dx]
        m /= (B / 2) * (B / 2)
        var s = 0f
        for (j in 0 until B) for (i in 0 until B) s += abs(p[(y + j) * w + x + i] - q[(y + j + dy) * w + x + i + dx] - m)
        return s / (B * B)
    }

    /** The same with a distance that is not a whole number of pixels. */
    private fun between(p: FloatArray, q: FloatArray, w: Int, x: Int, y: Int, dx: Float, dy: Float): Float {
        val ix = kotlin.math.floor(dx).toInt().coerceIn(-R, R - 1)
        val iy = kotlin.math.floor(dy).toInt().coerceIn(-R, R - 1)
        val tx = dx - ix
        val ty = dy - iy
        val d = FloatArray(B * B)
        for (j in 0 until B) for (i in 0 until B) {
            val at = (y + j + iy) * w + x + i + ix
            d[j * B + i] = p[(y + j) * w + x + i] - ((1 - tx) * (1 - ty) * q[at] + tx * (1 - ty) * q[at + 1] + (1 - tx) * ty * q[at + w] + tx * ty * q[at + w + 1])
        }
        val m = d.average().toFloat()
        var s = 0f
        for (v in d) s += abs(v - m)
        return s / (B * B)
    }

    private fun soften(p: FloatArray, w: Int, h: Int): FloatArray {
        val o = FloatArray(p.size)
        for (y in 0 until h) for (x in 0 until w) {
            val l = max(x - 1, 0); val r = minOf(x + 1, w - 1); val u = max(y - 1, 0) * w; val d = minOf(y + 1, h - 1) * w; val c = y * w
            o[c + x] = 0.25f * p[c + x] + 0.125f * (p[c + l] + p[c + r] + p[u + x] + p[d + x]) + 0.0625f * (p[u + l] + p[u + r] + p[d + l] + p[d + r])
        }
        return o
    }

    /** What the last readings say: movement comes and goes (a step, a gust), so the fastest of the last moments counts, for a while. */
    class Memory(private val keepMs: Long = 1300) {
        private val last = ArrayDeque<Pair<Long, Float>>()
        fun add(at: Long, speed: Float) = synchronized(last) { last.addLast(at to speed); while (last.isNotEmpty() && at - last.first().first > keepMs) last.removeFirst() }
        /** Null when nothing recent was measured. */
        fun speed(now: Long): Float? = synchronized(last) {
            val l = last.filter { now - it.first <= keepMs }
            // a single reading among several can be chance
            if (l.size < 2) null else l.map { it.second }.sortedDescending()[1]
        }
        fun clear() = synchronized(last) { last.clear() }
    }
}
