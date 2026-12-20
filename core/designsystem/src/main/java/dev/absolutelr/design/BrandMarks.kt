package dev.absolutelr.design

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser

/**
 * The three brand marks, drawn from the same geometry as tools/brand (512-unit space) so they can be
 * animated part by part. Static uses (app icons) use the generated vector drawables.
 */
private fun p(d: String): Path = PathParser().parsePathString(d).toPath()

private object Geo {
    val diskFar = p("M40,262 A216,30 0 0,1 472,262")
    val diskNear = p("M40,262 A216,30 0 0,0 472,262")
    val haloTop = p("M122,262 C122,150 186,116 256,116 C326,116 390,150 390,262")
    val haloBottom = p("M150,268 C156,352 204,378 256,378 C308,378 356,352 362,268")
    val centerArcs = listOf(
        "M297.6,85.0 A176,176 0 0,1 427.0,214.4", "M427.0,297.6 A176,176 0 0,1 297.6,427.0",
        "M214.4,427.0 A176,176 0 0,1 85.0,297.6", "M85.0,214.4 A176,176 0 0,1 214.4,85.0",
    ).map(::p)
    val centerDots = listOf(Offset(380.5f, 131.5f), Offset(380.5f, 380.5f), Offset(131.5f, 380.5f), Offset(131.5f, 131.5f))
    val amber = p("M104,118 L220,118 L416,262 L300,262 Z")
    val violet = p("M104,394 L220,394 L368,288 L252,288 Z")
}

private inline fun DrawScope.inUnits(block: DrawScope.() -> Unit) {
    val s = size.minDimension / 512f
    translate((size.width - 512f * s) / 2f, (size.height - 512f * s) / 2f) {
        scale(s, s, pivot = Offset.Zero) { block() }
    }
}

private fun trimmed(path: Path, fraction: Float): Path {
    if (fraction >= 1f) return path
    val m = PathMeasure().apply { setPath(path, false) }
    return Path().also { m.getSegment(0f, m.length * fraction.coerceIn(0f, 1f), it, true) }
}

/**
 * ABSOLUTE LR — supermassive black hole: event horizon, photon ring, accretion disk with its far side
 * lensed over and under the shadow. [reveal] 0→1 draws it in (start-up animation).
 */
@Composable
fun AbsoluteMark(modifier: Modifier = Modifier, reveal: Float = 1f) {
    val disk = remember {
        Brush.horizontalGradient(
            0f to Color(0x00173B57), 0.2f to Color(0xB356CFE1), 0.4f to Color(0xFFEAF3F8), 0.6f to Color(0xCCEAF3F8),
            0.82f to Color(0x8C2A5F80), 1f to Color(0x00173B57), startX = 40f, endX = 472f,
        )
    }
    val halo = remember {
        Brush.horizontalGradient(
            0f to Color(0x2656CFE1), 0.3f to Color(0xF2EAF3F8), 0.7f to Color(0xBFC9EBF2), 1f to Color(0x1A173B57), startX = 120f, endX = 392f,
        )
    }
    Canvas(modifier) {
        inUnits {
            val r = reveal.coerceIn(0f, 1f)
            val diskT = ((r - 0.35f) / 0.65f).coerceIn(0f, 1f)
            val haloT = (r / 0.8f).coerceIn(0f, 1f)
            val c = Offset(256f, 256f)
            drawCircle(
                Brush.radialGradient(0.62f to Color(0x1A56CFE1), 1f to Color(0x0056CFE1), center = c, radius = 150f),
                radius = 150f, center = c, alpha = r,
            )
            scale(0.5f + 0.5f * diskT, 1f, pivot = c) {
                drawPath(Geo.diskFar, disk, alpha = 0.5f * diskT, style = Stroke(3f))
            }
            drawPath(trimmed(Geo.haloTop, haloT), halo, style = Stroke(9f, cap = StrokeCap.Round))
            drawPath(trimmed(Geo.haloBottom, haloT), halo, alpha = 0.55f, style = Stroke(3f, cap = StrokeCap.Round))
            drawCircle(Color(0xE6EAF3F8), radius = 104f, center = c, style = Stroke(2f), alpha = haloT)
            drawCircle(Color.Black, radius = 101f * (0.7f + 0.3f * r), center = c)
            scale(0.5f + 0.5f * diskT, 1f, pivot = c) {
                drawPath(Geo.diskNear, disk, alpha = diskT, style = Stroke(8f, cap = StrokeCap.Round))
            }
        }
    }
}

/** LR Center — regulation core. [spin] rotates the outer ring (degrees), [core] scales the core. */
@Composable
fun CenterMark(modifier: Modifier = Modifier, spin: Float = 0f, core: Float = 1f) {
    val coreBrush = remember {
        Brush.linearGradient(listOf(Color(0xFF34B083), Color(0xFF0F7A55)), start = Offset(186f, 186f), end = Offset(326f, 326f))
    }
    Canvas(modifier) {
        inUnits {
            val c = Offset(256f, 256f)
            rotate(spin, pivot = c) {
                Geo.centerArcs.forEach { drawPath(it, LrCenterPalette.Jade, style = Stroke(13f, cap = StrokeCap.Round)) }
                Geo.centerDots.forEach { drawCircle(LrCenterPalette.Mint, 9f, it) }
            }
            drawCircle(LrCenterPalette.Mint.copy(alpha = 0.35f), 122f, c, style = Stroke(4f))
            scale(core, core, pivot = c) {
                rotate(45f, pivot = c) {
                    drawRoundRect(coreBrush, topLeft = Offset(196f, 196f), size = androidx.compose.ui.geometry.Size(120f, 120f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(24f))
                }
                drawCircle(LrCenterPalette.Ground, 21f, c)
            }
        }
    }
}

/** LR Gaming — split chevron. [advance] 0→1 pushes the blades forward (amber leads, violet follows). */
@Composable
fun GamingMark(modifier: Modifier = Modifier, advance: Float = 0f) {
    val amber = remember { Brush.linearGradient(listOf(Color(0xFFF5B04A), Color(0xFFE37A22)), start = Offset(104f, 118f), end = Offset(416f, 262f)) }
    val violet = remember { Brush.linearGradient(listOf(Color(0xFF3F2780), Color(0xFF8A6AE8)), start = Offset(104f, 394f), end = Offset(372f, 286f)) }
    Canvas(modifier) {
        inUnits {
            translate(left = 34f * advance) { drawPath(Geo.amber, amber) }
            translate(left = 20f * advance) { drawPath(Geo.violet, violet) }
        }
    }
}
