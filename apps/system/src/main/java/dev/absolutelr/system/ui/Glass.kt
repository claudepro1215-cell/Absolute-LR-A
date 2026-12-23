package dev.absolutelr.system.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun lit(on: Boolean): State<Float> = animateFloatAsState(if (on) 1f else 0f, spring(1f, 520f), label = "lit")

/**
 * The material of the panel: dark marine glass with the edge lit from above on the right, where the hole is. Turned on, the
 * light goes inside. Everything is drawn from values prepared once; changing [lit] only draws again.
 */
internal fun Modifier.glass(corner: Dp, solid: Float, accent: Color, lit: () -> Float = { 0f }): Modifier = drawWithCache {
    val r = CornerRadius(corner.toPx().coerceAtMost(size.minDimension / 2))
    val base = Brush.verticalGradient(listOf(Space.MarineHigh.copy(alpha = solid * 0.92f), Space.Marine.copy(alpha = solid)))
    val inside = Brush.linearGradient(listOf(lerp(accent, Space.Sky, 0.34f), accent, lerp(accent, Space.Void, 0.38f)), Offset(size.width, 0f), Offset(size.width * 0.1f, size.height))
    val gleam = Brush.radialGradient(listOf(Space.Ice.copy(alpha = 0.36f), Color.Transparent), Offset(size.width * 0.86f, 0f), (size.maxDimension * 0.62f).coerceAtLeast(1f))
    val rim = Brush.linearGradient(listOf(Space.Ice.copy(alpha = 0.55f), Space.Sky.copy(alpha = 0.20f), Space.Sky.copy(alpha = 0.07f)), Offset(size.width, 0f), Offset(size.width * 0.15f, size.height))
    val line = 1.dp.toPx()
    val edge = Size(size.width - line, size.height - line)
    val edgeRadius = CornerRadius((r.x - line / 2).coerceAtLeast(0f))
    onDrawBehind {
        val k = lit()
        drawRoundRect(base, cornerRadius = r)
        if (k > 0.004f) { drawRoundRect(inside, cornerRadius = r, alpha = k); drawRoundRect(gleam, cornerRadius = r, alpha = k) }
        drawRoundRect(rim, Offset(line / 2, line / 2), edge, edgeRadius, alpha = 0.72f + 0.28f * k, style = Stroke(line))
    }
}
