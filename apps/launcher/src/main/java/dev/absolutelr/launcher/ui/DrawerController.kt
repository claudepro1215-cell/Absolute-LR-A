package dev.absolutelr.launcher.ui

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Owns the drawer position (0 = home, 1 = drawer) and follows the finger 1:1.
 *
 * Performance contract: [progress] is only read inside graphicsLayer/draw lambdas,
 * so a drag frame touches the draw phase only — no recomposition, no relayout.
 * Composition only reacts to [isVisible]/[isOpen], which flip once per gesture.
 */
@Stable
class DrawerController(private val scope: CoroutineScope) {
    private var travel by mutableFloatStateOf(0f)
    var progress: Float
        get() = travel
        private set(v) { travel = v; onProgress(v) }

    /** The hole behind follows the gesture. Called on every step: it must not touch composition. */
    var onProgress: (Float) -> Unit = {}

    /** Screen height in px; the drag distance that maps to a full open. */
    var heightPx: Float = 1f

    /** Called whenever a close starts (clear search, hide keyboard). */
    var onClose: () -> Unit = {}

    /** Motion speed from the user's settings (REDUCED = no animation). */
    var motion: MotionSpeedSpec = MotionSpeedSpec.NORMAL

    val isVisible: Boolean by derivedStateOf { progress > 0.001f }
    val isOpen: Boolean by derivedStateOf { progress > 0.999f }

    private var job: Job? = null

    /** dy in px, positive = finger moving down. */
    fun dragBy(dy: Float): Float {
        job?.cancel()
        val before = progress
        progress = (progress - dy / heightPx).coerceIn(0f, 1f)
        return (before - progress) * heightPx // px actually consumed, same sign as dy
    }

    /** Decide open/closed from release velocity (px/s, positive = finger moving up). */
    fun settle(velocityUp: Float) = animateTo(settleTarget(progress, velocityUp), velocityUp)

    fun animateTo(target: Float, velocityUp: Float = 0f) {
        job?.cancel()
        if (target == 0f) onClose()
        if (motion.reduced) {
            progress = target
            return
        }
        job = scope.launch {
            animate(
                initialValue = progress,
                targetValue = target,
                initialVelocity = velocityUp / heightPx,
                animationSpec = motion.panel(),
            ) { value, _ -> progress = value }
        }
    }

    /** Fully open without animation (screenshot tests, restoring state). */
    fun snapOpen() {
        job?.cancel()
        progress = 1f
    }

    fun snapClosed() {
        job?.cancel()
        progress = 0f
        onClose()
    }

    /**
     * Lets the app grid hand over its scroll: dragging down at the top of the grid
     * closes the drawer, dragging up on a half-open drawer opens it first.
     */
    val nestedScroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y < 0f && progress < 1f) return Offset(0f, dragBy(available.y))
            return Offset.Zero
        }

        @Suppress("DEPRECATION") // NestedScrollSource.Drag: renamed UserInput in newer Compose
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y > 0f && source == NestedScrollSource.Drag) return Offset(0f, dragBy(available.y))
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (progress < 1f) {
                settle(-available.y)
                return available
            }
            return Velocity.Zero
        }
    }

    companion object {
        const val FLING_PX_S = 1200f

        /** A fling decides by direction; a slow release snaps to the nearer end. */
        fun settleTarget(progress: Float, velocityUp: Float): Float = when {
            velocityUp > FLING_PX_S -> 1f
            velocityUp < -FLING_PX_S -> 0f
            progress > 0.5f -> 1f
            else -> 0f
        }
    }
}
