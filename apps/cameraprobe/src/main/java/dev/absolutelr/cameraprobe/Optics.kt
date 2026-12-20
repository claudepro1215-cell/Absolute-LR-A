package dev.absolutelr.cameraprobe

import kotlin.math.sqrt

object Optics {
    private const val FULL_FRAME_DIAGONAL_MM = 43.27f

    /**
     * 35 mm-equivalent focal length from the real focal length and the sensor's
     * physical size. Approximate: ignores crop from the active array / aspect ratio.
     */
    fun equivalentFocal35(focalMm: Float, sensorWidthMm: Float, sensorHeightMm: Float): Float? {
        val diag = sqrt(sensorWidthMm * sensorWidthMm + sensorHeightMm * sensorHeightMm)
        if (focalMm <= 0f || diag <= 0f) return null
        return focalMm * FULL_FRAME_DIAGONAL_MM / diag
    }

    /** LENS_INFO_MINIMUM_FOCUS_DISTANCE is in diopters; 0 means fixed focus. */
    fun minFocusCm(diopters: Float): Float? = if (diopters <= 0f) null else 100f / diopters

    /** "1/8000 s" for short exposures, "0.5 s" for long ones. */
    fun exposureLabel(ns: Long): String {
        if (ns <= 0) return "?"
        val s = ns / 1e9
        return if (s < 1.0) "1/${kotlin.math.round(1.0 / s).toLong()} s" else String.format(java.util.Locale.ROOT, "%.1f s", s)
    }
}
