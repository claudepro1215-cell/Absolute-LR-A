package dev.absolutelr.system.ui

import android.graphics.Matrix
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SweepGradientShader
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun lit(on: Boolean): State<Float> = animateFloatAsState(if (on) 1f else 0f, spring(1f, 260f), label = "lit")

private val Never = object : State<Float> { override val value = -1f }

/** The light that goes round the edge while the phone has not answered yet: 0 … 1, or below 0 when there is nothing to wait for. */
@Composable
internal fun waiting(busy: Boolean): State<Float> = if (!busy) remember { Never } else rememberInfiniteTransition(label = "wait").animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "wait")

/**
 * The material of the panel: dark marine glass with the edge lit from above on the right, where the hole is. Turned on, the
 * light opens from the inside until it fills it. Everything is drawn from values prepared once; changing [lit] or [orbit] only
 * draws again.
 */
internal fun Modifier.glass(corner: Dp, solid: Float, accent: Color, orbit: () -> Float = { -1f }, lit: () -> Float = { 0f }): Modifier = drawWithCache {
    val r = CornerRadius(corner.toPx().coerceAtMost(size.minDimension / 2))
    val base = Brush.verticalGradient(listOf(Space.MarineHigh.copy(alpha = solid * 0.92f), Space.Marine.copy(alpha = solid)))
    val inside = Brush.linearGradient(listOf(lerp(accent, Space.Sky, 0.34f), accent, lerp(accent, Space.Void, 0.38f)), Offset(size.width, 0f), Offset(size.width * 0.1f, size.height))
    val gleam = Brush.radialGradient(listOf(Space.Ice.copy(alpha = 0.36f), Color.Transparent), Offset(size.width * 0.86f, 0f), (size.maxDimension * 0.62f).coerceAtLeast(1f))
    val rim = Brush.linearGradient(listOf(Space.Ice.copy(alpha = 0.55f), Space.Sky.copy(alpha = 0.20f), Space.Sky.copy(alpha = 0.07f)), Offset(size.width, 0f), Offset(size.width * 0.15f, size.height))
    val line = 1.dp.toPx()
    val edge = Size(size.width - line, size.height - line)
    val edgeRadius = CornerRadius((r.x - line / 2).coerceAtLeast(0f))
    val shape by lazy(LazyThreadSafetyMode.NONE) { Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), r)) } }
    val middle = Offset(size.width / 2, size.height / 2)
    val reach = middle.getDistance() * 1.04f
    val run by lazy(LazyThreadSafetyMode.NONE) { SweepGradientShader(middle, listOf(Color.Transparent, Color.Transparent, Space.Sky.copy(alpha = 0.7f), Space.Ice, Color.Transparent), listOf(0f, 0.62f, 0.86f, 0.98f, 1f)) }
    val turn = Matrix()
    onDrawBehind {
        val k = lit()
        drawRoundRect(base, cornerRadius = r)
        if (k > 0.996f) { drawRoundRect(inside, cornerRadius = r); drawRoundRect(gleam, cornerRadius = r) } else if (k > 0.004f) clipPath(shape) {
            drawCircle(inside, reach * (0.25f + 0.75f * k), middle, alpha = (k * 1.6f).coerceAtMost(1f))
            drawRoundRect(gleam, cornerRadius = r, alpha = k)
        }
        drawRoundRect(rim, Offset(line / 2, line / 2), edge, edgeRadius, alpha = 0.72f + 0.28f * k, style = Stroke(line))
        val o = orbit()
        if (o >= 0f) {
            turn.setRotate(360f * o, middle.x, middle.y)
            run.setLocalMatrix(turn)
            drawRoundRect(ShaderBrush(run), Offset(line, line), Size(size.width - 2 * line, size.height - 2 * line), CornerRadius((r.x - line).coerceAtLeast(0f)), style = Stroke(2 * line))
        }
    }
}
