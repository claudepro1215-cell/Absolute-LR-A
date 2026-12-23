package dev.absolutelr.launcher.data

import kotlin.math.abs
import kotlin.math.exp

/** Geometry of the alphabet at the edge. Pure: positions in, positions out. All in the same unit. */
object RailMath {
    /** Distance between letters: the ideal one, or less if they do not fit. */
    fun pitch(available: Float, count: Int, ideal: Float): Float = if (count <= 0) ideal else minOf(ideal, available / count)

    /** Which letter is at [y] of a rail that starts at 0. Outside, the nearest. */
    fun at(y: Float, pitch: Float, count: Int): Int = if (count <= 0 || pitch <= 0f) -1 else (y / pitch).toInt().coerceIn(0, count - 1)

    /** 1 under the finger, falling smoothly to 0 about four letters away. */
    fun swell(letterY: Float, fingerY: Float, pitch: Float): Float {
        val d = abs(letterY - fingerY) / (pitch * 2.1f)
        return if (d > 3f) 0f else exp(-d * d)
    }
}
