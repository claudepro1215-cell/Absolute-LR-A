package dev.absolutelr.design.space

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrIcon

val SlabShape = RoundedCornerShape(22.dp)

/**
 * A surface lit from the horizon, which is above: the light falls on its upper edge, more in the middle. [depth]: how far it is from the light, 0 the
 * closest. The further, the darker. That is all the shadow there is: nothing is blurred.
 */
@Composable
fun Slab(modifier: Modifier = Modifier, depth: Int = 0, content: @Composable ColumnScope.() -> Unit) {
    val far = (depth / 6f).coerceIn(0f, 1f)
    Column(
        modifier.fillMaxWidth().clip(SlabShape).drawWithCache {
            val ground = Brush.verticalGradient(listOf(lerp(Space.Marine, Space.Deep, far), lerp(Space.Deep, Space.Abyss, far * 0.7f)))
            val light = 0.62f - 0.42f * far
            val beam = Brush.horizontalGradient(0f to Color.Transparent, 0.18f to Space.Beam.copy(alpha = light * 0.35f), 0.5f to Space.Sky.copy(alpha = light), 0.82f to Space.Beam.copy(alpha = light * 0.35f), 1f to Color.Transparent)
            val line = 1.dp.toPx(); val r = CornerRadius(22.dp.toPx())
            onDrawBehind {
                drawRect(ground)
                drawRoundRect(Space.Line, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), r, style = Stroke(line), alpha = 0.55f)
                drawRect(beam, Offset.Zero, Size(size.width, line))
            }
        },
        content = content,
    )
}

/** Between two rows of a slab. */
@Composable
fun Seam(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().drawBehind { drawLine(Space.Line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx(), alpha = 0.7f) })

/** A sign inside an orbit. [lit]: it is something of LR, and not a door to somewhere else. */
@Composable
fun Orbit(icon: ImageVector, modifier: Modifier = Modifier, lit: Boolean = true, size: Dp = 46.dp) {
    Box(
        modifier.size(size).drawBehind {
            val w = 1.4.dp.toPx()
            val o = Offset(w, w); val s = Size(this.size.width - 2 * w, this.size.height - 2 * w)
            drawCircle(Space.Void, alpha = if (lit) 0.9f else 0.5f)
            if (lit) {
                drawArc(Space.Line, 0f, 360f, false, o, s, style = Stroke(w))
                drawArc(Brush.sweepGradient(0f to Color.Transparent, 0.5f to Color.Transparent, 0.62f to Space.Beam, 0.75f to Space.Ice, 0.88f to Space.Beam, 1f to Color.Transparent), 180f, 180f, false, o, s, style = Stroke(w))
            } else drawArc(Space.Line, 0f, 360f, false, o, s, style = Stroke(1.dp.toPx()))
        },
        contentAlignment = Alignment.Center,
    ) { LrIcon(icon, tint = if (lit) Space.Ice else Space.Titanium, size = size * 0.46f) }
}
