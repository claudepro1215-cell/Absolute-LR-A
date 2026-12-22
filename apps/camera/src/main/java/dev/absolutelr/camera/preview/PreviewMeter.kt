package dev.absolutelr.camera.preview

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

/**
 * Reads the brightness of what the user is seeing. The photo is developed to match it: the viewfinder is the promise,
 * the file has to keep it. Same definition as the engine (tone.cpp): centre-weighted log-average of linear luminance.
 */
object PreviewMeter {
    private val linear = FloatArray(256) { val v = it / 255f; if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f) }

    fun key(argb: IntArray, w: Int, h: Int): Float {
        var sum = 0.0
        var ws = 0.0
        for (y in 0 until h) {
            val dy = (y - 0.5f * h) / (0.5f * h)
            for (x in 0 until w) {
                val c = argb[y * w + x]
                val l = 0.2126f * linear[c shr 16 and 255] + 0.7152f * linear[c shr 8 and 255] + 0.0722f * linear[c and 255]
                val dx = (x - 0.5f * w) / (0.5f * w)
                val k = 1f + 1.5f * exp(-2f * (dx * dx + dy * dy))
                sum += k * ln(max(l, 1e-4f)); ws += k
            }
        }
        return if (ws > 0) exp(sum / ws).toFloat() else 0f
    }

    /** Luminance histogram, 64 steps, normalised to its peak, plus the share of burnt pixels. */
    class Histogram(val bins: FloatArray, val clippedPct: Float, val darkPct: Float)

    fun histogram(argb: IntArray): Histogram {
        val n = IntArray(64)
        var hi = 0
        var lo = 0
        for (c in argb) {
            val v = (54 * (c shr 16 and 255) + 183 * (c shr 8 and 255) + 19 * (c and 255)) shr 8
            n[v shr 2]++
            if (v >= 250) hi++
            if (v <= 4) lo++
        }
        val top = n.max().coerceAtLeast(1).toFloat()
        val all = argb.size.coerceAtLeast(1)
        return Histogram(FloatArray(64) { n[it] / top }, 100f * hi / all, 100f * lo / all)
    }

    /** Draws focus peaking (edges in focus) and zebra (burnt areas) over a transparent picture of the same size. */
    fun assist(argb: IntArray, w: Int, h: Int, zebra: Boolean, peaking: Boolean, phase: Int, out: IntArray) {
        out.fill(0)
        fun luma(i: Int): Int { val c = argb[i]; return (54 * (c shr 16 and 255) + 183 * (c shr 8 and 255) + 19 * (c and 255)) shr 8 }
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val v = luma(i)
            if (zebra && v >= 250) { if ((x + y + phase) / 3 % 2 == 0) out[i] = ZEBRA; continue }
            if (peaking) {
                val lap = abs(4 * v - luma(i - 1) - luma(i + 1) - luma(i - w) - luma(i + w))
                if (lap > 62) out[i] = PEAK
            }
        }
    }

    private const val ZEBRA = 0xCCFFFFFF.toInt()
    private const val PEAK = 0xE656CFE1.toInt()
}
