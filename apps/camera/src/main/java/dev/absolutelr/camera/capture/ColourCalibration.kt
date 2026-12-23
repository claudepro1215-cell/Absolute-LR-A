package dev.absolutelr.camera.capture

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * The colour of this sensor as the factory measured it: how it sees two reference lamps, which every camera with RAW publishes. With it
 * the colour of a photo depends on the light of the scene and on nothing else. The other source, the matrix that the phone's own processor
 * is using at that moment, belongs to its rendering: it is tuned for its curves and it usually loses colour on purpose as the light goes
 * down. Arithmetic of the DNG specification (chapter 6), without Android: see ColourCalibrationTest.
 */
class ColourCalibration(
    /** Colour temperatures of the two reference lamps. */
    val lamp1: Float, val lamp2: Float,
    /** XYZ → camera, row by row. */
    private val colour1: FloatArray, private val colour2: FloatArray?,
    /** Balanced camera → XYZ under D50, row by row. */
    private val forward1: FloatArray?, private val forward2: FloatArray?,
    /** Difference between this unit and the reference one. */
    private val unit1: FloatArray? = null, private val unit2: FloatArray? = null,
) {
    /** Balanced camera RGB → linear sRGB, and the temperature of the light of the scene. */
    class Result(val matrix: FloatArray, val kelvin: Float)

    /** [neutral]: what the camera gives for a white object under the light of the scene (1 / white-balance gains). Null if the calibration makes no sense. */
    fun matrix(neutral: FloatArray): Result? {
        if (neutral.size < 3 || neutral.any { !(it > 0.02f) }) return null
        val n = FloatArray(3) { neutral[it] / neutral[1] }
        // the temperature decides the matrix and the matrix the temperature: a few turns settle both
        var kelvin = 5000f
        var white = D50
        repeat(12) {
            val m = inverse(mul(unit(kelvin), mix(colour1, colour2, kelvin))) ?: return null
            val xyz = apply(m, n)
            val sum = xyz.sum()
            if (!(sum > 0f) || xyz[1] <= 0f) return null
            white = floatArrayOf(xyz[0] / xyz[1], 1f, xyz[2] / xyz[1])
            kelvin = temperature(xyz[0] / sum, xyz[1] / sum)
        }
        val unit = unit(kelvin)
        val forward = forward1?.let { mix(it, forward2, kelvin) }?.takeIf { f -> (0 until 3).all { abs(f[it * 3] + f[it * 3 + 1] + f[it * 3 + 2] - D50[it]) < 0.06f } }
        val toD50 = if (forward != null) {
            val back = inverse(unit) ?: return null
            val own = apply(back, n)
            if (own.any { it <= 0f }) return null
            mul(mul(forward, diagonal(1 / own[0], 1 / own[1], 1 / own[2])), mul(back, diagonal(n[0], n[1], n[2])))
        } else {
            val back = inverse(mul(unit, mix(colour1, colour2, kelvin))) ?: return null
            val m = mul(adapt(white), mul(back, diagonal(n[0], n[1], n[2])))
            val y = m[3] + m[4] + m[5]
            if (!(y > 0f)) return null
            FloatArray(9) { m[it] / y }
        }
        val rgb = mul(XYZ_TO_SRGB, toD50)
        // white has to stay white; and a matrix that turns colours over, or hardly separates them, is not a calibration
        val rows = FloatArray(3) { rgb[it * 3] + rgb[it * 3 + 1] + rgb[it * 3 + 2] }
        if (rows.any { abs(it - 1f) > 0.12f }) return null
        for (i in 0 until 9) rgb[i] /= rows[i / 3]
        if ((0 until 3).any { rgb[it * 4] !in 0.9f..3.5f }) return null
        return Result(rgb, kelvin)
    }

    private fun mix(a: FloatArray, b: FloatArray?, kelvin: Float): FloatArray {
        if (b == null || abs(lamp1 - lamp2) < 50f) return a
        val g = ((1 / kelvin - 1 / lamp2) / (1 / lamp1 - 1 / lamp2)).coerceIn(0f, 1f)   // share of the first lamp
        return FloatArray(9) { a[it] * g + b[it] * (1 - g) }
    }

    private fun unit(kelvin: Float): FloatArray = unit1?.let { mix(it, unit2, kelvin) }?.takeIf { u -> (0 until 3).all { u[it * 4] in 0.7f..1.4f } } ?: IDENTITY

    companion object {
        private val IDENTITY = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        private val D50 = floatArrayOf(0.9642f, 1f, 0.8249f)
        /** XYZ (D50) → linear sRGB (D65), with Bradford's adaptation inside. */
        private val XYZ_TO_SRGB = floatArrayOf(3.1338561f, -1.6168667f, -0.4906146f, -0.9787684f, 1.9161415f, 0.0334540f, 0.0719453f, -0.2289914f, 1.4052427f)
        private val BRADFORD = floatArrayOf(0.8951f, 0.2664f, -0.1614f, -0.7502f, 1.7135f, 0.0367f, 0.0389f, -0.0685f, 1.0296f)

        fun mul(a: FloatArray, b: FloatArray) = FloatArray(9) { val i = it / 3 * 3; val j = it % 3; a[i] * b[j] + a[i + 1] * b[3 + j] + a[i + 2] * b[6 + j] }
        fun apply(m: FloatArray, v: FloatArray) = FloatArray(3) { m[it * 3] * v[0] + m[it * 3 + 1] * v[1] + m[it * 3 + 2] * v[2] }
        private fun diagonal(a: Float, b: Float, c: Float) = floatArrayOf(a, 0f, 0f, 0f, b, 0f, 0f, 0f, c)
        fun inverse(m: FloatArray): FloatArray? {
            val c = FloatArray(9)
            c[0] = m[4] * m[8] - m[5] * m[7]; c[1] = m[2] * m[7] - m[1] * m[8]; c[2] = m[1] * m[5] - m[2] * m[4]
            c[3] = m[5] * m[6] - m[3] * m[8]; c[4] = m[0] * m[8] - m[2] * m[6]; c[5] = m[2] * m[3] - m[0] * m[5]
            c[6] = m[3] * m[7] - m[4] * m[6]; c[7] = m[1] * m[6] - m[0] * m[7]; c[8] = m[0] * m[4] - m[1] * m[3]
            val det = m[0] * c[0] + m[1] * c[3] + m[2] * c[6]
            return if (abs(det) < 1e-6f) null else FloatArray(9) { c[it] / det }
        }
        private fun adapt(white: FloatArray): FloatArray {
            val from = apply(BRADFORD, white)
            val to = apply(BRADFORD, D50)
            return mul(inverse(BRADFORD)!!, mul(diagonal(to[0] / from[0], to[1] / from[1], to[2] / from[2]), BRADFORD))
        }

        /** Correlated colour temperature of a chromaticity (McCamy). */
        fun temperature(x: Float, y: Float): Float {
            val d = 0.1858f - y
            if (abs(d) < 1e-4f) return 5000f
            val n = (x - 0.3320f) / d
            return (((449f * n + 3525f) * n + 6823.3f) * n + 5520.33f).coerceIn(1800f, 15000f)
        }

        /** Temperature of a reference illuminant of the DNG standard. */
        fun lamp(illuminant: Int): Float = when (illuminant) {
            1, 4, 9, 20 -> 5500f; 2, 14 -> 4230f; 3, 17 -> 2856f; 10, 19, 21 -> 6504f; 11, 22 -> 7504f; 12 -> 6400f; 13, 23 -> 5003f; 15 -> 3450f; 18 -> 4874f; 24 -> 3200f; else -> 5000f
        }

        /** How strong the colours come out of a matrix: average of pure ones, against another matrix. 1 = the same. */
        fun strength(m: FloatArray, other: FloatArray): Float = chroma(m) / max(chroma(other), 1e-3f)
        private fun chroma(m: FloatArray): Float {
            var sum = 0f
            for (c in TESTS) {
                val v = apply(m, c)
                val y = 0.2126f * v[0] + 0.7152f * v[1] + 0.0722f * v[2]
                sum += hypot(v[0] - y, v[2] - y) / max(y, 0.05f)
            }
            return sum / TESTS.size
        }
        private val TESTS = listOf(floatArrayOf(0.5f, 0.25f, 0.2f), floatArrayOf(0.25f, 0.45f, 0.25f), floatArrayOf(0.2f, 0.3f, 0.5f), floatArrayOf(0.5f, 0.45f, 0.2f), floatArrayOf(0.45f, 0.35f, 0.3f))
    }
}
