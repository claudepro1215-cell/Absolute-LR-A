package dev.absolutelr.camera.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.DarkLrColors
import dev.absolutelr.design.LocalLrColors
import dev.absolutelr.design.LocalLrContentColor
import dev.absolutelr.design.LrColors
import dev.absolutelr.design.LrTheme
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The camera's palette: an event horizon (almost black), a white photon ring, and cyan only as an accent. */
object Hole {
    val Void = Color(0xFF050609)
    val Graphite = Color(0xFF0B0E13)
    val Titanium = Color(0xFF18212B)
    val Cold = Color(0xFFF1F5F8)
    val Light = Color(0xFFFFFFFF)
    val Cyan = Color(0xFF56CFE1)
    val Deep = Color(0xFF173B57)

    val colors: LrColors = DarkLrColors.copy(
        background = Void, surface = Graphite, surfaceRaised = Titanium, outline = Color(0x1AF1F5F8), accent = Cyan, accentContainer = Deep,
        textPrimary = Cold, textSecondary = Color(0xB3F1F5F8), textTertiary = Color(0x7AF1F5F8), scrim = Color(0xE6050609),
    )
}

@Composable
fun HoleTheme(content: @Composable () -> Unit) = LrTheme(accent = Hole.Cyan) {
    CompositionLocalProvider(LocalLrColors provides Hole.colors, LocalLrContentColor provides Hole.Cold, content = content)
}

// ================================================================== the ring

/**
 * Photon ring of a black hole. Light turning towards the viewer is brighter than light turning away, so the ring is never
 * even: [angle] says where the bright side is. That asymmetry is what gives it depth without any glow effect.
 */
fun DrawScope.photonRing(center: Offset, radius: Float, width: Float, angle: Float, alpha: Float = 1f, floor: Float = 0.34f) {
    rotate(angle, center) {
        drawCircle(
            Brush.sweepGradient(
                0f to Color.White, 0.18f to Color.White.copy(alpha = 0.92f), 0.5f to Color.White.copy(alpha = floor), 0.82f to Color.White.copy(alpha = 0.92f), 1f to Color.White, center = center,
            ),
            radius, center, alpha = alpha, style = Stroke(width),
        )
    }
}

/** Faint light around the ring. One gradient, no blur. */
fun DrawScope.halo(center: Offset, radius: Float, reach: Float, alpha: Float) {
    val r = radius * reach
    drawCircle(Brush.radialGradient(0f to Color.Transparent, (1f / reach) * 0.985f to Color.Transparent, 1f / reach to Color.White.copy(alpha = alpha), 1f to Color.Transparent, center = center, radius = r), r, center)
}

/** The dark core: black in the middle, barely lit at the edge. */
fun DrawScope.core(center: Offset, radius: Float) {
    drawCircle(Brush.radialGradient(0f to Hole.Void, 0.72f to Hole.Void, 1f to Hole.Titanium, center = center, radius = radius), radius, center)
}

/** Matter falling in: short arcs at different radii that turn faster the closer they are, as gravity demands. */
fun DrawScope.accretion(center: Offset, inner: Float, outer: Float, turn: Float, alpha: Float, arcs: Int = 7) {
    for (i in 0 until arcs) {
        val t = (i + 0.5f) / arcs
        val r = inner + (outer - inner) * t
        val speed = 1f / (0.6f + t * 1.5f)
        val start = (turn * 360f * speed + i * 137.5f) % 360f
        val sweep = 58f - 26f * t
        drawArc(Color.White, start, sweep, false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), alpha = alpha * (0.55f - 0.42f * t), style = Stroke(1.2f + (1 - t) * 1.6f, cap = StrokeCap.Round))
    }
}

/** Turns forever. Only used while something is really happening. */
@Composable
fun rememberTurn(periodMs: Int = 5200): Float {
    val t = rememberInfiniteTransition(label = "turn")
    val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart), label = "turn")
    return v
}

/**
 * Work in progress: the ring closes with the real fraction of finished work ([progress] is read on every frame). null
 * means that the amount is not known yet, and then the ring does not pretend: only the disk turns.
 */
@Composable
fun ProgressHole(progress: () -> Float?, modifier: Modifier = Modifier, size: Dp = 96.dp, ai: Boolean = false, disk: Boolean = true, content: @Composable () -> Unit = {}) {
    val turn = rememberTurn()
    val shown = remember { mutableStateOf<Float?>(null) }
    val read by rememberUpdatedState(progress)
    LaunchedEffect(Unit) { while (true) withFrameNanos { shown.value = read() } }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(this.size.width / 2, this.size.height / 2)
            val r = this.size.minDimension * (if (disk) 0.33f else 0.44f)
            val w = (this.size.minDimension * 0.035f).coerceAtLeast(2f)
            if (disk) accretion(c, r * 1.12f, r * 1.46f, turn, 0.8f)
            drawCircle(Color.White.copy(alpha = 0.14f), r, c, style = Stroke(w))
            val p = shown.value
            if (p != null && p > 0f) {
                drawArc(if (ai) Hole.Cyan else Color.White, -90f, 360f * p, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(w, cap = StrokeCap.Round))
                val a = (-90f + 360f * p) / 180f * PI.toFloat()
                drawCircle(Color.White, w * 0.95f, Offset(c.x + r * cos(a), c.y + r * sin(a)))
            }
        }
        content()
    }
}

