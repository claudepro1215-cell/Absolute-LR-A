package dev.absolutelr.camera.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.absolutelr.design.LrText

private fun part(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
private fun ease(x: Float) = x * x * (3 - 2 * x)

/** A supermassive black hole seen almost edge-on: core, photon ring, and its disk crossing in front and bent above. */
fun DrawScope.blackHole(center: Offset, r: Float, core: Float, ring: Float, disk: Float, turn: Float, alpha: Float = 1f) {
    if (alpha <= 0f) return
    // light of the far side of the disk, bent over the top
    if (disk > 0f) {
        for (i in 0 until 4) {
            val q = r * (1.16f + i * 0.085f)
            drawArc(
                Brush.horizontalGradient(0f to Color.Transparent, 0.30f to Color.White, 0.62f to Color.White.copy(alpha = 0.7f), 1f to Color.Transparent, startX = center.x - q * 1.05f, endX = center.x + q * 1.05f),
                180f + (1 - disk) * 90f, 180f * disk, false, Offset(center.x - q, center.y - q), Size(2 * q, 2 * q), alpha = alpha * disk * (0.42f - i * 0.095f), style = Stroke(r * (0.030f - i * 0.005f)),
            )
        }
    }
    // the core shows up by what it hides: a faint light behind it, before the ring closes
    if (core > 0f) { halo(center, r * (0.8f + 0.2f * core), 1.7f, (0.055f * core + 0.055f * ring) * alpha); drawCircle(Color.Black, r * (0.79f + 0.2f * core), center, alpha = alpha * core) }
    if (ring > 0f) {
        drawArc(Color.White, -90f - 180f * ring, 360f * ring, false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), alpha = 0.20f * alpha, style = Stroke(r * 0.09f))
        drawArc(
            Brush.sweepGradient(0f to Color.White.copy(alpha = 0.5f), 0.5f to Color.White, 1f to Color.White.copy(alpha = 0.5f), center = center),
            -90f - 180f * ring, 360f * ring, false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), alpha = alpha, style = Stroke(r * 0.045f, cap = StrokeCap.Round),
        )
    }
    // near side of the disk: thin, crossing in front, with slow streaks
    if (disk > 0f) {
        val w = r * 2.75f * (0.55f + 0.45f * disk)
        scale(1f, 0.105f, center) {
            // body of the disk: soft light that fades outwards, under the streaks
            drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = 0.55f), 0.38f to Color.White.copy(alpha = 0.42f), 1f to Color.Transparent, center = center, radius = w), w, center, alpha = alpha * disk * 0.5f)
            for (i in 0 until 9) {
                val q = r * (1.10f + i * 0.17f) * (w / (r * 2.75f))
                val start = (turn * 360f / (0.7f + i * 0.22f) + i * 71f) % 360f
                drawArc(Color.White, start, 200f, false, Offset(center.x - q, center.y - q), Size(2 * q, 2 * q), alpha = alpha * disk * (0.55f - i * 0.053f), style = Stroke(r * 0.085f))
            }
        }
        drawLine(
            Brush.horizontalGradient(0f to Color.Transparent, 0.34f to Color.White, 0.58f to Color.White, 1f to Color.Transparent, startX = center.x - w, endX = center.x + w),
            Offset(center.x - w, center.y), Offset(center.x + w, center.y), r * 0.022f, alpha = alpha * disk,
        )
    }
}

/**
 * The opening: black → core → ring → disk → name → the ring travels to the shutter. It is drawn over the camera, which is
 * already starting underneath: it delays nothing, and a touch ends it.
 */
@Composable
fun Intro(shutter: () -> Offset?, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val t = remember { Animatable(0f) }
    val out = remember { Animatable(0f) }
    var leave by remember { mutableStateOf(false) }
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) { t.animateTo(1f, tween(1500, easing = LinearEasing)); leave = true }
    LaunchedEffect(leave) { if (leave) { out.animateTo(1f, tween(360, easing = CubicBezierEasing(0.5f, 0f, 0.1f, 1f))); done() } }
    Box(modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { leave = true } }) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - part(out.value, 0.25f, 1f) }.background(Hole.Void))
        IntroFrame({ t.value }, { out.value }, shutter)
        LrText(
            "ABSOLUTE LR", modifier = Modifier.align(Alignment.Center).padding(top = 300.dp).graphicsLayer { alpha = ease(part(t.value, 0.56f, 0.86f)) * (1f - part(out.value, 0f, 0.4f)) },
            style = TextStyle(fontWeight = FontWeight.Light, fontSize = 22.sp, letterSpacing = 0.42.em), color = Hole.Cold,
        )
    }
}

@Composable
fun IntroFrame(t: () -> Float, out: () -> Float, shutter: () -> Offset?) = Canvas(Modifier.fillMaxSize()) {
    val x = t()
    val o = out()
    val home = shutter() ?: Offset(size.width / 2, size.height * 0.86f)
    val from = Offset(size.width / 2, size.height * 0.46f)
    val c = Offset(from.x + (home.x - from.x) * o, from.y + (home.y - from.y) * o)
    val r = size.width * 0.17f * (1f - o) + 39.dp.toPx() * o
    blackHole(c, r, core = ease(part(x, 0.04f, 0.26f)), ring = ease(part(x, 0.18f, 0.55f)), disk = ease(part(x, 0.40f, 0.80f)) * (1f - part(o, 0f, 0.55f)), turn = x * 0.35f, alpha = 1f - part(o, 0.7f, 1f))
}
