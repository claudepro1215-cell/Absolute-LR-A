package dev.absolutelr.camera

import dev.absolutelr.camera.preview.SubjectTracker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class SubjectTrackerTest {
    private val w = 120
    private val h = 160

    /** Soft random texture, the same for the same seed, readable at any place. */
    private class Texture(seed: Long, private val scale: Float, private val amount: Float) {
        private val n = 64
        private val g = Random(seed).let { r -> FloatArray(n * n) { r.nextFloat() - 0.5f } }
        fun at(x: Float, y: Float): Float {
            val a = x / scale + 1000; val b = y / scale + 1000
            val i = a.toInt(); val j = b.toInt(); val fx = a - i; val fy = b - j
            fun p(u: Int, v: Int) = g[(v % n) * n + u % n]
            return amount * ((p(i, j) * (1 - fx) + p(i + 1, j) * fx) * (1 - fy) + (p(i, j + 1) * (1 - fx) + p(i + 1, j + 1) * fx) * fy)
        }
    }
    private fun byte(v: Float) = v.toInt().coerceIn(0, 255)
    private fun rgb(r: Float, g: Float, b: Float): Int = (255 shl 24) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
    private val room = Texture(1, 5f, 130f)
    private val fur = Texture(2, 3.2f, 150f)

    /** A textured scene moved by (panX, panY), with an orange subject of radius 9 at (sx, sy). */
    private fun scene(rnd: Random, panX: Float, panY: Float, sx: Float, sy: Float, light: Float = 1f, subject: Boolean = true, twinX: Float? = null) = IntArray(w * h) {
        val x = (it % w).toFloat(); val y = (it / w).toFloat()
        val t = 118 + room.at(x - panX, y - panY)
        var r = t; var g = t * 0.98f; var b = t * 0.9f
        fun blob(cx: Float, blue: Boolean) {
            val d = hypot(x - cx, y - sy)
            if (d < 10.5f) {
                val a = (10.5f - d).coerceIn(0f, 1f); val f = 150 + fur.at(x - cx, y - sy)
                val c = if (blue) floatArrayOf(f * 0.45f, f * 0.8f, f * 1.25f) else floatArrayOf(f * 1.25f, f * 0.75f, f * 0.35f)
                r += (c[0] - r) * a; g += (c[1] - g) * a; b += (c[2] - b) * a
            }
        }
        if (subject) blob(sx, false)
        if (twinX != null) blob(twinX, true)
        val n = rnd.nextGaussian().toFloat() * 3f
        rgb(r * light + n, g * light + n, b * light + n)
    }

    private fun error(t: SubjectTracker, x: Float, y: Float) = hypot(t.u * w - x, t.v * h - y)

    @Test fun `it follows a subject that crosses the picture`() {
        val rnd = Random(3)
        val t = SubjectTracker(scene(rnd, 0f, 0f, 25f, 60f), w, h, 25f / w, 60f / h)
        assertTrue(t.textured)
        for (i in 1..40) {
            val x = 25 + 1.9f * i; val y = 60 + 22 * sin(i * 0.15f)
            assertTrue("step $i", t.next(scene(rnd, 0f, 0f, x, y, light = 1f + 0.25f * sin(i * 0.2f))))
            assertTrue("step $i: ${error(t, x, y)} px", error(t, x, y) < 2.2f)
        }
    }

    @Test fun `it stays with the subject when the phone is what moves`() {
        val rnd = Random(4)
        val t = SubjectTracker(scene(rnd, 0f, 0f, 60f, 80f), w, h, 0.5f, 0.5f)
        for (i in 1..50) {
            val dx = 30 * sin(i * 0.11f); val dy = 34 * (1 - cos(i * 0.09f))
            assertTrue("step $i", t.next(scene(rnd, dx, dy, 60 + dx, 80 + dy)))
            assertTrue("step $i: ${error(t, 60 + dx, 80 + dy)} px", error(t, 60 + dx, 80 + dy) < 2f)
        }
    }

    @Test fun `a twin of another colour does not steal it`() {
        val rnd = Random(5)
        val t = SubjectTracker(scene(rnd, 0f, 0f, 60f, 80f, twinX = 95f), w, h, 0.5f, 0.5f)
        for (i in 1..30) {
            assertTrue(t.next(scene(rnd, 0f, 0f, 60f, 80f, twinX = 95f - i * 0.45f)))
            assertTrue("step $i: ${error(t, 60f, 80f)} px", error(t, 60f, 80f) < 2f)
        }
    }

    @Test fun `it says when the subject is gone, and waits through a short interruption`() {
        val rnd = Random(6)
        val t = SubjectTracker(scene(rnd, 0f, 0f, 60f, 80f), w, h, 0.5f, 0.5f)
        repeat(5) { assertTrue(t.next(scene(rnd, 0f, 0f, 60f, 80f))) }
        repeat(3) { assertTrue("covered for a moment", t.next(scene(rnd, 40f, 25f, 0f, 0f, subject = false))) }
        assertTrue(t.next(scene(rnd, 0f, 0f, 61f, 80f)))
        assertTrue("back on it: ${error(t, 61f, 80f)}", error(t, 61f, 80f) < 2f)
        var steps = 0
        while (steps < 20 && t.next(scene(rnd, 40f, 25f, 0f, 0f, subject = false))) steps++
        assertTrue("gone, noticed after $steps", steps < 10)
    }

    @Test fun `a blank wall gives nothing to follow`() {
        val rnd = Random(7)
        val wall = IntArray(w * h) { val n = rnd.nextGaussian().toFloat() * 2f; rgb(180 + n, 178 + n, 172 + n) }
        assertFalse(SubjectTracker(wall, w, h, 0.5f, 0.5f).textured)
    }

    @Test fun `a touch at the edge and a change of zoom keep the place`() {
        val rnd = Random(8)
        val edge = SubjectTracker(scene(rnd, 0f, 0f, 5f, 80f), w, h, 3f / w, 80f / h)
        assertTrue(edge.next(scene(rnd, 0f, 0f, 5f, 80f)))
        assertTrue(error(edge, 3f, 80f) < 1.5f)
        val t = SubjectTracker(scene(rnd, 0f, 0f, 80f, 100f), w, h, 80f / w, 100f / h)
        t.rescale(1.15f)
        assertTrue(t.next(scene(rnd, 0f, 0f, 83f, 103f)))
        assertTrue(error(t, 83f, 103f) < 2f)
    }

    @Test fun `it is cheap`() {
        val rnd = Random(9)
        val f = scene(rnd, 0f, 0f, 60f, 80f)
        val t = SubjectTracker(f, w, h, 0.5f, 0.5f)
        repeat(100) { t.next(f) }
        val a = System.nanoTime()
        repeat(200) { t.next(f) }
        val ms = (System.nanoTime() - a) / 200e6
        assertTrue("$ms ms per step", ms < 12)
    }
}
