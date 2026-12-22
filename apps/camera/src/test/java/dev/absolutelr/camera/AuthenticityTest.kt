package dev.absolutelr.camera

import dev.absolutelr.camera.diag.Authenticity
import dev.absolutelr.camera.diag.Authenticity.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

class AuthenticityTest {
    /** Texture that gets weaker with frequency (like the real world through a lens), plus sensor noise. */
    private fun scene(w: Int, h: Int, noise: Float, seed: Long): FloatArray {
        val r = Random(seed)
        val grid = Array(6) { k -> val n = 1 shl k; FloatArray((w / (32 / n) + 3) * (h / (32 / n) + 3)) { r.nextFloat() - 0.5f } }
        return FloatArray(w * h) { i ->
            val x = i % w
            val y = i / w
            var v = 120f + 20f * sin(x / 37f + y / 53f)
            for (k in 0 until 6) {
                val cell = 32 / (1 shl k)
                val gw = w / cell + 3
                val fx = x.toFloat() / cell; val fy = y.toFloat() / cell
                val ix = fx.toInt(); val iy = fy.toInt(); val tx = fx - ix; val ty = fy - iy
                val g = grid[k]
                v += 60f / (1 shl k) * ((g[iy * gw + ix] * (1 - tx) + g[iy * gw + ix + 1] * tx) * (1 - ty) + (g[(iy + 1) * gw + ix] * (1 - tx) + g[(iy + 1) * gw + ix + 1] * tx) * ty)
            }
            v + noise * r.nextGaussian().toFloat()
        }
    }

    /** Bicubic enlargement, what a phone does when it "makes" more megapixels. */
    private fun enlarge(s: FloatArray, w: Int, h: Int, f: Int): FloatArray {
        fun k(t: Float): Float { val x = abs(t); return if (x < 1) 1.5f * x * x * x - 2.5f * x * x + 1 else if (x < 2) -0.5f * x * x * x + 2.5f * x * x - 4 * x + 2 else 0f }
        val W = w * f
        return FloatArray(W * h * f) { i ->
            val u = (i % W + 0.5f) / f - 0.5f; val v = (i / W + 0.5f) / f - 0.5f
            val iu = floor(u).toInt(); val iv = floor(v).toInt()
            var a = 0f
            for (y in -1..2) for (x in -1..2) a += s[(iv + y).coerceIn(0, h - 1) * w + (iu + x).coerceIn(0, w - 1)] * k(u - iu - x) * k(v - iv - y)
            a
        }
    }

    @Test fun aRealPictureIsRecognised() {
        for (noise in listOf(1.5f, 4f, 9f)) {
            val r = Authenticity.analyse(scene(768, 768, noise, 3), 768, 768)
            assertEquals("ruido $noise, escalón ${r.stepDb} dB", Verdict.NATIVE, r.verdict)
        }
    }

    @Test fun enlargementsAreCaught() {
        for (f in listOf(2, 4)) for (noise in listOf(1.5f, 6f)) {
            val n = 768 / f
            val r = Authenticity.analyse(enlarge(scene(n, n, noise, 5), n, n, f), 768, 768)
            assertEquals("×$f ruido $noise, escalón ${r.stepDb} dB", Verdict.ENLARGED, r.verdict)
        }
    }

    @Test fun aLittleNoiseAddedAfterwardsDoesNotFoolIt() {
        val r = Random(9)
        val big = enlarge(scene(384, 384, 6f, 7), 384, 384, 2)
        for (i in big.indices) big[i] += 0.4f * r.nextGaussian().toFloat()  // like the rounding and noise of a JPEG
        assertNotEquals(Verdict.NATIVE, Authenticity.analyse(big, 768, 768).verdict)
    }

    @Test fun nothingToSeeIsNotAPass() {
        assertNotEquals(Verdict.NATIVE, Authenticity.analyse(FloatArray(512 * 512) { 100f }, 512, 512).verdict)
    }
}
