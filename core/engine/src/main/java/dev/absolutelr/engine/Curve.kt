package dev.absolutelr.engine

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Brightness as the eye sees it: the slider of Android follows the HLG curve (ITU-R BT.2100), and with the same one, half of this slider is the
 * half that people already know. It is the curve of the panel of LR System, which keeps its own copy until both share this module.
 */
object Curve {
    private const val R = 0.5f
    private const val A = 0.17883277f
    private const val B = 0.28466892f
    private const val C = 0.55991073f

    /** From where the finger is (0..1) to what Android keeps. */
    fun toValue(place: Float, range: IntRange): Int {
        val s = place.coerceIn(0f, 1f)
        val light = if (s <= R) (s / R) * (s / R) else exp((s - C) / A) + B
        return (range.first + (light.coerceIn(0f, 12f) / 12f) * (range.last - range.first)).roundToInt().coerceIn(range.first, range.last)
    }

    fun toPlace(value: Int, range: IntRange): Float {
        if (range.last <= range.first) return 0f
        val light = ((value - range.first).toFloat() / (range.last - range.first)).coerceIn(0f, 1f) * 12f
        return (if (light <= 1f) sqrt(light) * R else A * ln(light - B) + C).coerceIn(0f, 1f)
    }
}
