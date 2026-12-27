package dev.absolutelr.optimizer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import dev.absolutelr.design.space.Gravity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlin.math.exp



/** A page that was opened. It comes out of [from], the place that was touched, and goes back into it. [focus]: what to point at inside. */
@Stable
class Layer(val page: Page, val from: Rect?, val focus: String?, deep: Float) {
    /** 0: still inside what was touched. 1: it is all there is. */
    val depth = Animatable(deep)
    var leaving by mutableStateOf(false)
}

/**
 * Where the person is. Pages are layers over the start, each one with its own spring: opening, going back and going back with the finger are the same
 * movement, and any of them can be interrupted.
 */
@Stable
class Stage(private val scope: CoroutineScope, private val still: Boolean, pages: List<Pair<Page, String?>> = emptyList()) {
    val layers = mutableStateListOf<Layer>().apply { pages.forEach { (p, f) -> add(Layer(p, null, f, 1f)) } }
    val top: Layer? get() = layers.lastOrNull { !it.leaving }

    fun open(page: Page, from: Rect? = null, focus: String? = null) {
        if (top?.page == page && (page != Page.APP || top?.focus == focus)) return
        // LR Settings can be asked for from any page, also from one that was opened from it: then it is gone back to, and the way out does not get longer each time
        if (page == Page.SETTINGS && layers.any { it.page == page && !it.leaving }) { val t = top; layers.removeAll(layers.drop(layers.indexOfLast { it.page == page && !it.leaving } + 1).filter { it !== t }); close(t); return }
        val l = Layer(page, from?.takeIf { it.width > 1f && it.height > 1f }, focus, 0f)
        layers += l
        scope.launch { if (still) l.depth.snapTo(1f) else l.depth.animateTo(1f, Gravity.fall()) }
    }

    fun close(l: Layer? = top) {
        if (l == null || l.leaving) return
        l.leaving = true
        scope.launch { try { if (still) l.depth.snapTo(0f) else l.depth.animateTo(0f, Gravity.fall()) } finally { layers.remove(l) } }
    }

    /** The finger thought better of it. */
    fun stay(l: Layer) { scope.launch { l.depth.animateTo(1f, Gravity.fall()) } }

    companion object {
        fun saver(scope: CoroutineScope, still: Boolean): Saver<Stage, Any> = listSaver({ s -> s.layers.filter { !it.leaving }.map { if (it.page == Page.APP) "app:${it.focus}" else it.page.name } }, { l -> Stage(scope, still, l.mapNotNull { Page.of(it) }) })
    }
}

/** What moves the matter of the hole. It turns when something happens and comes to rest by itself: at rest it asks for no frames. */
@Stable
class Spin {
    var turn by mutableFloatStateOf(0f)
        private set
    private var speed = 0f
    private val bell = Channel<Unit>(Channel.CONFLATED)

    fun kick(v: Float) { speed = (speed + v).coerceIn(-4f, 4f); bell.trySend(Unit) }

    /** For the pictures of the tests, where there is no clock. */
    internal fun nudge(by: Float) { turn += by }

    suspend fun run() {
        for (x in bell) {
            var last = withFrameNanos { it }
            while (kotlin.math.abs(speed) > 0.03f) withFrameNanos { now ->
                val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now
                turn += speed * dt
                speed *= exp(-dt * 1.15f)
            }
            speed = 0f
        }
    }
}

/** Remembers where something is, to be able to come out of it. It costs nothing while nobody asks. */
class Spot { internal var at: LayoutCoordinates? = null; fun rect(): Rect? = at?.takeIf { it.isAttached }?.boundsInRoot() }
fun Modifier.spot(s: Spot) = onPlaced { s.at = it }

/** The hole through which a page is seen while it opens: from the place that was touched to the whole screen. */
internal class Opening(private val from: Rect, private val d: Float, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = corner * (1 - d * d)
        return Outline.Rounded(RoundRect(lerp(from.left, 0f, d), lerp(from.top, 0f, d), lerp(from.right, size.width, d), lerp(from.bottom, size.height, d), r, r))
    }
}

internal fun smooth(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }
