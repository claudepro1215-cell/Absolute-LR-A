package dev.absolutelr.camera.diag

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Is a high-resolution picture real, or a smaller one enlarged?
 *
 * An enlargement cannot create information above the limit of the original: in its spectrum the energy (detail and also
 * the sensor's own noise) falls off a cliff at half, a third or a quarter of the maximum frequency. In a real picture
 * the noise of every pixel is there, so the spectrum goes on without a step. This looks for that step.
 */
object Authenticity {
    enum class Verdict(val label: String) {
        NATIVE("Auténtica: hay información hasta la resolución máxima"),
        ENLARGED("Ampliada: no hay información nueva por encima de una imagen menor"),
        UNCLEAR("No concluyente: hace falta una escena con más textura o luz"),
    }

    /** [factor]: how many times (per side) it seems enlarged. [curveDb]: energy by frequency, 32 bands up to the maximum. */
    class Result(val verdict: Verdict, val factor: Float, val stepDb: Float, val curveDb: FloatArray)

    private const val N = 256

    /** [luma]: w×h luminance (any scale) from the centre of the picture, at 100 %, without resizing. */
    fun analyse(luma: FloatArray, w: Int, h: Int): Result {
        val power = DoubleArray(32)
        var used = 0
        val re = DoubleArray(N * N)
        val im = DoubleArray(N * N)
        val win = DoubleArray(N) { 0.5 - 0.5 * cos(2 * PI * (it + 0.5) / N) }
        val sum = DoubleArray(32)
        val cnt = IntArray(32)
        var y0 = 0
        while (y0 + N <= h) {
            var x0 = 0
            while (x0 + N <= w) {
                var mean = 0.0
                for (y in 0 until N) for (x in 0 until N) mean += luma[(y0 + y) * w + x0 + x]
                mean /= N * N
                for (y in 0 until N) for (x in 0 until N) { re[y * N + x] = (luma[(y0 + y) * w + x0 + x] - mean) * win[x] * win[y]; im[y * N + x] = 0.0 }
                fft2(re, im)
                sum.fill(0.0); cnt.fill(0)
                // horizontal and vertical wedges: enlargement kernels are separable, so the limit is sharpest along the axes
                for (v in 0 until N) for (u in 0 until N) {
                    val fu = (if (u < N / 2) u else N - u) / (N / 2.0)
                    val fv = (if (v < N / 2) v else N - v) / (N / 2.0)
                    val f = maxOf(fu, fv)
                    if (minOf(fu, fv) > 0.35 * f) continue
                    val b = (f * 32).toInt().coerceIn(0, 31)
                    val i = v * N + u
                    sum[b] += re[i] * re[i] + im[i] * im[i]; cnt[b]++
                }
                for (b in 0 until 32) power[b] += if (cnt[b] > 0) sum[b] / cnt[b] else 0.0
                used++
                x0 += N
            }
            y0 += N
        }
        val db = FloatArray(32) { if (used > 0 && power[it] > 0) (10 * log10(power[it] / used)).toFloat() else -120f }
        if (used == 0) return Result(Verdict.UNCLEAR, 1f, 0f, db)
        // texture or noise must be visible somewhere above the lowest frequencies
        val mid = db.slice(6..9).average()
        // For each possible enlargement: compare the energy just below its limit with the energy well above it
        var bestStep = 0f
        var bestFactor = 1f
        for (factor in floatArrayOf(1.33f, 1.5f, 2f, 3f, 4f)) {
            val edge = 32f / factor
            val below = band(db, edge * 0.62f, edge * 0.88f)
            val above = band(db, edge * 1.22f, minOf(edge * 1.75f, 31f))
            // natural pictures fall about 6 dB per octave on their own: only the excess counts
            val natural = 6f * log2((minOf(edge * 1.75f, 31f) + edge * 1.22f) / (edge * 1.5f)) + 3f
            val step = below - above - natural
            if (step > bestStep) { bestStep = step; bestFactor = factor }
        }
        val verdict = when {
            mid < -20 -> Verdict.UNCLEAR
            bestStep > 9f -> Verdict.ENLARGED
            bestStep < 5f -> Verdict.NATIVE
            else -> Verdict.UNCLEAR
        }
        return Result(verdict, if (verdict == Verdict.NATIVE) 1f else bestFactor, bestStep, db)
    }

    private fun log2(x: Float) = (ln(x.toDouble()) / ln(2.0)).toFloat()
    private fun band(db: FloatArray, from: Float, to: Float): Float {
        val a = from.toInt().coerceIn(0, 31)
        val b = to.toInt().coerceIn(a, 31)
        return db.slice(a..b).average().toFloat()
    }

    private fun fft2(re: DoubleArray, im: DoubleArray) {
        val r = DoubleArray(N)
        val i = DoubleArray(N)
        for (y in 0 until N) {
            System.arraycopy(re, y * N, r, 0, N); System.arraycopy(im, y * N, i, 0, N)
            fft(r, i)
            System.arraycopy(r, 0, re, y * N, N); System.arraycopy(i, 0, im, y * N, N)
        }
        for (x in 0 until N) {
            for (y in 0 until N) { r[y] = re[y * N + x]; i[y] = im[y * N + x] }
            fft(r, i)
            for (y in 0 until N) { re[y * N + x] = r[y]; im[y * N + x] = i[y] }
        }
    }

    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val t = re[i]; re[i] = re[j]; re[j] = t; val q = im[i]; im[i] = im[j]; im[j] = q }
        }
        var len = 2
        while (len <= n) {
            val a = -2 * PI / len
            val wr = cos(a)
            val wi = sin(a)
            for (i in 0 until n step len) {
                var cr = 1.0
                var ci = 0.0
                for (k in 0 until len / 2) {
                    val p = i + k
                    val q = p + len / 2
                    val xr = re[q] * cr - im[q] * ci
                    val xi = re[q] * ci + im[q] * cr
                    re[q] = re[p] - xr; im[q] = im[p] - xi; re[p] += xr; im[p] += xi
                    val t = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = t
                }
            }
            len = len shl 1
        }
    }

    /** Standard deviation, to reject flat or black pictures. */
    fun contrast(luma: FloatArray): Float {
        val m = luma.average()
        return sqrt(luma.sumOf { (it - m) * (it - m) } / luma.size).toFloat()
    }
}
