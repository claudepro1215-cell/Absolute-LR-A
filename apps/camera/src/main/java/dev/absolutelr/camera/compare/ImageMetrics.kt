package dev.absolutelr.camera.compare

import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Objective, reproducible measurements of one photo, used to compare LR Camera with another
 * camera app on the same scene. They describe the picture; they do not decide which is "better"
 * (more edge energy can also come from noise or oversharpening — that is why noise is measured too).
 */
data class ImageMetrics(
    val width: Int,
    val height: Int,
    /** mean gradient magnitude in the most textured 30 % of blocks (0–1 scale ×1000) */
    val detail: Float,
    /** noise σ in the flattest 10 % of blocks, Immerkær estimator (0–255 scale) */
    val noise: Float,
    /** mean Oklab chroma ×100 */
    val chroma: Float,
    /** Hasler–Süsstrunk colourfulness (0–255 scale) */
    val colorfulness: Float,
    /** mean Oklab lightness ×100 */
    val lightness: Float,
    val clippedHighlightsPct: Float,
    val crushedShadowsPct: Float,
    /** luma at the 1st and 99th percentile (0–255) */
    val p1: Int,
    val p99: Int,
) {
    companion object {
        private const val BLOCK = 16

        /** [argb]: packed 0xAARRGGBB pixels, values already in the display colour space (sRGB transfer). */
        fun compute(argb: IntArray, w: Int, h: Int): ImageMetrics {
            val n = w * h
            val luma = FloatArray(n)
            var cSum = 0.0
            var lSum = 0.0
            var rgSum = 0.0; var rg2 = 0.0; var ybSum = 0.0; var yb2 = 0.0
            var clipped = 0
            var crushed = 0
            val hist = IntArray(256)
            for (i in 0 until n) {
                val p = argb[i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val y = 0.2126f * r + 0.7152f * g + 0.0722f * b
                luma[i] = y
                hist[y.toInt().coerceIn(0, 255)]++
                if (r >= 250 || g >= 250 || b >= 250) clipped++
                if (y <= 5f) crushed++
                val rg = (r - g).toDouble()
                val yb = 0.5 * (r + g) - b
                rgSum += rg; rg2 += rg * rg; ybSum += yb; yb2 += yb * yb
                val (L, a, bb) = oklab(r, g, b)
                lSum += L
                cSum += hypot(a, bb)
            }
            val mRg = rgSum / n; val mYb = ybSum / n
            val sRg = sqrt(maxOf(0.0, rg2 / n - mRg * mRg)); val sYb = sqrt(maxOf(0.0, yb2 / n - mYb * mYb))
            val colorfulness = (sqrt(sRg * sRg + sYb * sYb) + 0.3 * sqrt(mRg * mRg + mYb * mYb)).toFloat()

            // per-block gradient energy and Immerkær noise
            val bx = maxOf(1, (w - 2) / BLOCK)
            val by = maxOf(1, (h - 2) / BLOCK)
            val grad = FloatArray(bx * by)
            val noise = FloatArray(bx * by)
            for (j in 0 until by) for (i in 0 until bx) {
                var gs = 0.0
                var ns = 0.0
                var cnt = 0
                for (y in 1 + j * BLOCK until minOf(h - 1, 1 + (j + 1) * BLOCK)) for (x in 1 + i * BLOCK until minOf(w - 1, 1 + (i + 1) * BLOCK)) {
                    val c = y * w + x
                    val gx = (luma[c - w + 1] + 2 * luma[c + 1] + luma[c + w + 1]) - (luma[c - w - 1] + 2 * luma[c - 1] + luma[c + w - 1])
                    val gy = (luma[c + w - 1] + 2 * luma[c + w] + luma[c + w + 1]) - (luma[c - w - 1] + 2 * luma[c - w] + luma[c - w + 1])
                    gs += sqrt((gx * gx + gy * gy).toDouble()) / 8.0
                    val lap = luma[c - w - 1] - 2 * luma[c - w] + luma[c - w + 1] - 2 * luma[c - 1] + 4 * luma[c] - 2 * luma[c + 1] +
                        luma[c + w - 1] - 2 * luma[c + w] + luma[c + w + 1]
                    ns += abs(lap).toDouble()
                    cnt++
                }
                grad[j * bx + i] = if (cnt > 0) (gs / cnt).toFloat() else 0f
                noise[j * bx + i] = if (cnt > 0) (ns / cnt * sqrt(Math.PI / 2) / 6.0).toFloat() else 0f
            }
            val order = grad.indices.sortedBy { grad[it] }
            val flat = order.take(maxOf(1, order.size / 10))
            val textured = order.takeLast(maxOf(1, order.size * 3 / 10))
            val noiseSigma = flat.map { noise[it] }.average().toFloat()
            val detail = textured.map { grad[it] }.average().toFloat() / 255f * 1000f

            fun pct(q: Float): Int {
                val target = (q * n).toLong()
                var acc = 0L
                for (v in 0 until 256) { acc += hist[v]; if (acc >= target) return v }
                return 255
            }
            return ImageMetrics(
                width = w, height = h, detail = detail, noise = noiseSigma,
                chroma = (cSum / n * 100).toFloat(), colorfulness = colorfulness, lightness = (lSum / n * 100).toFloat(),
                clippedHighlightsPct = clipped * 100f / n, crushedShadowsPct = crushed * 100f / n,
                p1 = pct(0.01f), p99 = pct(0.99f),
            )
        }

        private val LIN = FloatArray(256) { i ->
            val v = i / 255f
            if (v <= 0.04045f) v / 12.92f else Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
        }

        /** Oklab of an 8-bit pixel, treating the values as sRGB primaries (both images are compared the same way). */
        fun oklab(r: Int, g: Int, b: Int): Triple<Double, Double, Double> {
            val R = LIN[r]; val G = LIN[g]; val B = LIN[b]
            val l = cbrt(0.4122214708 * R + 0.5363325363 * G + 0.0514459929 * B)
            val m = cbrt(0.2119034982 * R + 0.6806995451 * G + 0.1073969566 * B)
            val s = cbrt(0.0883024619 * R + 0.2817188376 * G + 0.6299787005 * B)
            return Triple(
                0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
            )
        }
    }
}
