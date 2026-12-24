package dev.absolutelr.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * How home comes into view: coming back from an app, the page settles into its place and its pieces follow each other; when the
 * launcher starts, the apps come in as soon as they are known instead of popping. Everything is read while drawing: no piece is
 * composed or measured again.
 */
@Stable
internal class Presence(private val scope: CoroutineScope?, here: Boolean = true) {
    private val page = Animatable(1f)
    private val pieces = Animatable(if (here) 1f else 0f)
    private var job: Job? = null
    private var known = here
    var motion: MotionSpeedSpec = MotionSpeedSpec.NORMAL

    val pageAt: Float get() = page.value

    /** 0 … 1 for the piece number [order], each one a little after the one before. */
    fun at(order: Int): Float = lagged(pieces.value, order)

    private fun run(from: Boolean) {
        job?.cancel()
        job = scope?.launch(start = CoroutineStart.UNDISPATCHED) {
            if (motion.reduced) { page.snapTo(1f); pieces.snapTo(1f); return@launch }
            if (from) { page.snapTo(0f); pieces.snapTo(0f); launch { page.animateTo(1f, spring(0.95f, 620f * motion.scale, 0.001f)) } }
            pieces.animateTo(1f, spring(0.95f, 480f * motion.scale, 0.001f))
        }
    }

    /** The apps are known: the first time, they come in. */
    fun ready() { if (!known) { known = true; run(false) } }

    /** The launcher is in front again. */
    fun back() { if (known) run(true) }

    companion object {
        private const val STEP = 0.045f
        private const val LAST = 9

        fun lagged(t: Float, order: Int): Float {
            if (t >= 1f) return 1f
            val late = STEP * order.coerceIn(0, LAST)
            return ((t - late) / (1f - STEP * LAST)).coerceIn(0f, 1f)
        }
    }
}

/** Where nothing says otherwise (previews, screenshots), everything is already in its place. */
internal val LocalPresence = staticCompositionLocalOf { Presence(null) }

/** [flat] = nothing in it is on top of anything else, nor casts a shadow. */
internal fun Modifier.arrive(order: Int, presence: Presence, flat: Boolean = true): Modifier = graphicsLayer {
    val p = presence.at(order)
    if (p < 1f) {
        val e = 1f - (1f - p) * (1f - p)
        alpha = e
        translationY = (1f - e) * 18.dp.toPx()
        // fading does not need a copy of the row to one side
        compositingStrategy = if (flat) CompositingStrategy.ModulateAlpha else CompositingStrategy.Auto
    }
}

/** A piece whose place in a column changed goes there instead of jumping. [gap] = space between one and the next, in dp. */
@Composable
internal fun Modifier.follow(index: Int, gap: Float = 0f): Modifier {
    val at = remember { Animatable(index.toFloat()) }
    val motion = LocalMotion.current
    LaunchedEffect(index) { if (motion.reduced) at.snapTo(index.toFloat()) else at.animateTo(index.toFloat(), motion.panel()) }
    return graphicsLayer { val off = at.value - index; if (off != 0f) translationY = off * (size.height + gap.dp.toPx()) }
}