// ================================================================== the shutter

/** What the shutter is about to do; changes its core, never its place or size. */
enum class ShutterLook { PHOTO, LIVE, NIGHT, VIDEO, RECORDING }

/**
 * The shutter. A dark core inside the photon ring: pressing makes the ring fall in, letting go makes it spring out. The
 * photo is asked for on release with the time of the touch, and nothing here waits for an animation.
 *
 * [exposing]: ms that the camera needs for this photo (0 = instant); the ring shows it as cyan light going round.
 */
@Composable
fun Shutter(
    look: ShutterLook, enabled: Boolean, exposing: Long, bump: Int, label: String?, onPress: () -> Unit, onShoot: (Long) -> Unit, modifier: Modifier = Modifier, size: Dp = 86.dp,
) {
    val scope = rememberCoroutineScope()
    val fall = remember { Animatable(0f) }       // 0 idle, 1 pressed
    val wave = remember { Animatable(1f) }       // expanding ring after the shot
    val turn = remember { Animatable(-38f) }
    val busy = remember { Animatable(0f) }
    val on by rememberUpdatedState(enabled)
    val shoot by rememberUpdatedState(onShoot)
    val press by rememberUpdatedState(onPress)
    var seen by remember { mutableLongStateOf(bump.toLong()) }

    LaunchedEffect(bump) {
        if (seen == bump.toLong()) return@LaunchedEffect
        seen = bump.toLong()
        launch { wave.snapTo(0f); wave.animateTo(1f, tween(420)) }
        launch { turn.animateTo(turn.value + 180f, spring(0.86f, 90f)) }
    }
    LaunchedEffect(look) { turn.animateTo(turn.value + 60f, spring(0.9f, 120f)) }
    LaunchedEffect(exposing) {
        if (exposing > 120) { busy.snapTo(0f); busy.animateTo(1f, tween(exposing.toInt(), easing = LinearEasing)) } else busy.snapTo(0f)
    }
    val corner = remember { Animatable(0f) }
    LaunchedEffect(look == ShutterLook.RECORDING) { corner.animateTo(if (look == ShutterLook.RECORDING) 1f else 0f, spring(0.8f, 500f)) }

    Box(
        modifier.size(size + 24.dp)
            .semantics { role = Role.Button; contentDescription = label ?: "Disparar"; onClick { shoot(android.os.SystemClock.elapsedRealtimeNanos()); true } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!on) return@awaitEachGesture
                    // the clock of the touch itself: uptime → elapsedRealtime
                    val lag = android.os.SystemClock.uptimeMillis() - down.uptimeMillis
                    val at = android.os.SystemClock.elapsedRealtimeNanos() - lag * 1_000_000L
                    press()
                    scope.launch { fall.animateTo(1f, spring(1f, 2600f)) }
                    val up = waitForUpOrCancellation()
                    scope.launch { fall.animateTo(0f, spring(0.42f, 620f)) }
                    if (up != null) shoot(at)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(this.size.width / 2, this.size.height / 2)
            val dim = if (enabled) 1f else 0.4f
            val base = size.toPx() / 2 - 4.dp.toPx()
            val f = fall.value
            val ring = base * (1f - 0.085f * f)
            val w = 4.5.dp.toPx() * (1f + 0.35f * f)
            halo(c, ring, 1.26f, 0.13f * dim)
            if (wave.value < 1f) drawCircle(Color.White, ring * (0.86f + 0.42f * wave.value), c, alpha = (1f - wave.value) * 0.55f, style = Stroke(1.5.dp.toPx()))
            core(c, ring - w * 1.7f - 2.dp.toPx() * f)
            photonRing(c, ring, w, turn.value, dim)
            if (busy.value > 0f && busy.value < 1f) drawArc(Hole.Cyan, -90f, 360f * busy.value, false, Offset(c.x - ring, c.y - ring), Size(2 * ring, 2 * ring), style = Stroke(w, cap = StrokeCap.Round))
            val inner = ring - w * 1.7f
            when (look) {
                ShutterLook.LIVE -> { drawCircle(Color.White, inner * 0.62f, c, alpha = 0.55f * dim, style = Stroke(1.6.dp.toPx())); drawCircle(Color.White, inner * 0.2f, c, alpha = 0.9f * dim) }
                ShutterLook.NIGHT -> { val r = inner * 0.34f; drawCircle(Color.White, r, c, alpha = 0.92f * dim); drawCircle(Hole.Void, r * 0.92f, Offset(c.x + r * 0.48f, c.y - r * 0.30f)) }
                ShutterLook.VIDEO, ShutterLook.RECORDING -> {
                    val k = corner.value
                    val r = inner * (0.40f - 0.06f * k)
                    drawRoundRect(Color.White, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), androidx.compose.ui.geometry.CornerRadius(r * (1f - 0.72f * k)), alpha = dim)
                }
                ShutterLook.PHOTO -> Unit
            }
        }
    }
}
