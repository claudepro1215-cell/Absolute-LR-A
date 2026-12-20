package dev.absolutelr.launcher.data

/** Pure sizing rule for one-line text (the clock): shrink to fit with a 2 % margin, never grow. */
object ClockFit {
    fun scale(needed: Float, available: Float): Float =
        if (needed <= 0f || available <= 0f) 1f else minOf(1f, available * 0.98f / needed)
}
