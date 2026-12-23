package dev.absolutelr.system.data

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Brightness as the eye sees it. The slider of Android is not proportional to the light: it follows the HLG curve (ITU-R
 * BT.2100). With the same one, half of this slider is the half that people already know.
 */
object Curve {
    private const val R = 0.5f
    private const val A = 0.17883277f
    private const val B = 0.28466892f
    private const val C = 0.55991073f

    /** From where the finger is (0..1) to what Android keeps. */
    fun toSetting(slider: Float, min: Int, max: Int): Int {
        val s = slider.coerceIn(0f, 1f)
        val light = if (s <= R) (s / R) * (s / R) else exp((s - C) / A) + B
        return (min + (light.coerceIn(0f, 12f) / 12f) * (max - min)).roundToInt().coerceIn(min, max)
    }

    fun toSlider(setting: Int, min: Int, max: Int): Float {
        if (max <= min) return 0f
        val light = ((setting - min).toFloat() / (max - min)).coerceIn(0f, 1f) * 12f
        return (if (light <= 1f) sqrt(light) * R else A * ln(light - B) + C).coerceIn(0f, 1f)
    }
}
