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
import kotlin.math.cos
import kotlin.math.sin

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
            0f to Color(0x00FFFFFF), 0.18f to Color(0x8CD9DEE3), 0.42f to Color(0xFFFFFFFF), 0.62f to Color(0xF2F4F6F8),
            0.84f to Color(0x66A9B2BA), 1f to Color(0x00FFFFFF), startX = 40f, endX = 472f,
        )
    }
    val halo = remember {
        Brush.horizontalGradient(
            0f to Color(0x33FFFFFF), 0.32f to Color(0xFFFFFFFF), 0.72f to Color(0xD9E6EAEE), 1f to Color(0x26FFFFFF), startX = 120f, endX = 392f,
        )
    }
    Canvas(modifier) {
        inUnits {
            val r = reveal.coerceIn(0f, 1f)
            val diskT = ((r - 0.35f) / 0.65f).coerceIn(0f, 1f)
            val haloT = (r / 0.8f).coerceIn(0f, 1f)
            val c = Offset(256f, 256f)
            drawCircle(
                Brush.radialGradient(0.62f to Color(0x14FFFFFF), 1f to Color(0x00FFFFFF), center = c, radius = 150f),
                radius = 150f, center = c, alpha = r,
            )
            scale(0.5f + 0.5f * diskT, 1f, pivot = c) {
                drawPath(Geo.diskFar, disk, alpha = 0.5f * diskT, style = Stroke(3f))
            }
            drawPath(trimmed(Geo.haloTop, haloT), halo, style = Stroke(9f, cap = StrokeCap.Round))
            drawPath(trimmed(Geo.haloBottom, haloT), halo, alpha = 0.55f, style = Stroke(3f, cap = StrokeCap.Round))
            drawCircle(Color(0xE6FFFFFF), radius = 104f, center = c, style = Stroke(2f), alpha = haloT)
            drawCircle(Color.Black, radius = 101f * (0.7f + 0.3f * r), center = c)
            scale(0.5f + 0.5f * diskT, 1f, pivot = c) {
                drawPath(Geo.diskNear, disk, alpha = diskT, style = Stroke(8f, cap = StrokeCap.Round))
            }
        }
    }
}

/** Three segmented hexagon rings (inner thick → outer hairline), traced from the LR Center reference. */
private object HexGeo {
    /** apothem, thickness, segment length — in 512 units. */
    val rings = listOf(Triple(119.2f, 31.1f, 119.9f), Triple(163.3f, 15.6f, 160.7f), Triple(210.6f, 7.8f, 191.2f))

    val paths: List<Path> = rings.map { (a, t, l) ->
        Path().apply {
            for (k in 0 until 6) {
                val ang = Math.toRadians(k * 60.0)
                val nx = cos(ang).toFloat(); val ny = sin(ang).toFloat()
                val dx = -ny; val dy = nx
                val pts = listOf(a - t / 2 to -l / 2, a + t / 2 to -l / 2, a + t / 2 to l / 2, a - t / 2 to l / 2)
                pts.forEachIndexed { i, (u, v) ->
                    val x = 256f + nx * u + dx * v; val y = 256f + ny * u + dy * v
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
        }
    }
}

/**
 * LR Center — three segmented hexagons. [turn] 0→1 regulates: the middle ring turns one sixth forward,
 * the outer ring one sixth back (each lands on an identical pose), and the inner ring draws in and
 * settles. [color] lets the mark go monochrome.
 */
@Composable
fun CenterMark(modifier: Modifier = Modifier, turn: Float = 0f, color: Color = LrCenterPalette.Teal) {
    Canvas(modifier) {
        inUnits {
            val c = Offset(256f, 256f)
            val pulse = kotlin.math.sin(turn.coerceIn(0f, 1f) * Math.PI.toFloat())
            scale(1f - 0.07f * pulse, 1f - 0.07f * pulse, pivot = c) { drawPath(HexGeo.paths[0], color) }
            rotate(60f * turn, pivot = c) { drawPath(HexGeo.paths[1], color) }
            rotate(-60f * turn, pivot = c) { drawPath(HexGeo.paths[2], color, alpha = 1f - 0.25f * pulse) }
        }
    }
}

/** Chevron shield, traced from the LR Gaming reference (512 units). */
private object ShieldGeo {
    private const val S = 0.65f
    private fun poly(vararg p: Int): Path = Path().apply {
        for (i in p.indices step 2) {
            val x = 256f + (p[i] - 576f) * S; val y = 256f + (p[i + 1] - 1257.5f) * S
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    val top = poly(386, 965, 576, 1152, 765, 965, 765, 1070, 576, 1260, 386, 1070)
    val shield = poly(361, 1113, 452, 1205, 452, 1370, 576, 1462, 700, 1370, 700, 1205, 791, 1113, 791, 1197, 774, 1213, 774, 1400, 576, 1550, 378, 1400, 378, 1210, 361, 1195)
    val inner = poly(505, 1237, 578, 1308, 652, 1237, 652, 1328, 578, 1392, 505, 1328)
    val x0 = 256f + (361 - 576) * S
    val x1 = 256f + (791 - 576) * S
}

/** The reference's sweep: blue-violet → crimson → orange, left to right. */
val LrGamingSweep: List<Pair<Float, Color>> = listOf(
    0f to Color(0xFF3A1BCB), 0.2f to Color(0xFF6A0C7C), 0.33f to Color(0xFF9A0550), 0.5f to Color(0xFFD40008),
    0.7f to Color(0xFFE23A02), 0.88f to Color(0xFFEA6400), 1f to Color(0xFFF08A00),
)

/**
 * LR Gaming — chevron shield. [advance] 0→1 drives the chevrons forward (up, toward the point of the
 * shield): the top chevron leads, the inner one follows; the shield stays planted. [mono] draws it flat.
 */
@Composable
fun GamingMark(modifier: Modifier = Modifier, advance: Float = 0f, mono: Color? = null) {
    val sweep = remember { Brush.horizontalGradient(*LrGamingSweep.toTypedArray(), startX = ShieldGeo.x0, endX = ShieldGeo.x1) }
    Canvas(modifier) {
        inUnits {
            fun fill(p: Path) = if (mono != null) drawPath(p, mono) else drawPath(p, sweep)
            fill(ShieldGeo.shield)
            translate(top = -16f * advance) { fill(ShieldGeo.top) }
            translate(top = -9f * advance) { fill(ShieldGeo.inner) }
        }
    }
}
