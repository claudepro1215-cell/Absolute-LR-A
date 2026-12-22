package dev.absolutelr.camera.ui

import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.absolutelr.camera.CameraUi
import dev.absolutelr.camera.LrMode
import dev.absolutelr.camera.capture.FlashSetting
import dev.absolutelr.camera.capture.FocusState
import dev.absolutelr.camera.capture.ProSettings
import dev.absolutelr.camera.phone.PhoneCamera
import dev.absolutelr.camera.preview.PreviewMeter
import dev.absolutelr.camera.process.JobView
import dev.absolutelr.camera.store.CameraSettings
import dev.absolutelr.camera.store.Look
import dev.absolutelr.camera.store.PhotoAspect
import dev.absolutelr.camera.store.PhotoEngine
import dev.absolutelr.camera.store.Profile
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Everything the camera screen can ask for. One stable object, so the screen does not redraw because of new lambdas. */
@Stable
class CameraActions(
    val shutter: (Long) -> Unit = {},
    val mode: (LrMode) -> Unit = {},
    val flash: () -> Unit = {},
    val zoomTo: (Float) -> Unit = {},
    val zoomBy: (Float) -> Unit = {},
    /** u, v in the picture (0..1); x, y in pixels of the view; hold = lock. */
    val focus: (Float, Float, Float, Float, Boolean) -> Unit = { _, _, _, _, _ -> },
    val clearFocus: () -> Unit = {},
    val ev: (Float) -> Unit = {},
    val flip: () -> Unit = {},
    val gallery: () -> Unit = {},
    val settings: () -> Unit = {},
    val change: ((CameraSettings) -> CameraSettings) -> Unit = {},
    val pro: ((ProSettings) -> ProSettings) -> Unit = {},
    val explore: () -> Unit = {},
    /** Opens the camera app that came with the phone; null if there is none. */
    val phoneCamera: (() -> Unit)? = null,
    val pauseVideo: () -> Unit = {},
    /** A choice that only applies by opening the camera again (video size and rate). */
    val reopen: () -> Unit = {},
    val clearNotice: (Long) -> Unit = {},
    /** Centre of the shutter on screen, for the opening animation. */
    val shutterAt: (Offset) -> Unit = {},
)

/** What the viewfinder assistant draws; null when nothing is asked for. */
class Assist(val histogram: PreviewMeter.Histogram?, val overlay: ImageBitmap?)

fun mp(v: Float) = if (v >= 20f) "${v.roundToInt()} MP" else String.format(Locale("es", "AR"), "%.1f MP", v)

/**
 * The camera screen, without any camera: [viewfinder] draws the picture. That separation lets the same screen be drawn on
 * the build server for review.
 */
@Composable
fun CameraChrome(
    ui: CameraUi, set: CameraSettings, jobs: List<JobView>, progress: () -> Float?, thumb: ImageBitmap?, actions: CameraActions, turn: Float, roll: () -> Float?, assist: Assist?, startQuick: Boolean = false,
    subject: () -> Offset? = { null }, viewfinder: @Composable () -> Unit,
) {
    val view = LocalView.current
    var quick by remember { mutableStateOf(startQuick) }
    val lean = rememberLean(turn)
    val tick: () -> Unit = remember(set.haptics) { { if (set.haptics) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } }
    var mode by remember { mutableStateOf(ui.mode) }
    LaunchedEffect(ui.mode) { if (mode != ui.mode) { mode = ui.mode; quick = false } }
    BackHandler(quick) { quick = false }
    BoxWithConstraints(Modifier.fillMaxSize().background(Hole.Void)) {
        val wide = !ui.mode.own && ui.mode == LrMode.VIDEO || (set.aspect == PhotoAspect.R16_9 && ui.mode.own)
        val top = if (wide) 0.dp else 88.dp
        val full = maxWidth
        val h: Dp = if (wide) full * 16f / 9f else full * 4f / 3f
        val shown = minOf(h, maxHeight - top)
        // ---------------------------------------------------------------- picture
        Box(Modifier.padding(top = top).fillMaxWidth().height(shown).clipToBounds()) {
            Box(Modifier.align(Alignment.TopCenter).requiredHeight(h).requiredWidth(if (ui.mode.own) h * 3f / 4f else full)) { viewfinder() }
            Freeze(ui.frozen, ui.ready)
            assist?.overlay?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = androidx.compose.ui.graphics.FilterQuality.None) }
            Guides(set.grid, set.aspect == PhotoAspect.R1_1 && ui.mode.own, if (set.level && !ui.video.recording) roll else null, turn)
            Touch(ui, set, h, wide, subject, actions, tick)
            Blink(ui.shots, ui.exposureMs)
            Corners(if (wide) 0.dp else 22.dp)
            Column(Modifier.align(Alignment.TopCenter).padding(top = if (wide) 92.dp else 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { Status(ui, actions) }
            NoticePill(ui, actions, Modifier.align(Alignment.TopCenter).padding(top = if (wide) 128.dp else 48.dp))
            if (set.histogram || ui.mode == LrMode.PRO) assist?.histogram?.let { HistogramView(it, Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = if (wide) 96.dp else 14.dp)) }
            ui.countdown?.let { Countdown(it, Modifier.align(Alignment.Center)) }
            if (ui.mode == LrMode.MP200 && ui.native200 == null) NoTwoHundred(ui.explored, actions.explore, actions.phoneCamera, Modifier.align(Alignment.BottomCenter))
        }
        // ---------------------------------------------------------------- top
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 34.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            if (ui.hasFlash) OrbButton(if (ui.flash == FlashSetting.OFF) LrIcons.FlashOff else LrIcons.Bolt, ui.flash.label, { tick(); actions.flash() }, active = ui.flash != FlashSetting.OFF, size = 44.dp, rotation = lean)
            else Spacer(Modifier.size(44.dp))
            Capsule(ui, set, quick) { tick(); quick = !quick }
            OrbButton(LrIcons.Sliders, "Ajustes", { tick(); actions.settings() }, size = 44.dp, rotation = lean)
        }
        // ---------------------------------------------------------------- bottom
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (ui.mode == LrMode.PRO) ProPanel(ui, actions, Modifier.padding(bottom = 6.dp))
            else ZoomChips(ui, { tick(); actions.zoomTo(it) }, Modifier.padding(bottom = if (wide) 38.dp else 16.dp))
            if (!ui.video.recording) ModeDial(ui.modes.map { it.label }, ui.modes.indexOf(ui.mode).coerceAtLeast(0), { i -> tick(); actions.mode(ui.modes[i]) }, enabled = !ui.shooting) else RecordingBar(ui, actions.pauseVideo)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().padding(horizontal = 30.dp)) {
                Box(Modifier.align(Alignment.CenterStart)) { GalleryOrb(thumb, jobs, progress, actions.gallery) }
                val look = when { ui.video.recording -> ShutterLook.RECORDING; ui.mode == LrMode.VIDEO -> ShutterLook.VIDEO; ui.mode == LrMode.LIVE -> ShutterLook.LIVE; ui.mode == LrMode.NIGHT || ui.autoNight -> ShutterLook.NIGHT; else -> ShutterLook.PHOTO }
                Shutter(look, ui.ready && !(ui.mode == LrMode.MP200 && ui.native200 == null), if (ui.shooting) ui.exposureMs else 0L, ui.shots, if (ui.mode == LrMode.VIDEO) "Grabar" else "Disparar",
                    onPress = { if (set.haptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_PRESS) }, onShoot = actions.shutter,
                    modifier = Modifier.align(Alignment.Center).onGloballyPositioned { val p = it.positionInRoot(); actions.shutterAt(Offset(p.x + it.size.width / 2f, p.y + it.size.height / 2f)) })
                if (ui.hasFront) OrbButton(LrIcons.Rotate, "Cambiar de cámara", { tick(); actions.flip() }, Modifier.align(Alignment.CenterEnd).padding(end = 6.dp), size = 58.dp, rotation = lean + (if (ui.front) 180f else 0f), enabled = !ui.shooting && !ui.video.recording)
            }
        }
        QuickPanel(quick, ui, set, actions, { quick = false }, tick)
    }
}

// ================================================================== over the picture

/** While the camera changes, the last picture stays, out of focus, with the disk turning in front. */
@Composable
private fun Freeze(still: Bitmap?, ready: Boolean) {
    var last by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(still) { if (still != null) last = still.asImageBitmap() }
    val a by animateFloatAsState(if (ready) 0f else 1f, tween(if (ready) 260 else 90), label = "freeze")
    if (a > 0.01f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = a }.background(Hole.Void), contentAlignment = Alignment.Center) {
        last?.let { Image(it, null, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.12f; scaleY = 1.12f; alpha = 0.7f }.blur(22.dp), contentScale = ContentScale.Crop) }
        var late by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { delay(260); late = true }   // quick changes never show it
        if (late) ProgressHole({ null }, size = 84.dp)
    }
}

@Composable
private fun Corners(radius: Dp) {
    if (radius == 0.dp) return
    Canvas(Modifier.fillMaxSize()) {
        val r = radius.toPx()
        val p = Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(Offset.Zero, size)); addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(r, r))) }
        drawPath(p, Hole.Void)
    }
}

@Composable
private fun Guides(grid: Boolean, square: Boolean, roll: (() -> Float?)?, turn: Float) {
    // the level follows the phone: it is read on every frame while it is on
    val now = remember { mutableStateOf<Float?>(null) }
    val read by rememberUpdatedState(roll)
    LaunchedEffect(roll != null) { if (roll == null) now.value = null else while (true) withFrameNanos { now.value = read?.invoke() } }
    Canvas(Modifier.fillMaxSize()) {
        if (square) { val b = (size.height - size.width) / 2; drawRect(Color(0xD9050609), size = androidx.compose.ui.geometry.Size(size.width, b)); drawRect(Color(0xD9050609), Offset(0f, size.height - b), androidx.compose.ui.geometry.Size(size.width, b)) }
        if (grid) {
            val c = Color(0x3DFFFFFF)
            for (i in 1..2) { drawLine(c, Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height), 1f); drawLine(c, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1f) }
        }
        val r = now.value ?: return@Canvas
        if (abs(r) > 12f) return@Canvas
        val flat = abs(r) < 0.6f
        val c = Offset(size.width / 2, size.height / 2)
        val a = (r + turn) / 180f * PI.toFloat()
        val l = size.width * 0.16f
        for (s in listOf(-1f, 1f)) {
            val from = size.width * 0.07f
            drawLine(if (flat) Hole.Cyan else Color(0xB3FFFFFF), Offset(c.x + s * from * cos(a), c.y + s * from * sin(a)), Offset(c.x + s * l * cos(a), c.y + s * l * sin(a)), 1.6.dp.toPx(), StrokeCap.Round)
        }
        drawCircle(if (flat) Hole.Cyan else Color(0x80FFFFFF), 2.2.dp.toPx(), c)
    }
}

/** Where the light control stands: a vertical track beside the ring, whole on screen. One stop of light = [LIGHT_STEP] under the finger. */
private class SunTrack(val x: Float, val cy: Float, val span: Float) {
    fun y(ev: Float) = cy - ev / LIGHT_MAX * span
}
private const val LIGHT_MAX = 3f
private val LIGHT_STEP = 34.dp
private fun Density.sunTrack(c: Offset, size: androidx.compose.ui.geometry.Size): SunTrack {
    val span = LIGHT_STEP.toPx() * LIGHT_MAX
    val off = 54.dp.toPx()
    val room = span + 16.dp.toPx()
    return SunTrack(if (c.x + off + 20.dp.toPx() < size.width) c.x + off else c.x - off, if (size.height > 2 * room) c.y.coerceIn(room, size.height - room) else size.height / 2, span)
}

/**
 * Touches on the picture. Focus: tap = focus there, hold = lock. Light: only by dragging the sun beside the ring, and it never moves
 * the focus. Pinch = zoom, sideways = mode. A vertical drag anywhere else does nothing.
 */
@Composable
private fun Touch(ui: CameraUi, set: CameraSettings, full: Dp, wide: Boolean, subject: () -> Offset?, actions: CameraActions, tick: () -> Unit) {
    val state by rememberUpdatedState(ui)
    var drag by remember { mutableStateOf(0L) }
    val sun = remember { mutableStateOf(true) }   // the light control is on screen, if something was touched
    val where by rememberUpdatedState(subject)
    Box(
        Modifier.fillMaxSize().pointerInput(wide) {
            val slop = 14.dp.toPx()
            val step = LIGHT_STEP.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var moved = Offset.Zero
                var axis = 0
                var zoomed = false
                var held = false
                val lit = state.focus?.takeIf { sun.value && state.lightFree }?.let { f ->
                    val at = where() ?: Offset(f.u, f.v)
                    val h = full.toPx()
                    val w = if (state.mode.own) h * 3f / 4f else size.width.toFloat()
                    val t = sunTrack(Offset(size.width / 2 + (at.x - 0.5f) * w, at.y * h), androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()))
                    abs(down.position.x - t.x) < 28.dp.toPx() && abs(down.position.y - t.cy) < t.span + 22.dp.toPx()
                } == true
                val from = state.evStops
                var last = from
                fun focus(hold: Boolean) {
                    val p = down.position
                    val h = full.toPx()
                    val w = if (state.mode.own) h * 3f / 4f else size.width.toFloat()
                    actions.focus((0.5f + (p.x - size.width / 2f) / w).coerceIn(0f, 1f), (p.y / h).coerceIn(0f, 1f), p.x, p.y, hold)
                }
                while (true) {
                    val waiting = !held && axis == 0 && !zoomed && !lit
                    val left = 480L - (android.os.SystemClock.uptimeMillis() - down.uptimeMillis)
                    val e = if (waiting && left > 0) withTimeoutOrNull(left) { awaitPointerEvent() } else if (waiting) null else awaitPointerEvent()
                    if (e == null) { held = true; tick(); focus(true); continue }
                    if (e.changes.count { it.pressed } >= 2) {
                        val z = e.calculateZoom()
                        if (z != 1f) { zoomed = true; actions.zoomBy(z) }
                    } else if (!zoomed) {
                        val d = e.calculatePan()
                        moved += d
                        if (lit) {
                            val start = 4.dp.toPx()
                            if (axis == 0 && abs(moved.y) > start) { axis = 2; moved = Offset(0f, if (moved.y > 0) moved.y - start else moved.y + start) }
                            if (axis == 2) {
                                drag = android.os.SystemClock.elapsedRealtime()
                                // from where it was when the finger came down: adding up small steps would lose the slow movements
                                var ev = (from - moved.y / step).coerceIn(-LIGHT_MAX, LIGHT_MAX)
                                if (abs(ev) < 0.12f) ev = 0f
                                if ((ev == 0f) != (last == 0f)) tick()
                                if (ev != last) { last = ev; actions.ev(ev) }
                            }
                        } else if (axis == 0 && moved.getDistance() > slop) axis = if (abs(moved.x) > abs(moved.y)) 1 else 2
                    }
                    e.changes.forEach { if (it.pressed) it.consume() }
                    if (e.changes.none { it.pressed }) break
                }
                if (!zoomed && !held && axis == 0) { if (state.focus?.held == true) actions.clearFocus() else focus(false) }
                if (axis == 1 && !zoomed && abs(moved.x) > 56.dp.toPx() && !state.video.recording && !state.shooting) {
                    val i = state.modes.indexOf(state.mode) + if (moved.x < 0) 1 else -1
                    state.modes.getOrNull(i)?.let { tick(); actions.mode(it) }
                }
            }
        },
    ) { FocusRing(ui, full, drag, sun, subject) }
}

/** The touched point. [subject]: where what was touched is now, while focus follows it; the ring goes with it, discreetly. */
@Composable
private fun FocusRing(ui: CameraUi, full: Dp, dragAt: Long, light: androidx.compose.runtime.MutableState<Boolean>, subject: () -> Offset?) {
    val f = ui.focus
    if (f == null) { LaunchedEffect(Unit) { light.value = true }; return }   // ready for the next touch: it appears at once
    var show by light
    val at = remember(f.at) { Animatable(Offset(f.u, f.v), Offset.VectorConverter) }
    val now by rememberUpdatedState(subject)
    LaunchedEffect(f.at) { snapshotFlow { now() }.collectLatest { p -> if (p != null) at.animateTo(p, spring(1f, 420f)) } }
    val following by remember { derivedStateOf { now() != null } }
    LaunchedEffect(f.at, dragAt) { show = true; if (!f.held) { delay(3200); show = false } }
    val fall = remember { Animatable(1f) }
    LaunchedEffect(f.at) { fall.snapTo(1f); fall.animateTo(0f, spring(0.62f, 340f)) }
    val a by animateFloatAsState(if (show) 1f else if (following) 0.6f else 0f, tween(220), label = "focus")
    val sun by animateFloatAsState(if (show && ui.lightFree) 1f else 0f, tween(220), label = "sun")
    val ev by animateFloatAsState(ui.evStops, spring(1f, 1400f), label = "ev")
    val locked = ui.engine.focus == FocusState.LOCKED || !ui.mode.own
    val failed = ui.engine.focus == FocusState.FAILED
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = a }) {
        val h = full.toPx()
        val w = if (ui.mode.own) h * 3f / 4f else size.width
        val c = Offset(size.width / 2 + (at.value.x - 0.5f) * w, at.value.y * h)
        val r = (26.dp + 6.dp * sun).toPx() * (1f + 0.55f * fall.value)
        val color = if (failed) Color(0xFFE8B65A) else if (locked) Hole.Cyan else Color.White
        drawCircle(Color(0x66050609), r, c, style = Stroke(3.5.dp.toPx()))
        drawCircle(color, r, c, style = Stroke(1.6.dp.toPx()))
        if (f.held) drawCircle(color, r + 5.dp.toPx(), c, alpha = 0.5f, style = Stroke(1.dp.toPx()))
        drawCircle(color, 2.dp.toPx(), c)
        // brightness: a small sun riding a vertical line, on the side with room
        if (sun < 0.02f) return@Canvas
        val t0 = sunTrack(c, size)
        val x = t0.x
        val span = t0.span
        val y = t0.y(ev)
        val top = t0.cy - span
        val low = t0.cy + span
        if (y - 11.dp.toPx() > top) drawLine(Color(0x99FFFFFF), Offset(x, top), Offset(x, y - 11.dp.toPx()), 1.2.dp.toPx(), alpha = sun)
        if (y + 11.dp.toPx() < low) drawLine(Color(0x99FFFFFF), Offset(x, y + 11.dp.toPx()), Offset(x, low), 1.2.dp.toPx(), alpha = sun)
        if (abs(ev) > 0.25f) drawLine(Color.White, Offset(x - 5.dp.toPx(), t0.cy), Offset(x + 5.dp.toPx(), t0.cy), 1.2.dp.toPx(), alpha = 0.8f * sun)   // zero
        drawCircle(Color.White, 3.6.dp.toPx(), Offset(x, y), alpha = sun)
        for (i in 0 until 8) { val t = i * PI.toFloat() / 4; drawLine(Color.White, Offset(x + 5.6.dp.toPx() * cos(t), y + 5.6.dp.toPx() * sin(t)), Offset(x + 7.6.dp.toPx() * cos(t), y + 7.6.dp.toPx() * sin(t)), 1.2.dp.toPx(), StrokeCap.Round, alpha = sun) }
    }
}

/** The capture, seen in the picture: a ring falls towards the centre. Instant photos only; long ones show the ring of the shutter. */
@Composable
private fun Blink(shots: Int, exposure: Long) {
    val t = remember { Animatable(1f) }
    var seen by remember { mutableStateOf(shots) }
    LaunchedEffect(shots) { if (shots != seen) { seen = shots; t.snapTo(0f); t.animateTo(1f, tween(300)) } }
    if (t.value < 1f) Canvas(Modifier.fillMaxSize()) {
        val x = t.value
        drawRect(Hole.Void, alpha = 0.42f * (1f - x) * (1f - x))
        val r = size.maxDimension * 0.6f * (1f - 0.55f * x)
        drawCircle(Color.White, r, center, alpha = 0.5f * (1f - x), style = Stroke(2.dp.toPx() + 10.dp.toPx() * (1f - x)))
    }
    if (exposure > 700) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) { StatusPill("Mantené quieto el teléfono", Modifier.padding(bottom = 96.dp), Hole.Cyan) }
}

@Composable
private fun Status(ui: CameraUi, actions: CameraActions) {
    // the light stays as it was left when the focus changes: it is always in sight, and a touch brings it back to zero
    if (abs(ui.evStops) > 0.04f && ui.lightFree) StatusPill("Luz ${if (ui.evStops > 0) "+" else "−"}${String.format(Locale("es", "AR"), "%.1f", abs(ui.evStops))}  ·  volver a 0", Modifier.clip(LrShapes.pill).clickable(onClickLabel = "Volver la luz a cero") { actions.ev(0f) }, Color(0xFFE8B65A))
    val pills = buildList {
        if (ui.focus?.held == true) add("Foco y exposición fijos" to Hole.Cyan)
        if (ui.autoNight) add("Noche automática" to Hole.Light)
        when (ui.mode) {
            LrMode.VIDEO, LrMode.PORTRAIT -> if (!ui.video.recording && ui.video.label.isNotEmpty()) add(ui.video.label to null)
            LrMode.MP50 -> add((if (ui.native50 != null) "Captura nativa, comprobada" else "Multicuadro ×2 · no es captura nativa") to null)
            LrMode.MP200 -> if (ui.native200 != null) add("Captura nativa, comprobada" to null)
            else -> if (ui.zoom >= 1.7f && ui.engine.raw != null && ui.mode != LrMode.PRO) add("Zoom con multicuadro ×2" to null)
        }
        if (ui.ready && ui.mode.own && ui.engine.plan?.raw == false) add("Procesado por el sistema" to null)
        if (ui.thermal >= 3) add("Teléfono caliente" to Color(0xFFE8B65A))
    }
    for ((t, d) in pills.take(3)) StatusPill(t, dot = d)
}

@Composable
private fun NoticePill(ui: CameraUi, actions: CameraActions, modifier: Modifier) {
    val n = ui.notice
    LaunchedEffect(n?.id) { if (n != null) { delay(if (n.isError) 5200 else 3200); actions.clearNotice(n.id) } }
    var last by remember { mutableStateOf(n) }
    if (n != null) last = n
    AnimatedVisibility(n != null, modifier, enter = fadeIn(tween(120)) + expandVertically(), exit = fadeOut(tween(180)) + shrinkVertically()) {
        Box(Modifier.padding(horizontal = 26.dp).clip(LrShapes.medium).background(Color(0xE60B0E13)).border(1.dp, if (last?.isError == true) Color(0x99F07167) else Color(0x33F1F5F8), LrShapes.medium).padding(horizontal = 14.dp, vertical = 10.dp)) {
            LrText(last?.text.orEmpty(), style = Lr.type.label, color = Hole.Cold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Countdown(n: Int, modifier: Modifier) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(n) { t.snapTo(0f); t.animateTo(1f, tween(1000)) }
    Box(modifier.size(150.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.4f
            core(center, r)
            drawCircle(Color(0x33FFFFFF), r, center, style = Stroke(3.dp.toPx()))
            drawArc(Color.White, -90f, 360f * (1f - t.value), false, Offset(center.x - r, center.y - r), androidx.compose.ui.geometry.Size(2 * r, 2 * r), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        }
        LrText("$n", style = Lr.type.display.copy(fontSize = 52.sp), color = Hole.Light)
    }
}

@Composable
private fun NoTwoHundred(explored: Boolean, onExplore: () -> Unit, onPhone: (() -> Unit)?, modifier: Modifier) {
    Column(modifier.padding(14.dp).fillMaxWidth().clip(LrShapes.large).background(Color(0xF20B0E13)).border(1.dp, Color(0x24F1F5F8), LrShapes.large).padding(18.dp)) {
        LrText("200 MP", style = Lr.type.headline)
        Spacer(Modifier.height(6.dp))
        LrText(
            if (explored) "El explorador del sensor no consiguió ninguna captura auténtica de 200 MP con este sistema. El modo se activa solo si alguna vez lo logra: no vas a ver una foto ampliada con ese nombre."
            else "Todavía no se comprobó si este sistema entrega los 200 MP del sensor a esta app. El explorador lo prueba con capturas reales y revisa que no sean fotos ampliadas.",
            style = Lr.type.label, color = Lr.colors.textSecondary,
        )
        Spacer(Modifier.height(14.dp))
        if (onPhone != null) { LrButton("Abrir ${PhoneCamera.brand} Camera", onPhone, Modifier.fillMaxWidth(), style = LrButtonStyle.Primary); Spacer(Modifier.height(8.dp)) }
        LrButton(if (explored) "Ver el informe" else "Explorar el sensor", onExplore, Modifier.fillMaxWidth(), style = LrButtonStyle.Secondary)
        if (onPhone != null) LrText("Ahí los 200 MP funcionan como siempre. Al volver, tus fotos se ven en la galería de LR.", Modifier.padding(top = 10.dp), style = Lr.type.caption, color = Lr.colors.textTertiary)
    }
}

@Composable
fun HistogramView(h: PreviewMeter.Histogram, modifier: Modifier = Modifier) {
    Column(modifier.width(92.dp).clip(LrShapes.small).background(Color(0xE0050609))) {
        Canvas(Modifier.size(92.dp, 44.dp)) {
            val w = size.width / h.bins.size
            val p = Path().apply { moveTo(0f, size.height); h.bins.forEachIndexed { i, v -> lineTo((i + 0.5f) * w, size.height * (1f - 0.92f * v)) }; lineTo(size.width, size.height); close() }
            drawPath(p, Color(0xCCF1F5F8))
        }
        if (h.clippedPct > 0.5f) LrText("quemado ${h.clippedPct.roundToInt()} %", Modifier.padding(horizontal = 6.dp).padding(top = 1.dp, bottom = 3.dp), style = Lr.type.caption.copy(fontSize = 10.sp), color = Hole.Cold, maxLines = 1)
    }
}

// ================================================================== controls

@Composable
private fun Capsule(ui: CameraUi, set: CameraSettings, open: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.height(40.dp).clip(LrShapes.pill).background(Color(0x990B0E13)).border(1.dp, if (open) Hole.Light else Color(0x29F1F5F8), LrShapes.pill).lrPressable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val left = if (ui.mode == LrMode.VIDEO) ui.video.short.ifEmpty { "${set.videoSize.label} ${set.videoFps}" } else ui.megapixels?.let { mp(it) } ?: "–"
        LrText(left, style = Lr.type.label.copy(fontFeatureSettings = "tnum"), color = Hole.Cold, maxLines = 1)
        Box(Modifier.padding(horizontal = 9.dp).size(4.dp).clip(LrShapes.pill).background(Color(0x66F1F5F8)))
        LrText(if (ui.mode.own && ui.engine.plan?.raw == false) PhotoEngine.ORIGINAL.label else if (ui.mode.own) (if (set.engine == PhotoEngine.LR || ui.mode == LrMode.PRO || ui.mode == LrMode.MP50) set.look.label else set.engine.label) else if (ui.mode == LrMode.VIDEO) (if (ui.video.hdr) "HDR" else "SDR") else "Xiaomi", style = Lr.type.label, color = Hole.Cold, maxLines = 1)
        if (set.timerSeconds > 0) { Box(Modifier.padding(horizontal = 9.dp).size(4.dp).clip(LrShapes.pill).background(Color(0x66F1F5F8))); LrText("${set.timerSeconds} s", style = Lr.type.label, color = Hole.Cyan, maxLines = 1) }
    }
}

@Composable
private fun ZoomChips(ui: CameraUi, onZoom: (Float) -> Unit, modifier: Modifier) {
    val z = if (ui.onWide && ui.zoom >= 0.95f) 0.6f else ui.zoom
    val wideLabel = ui.wide?.focal35?.let { w -> ui.engine.lens?.focal35?.takeIf { !ui.onWide }?.let { m -> (w * 10f / m).roundToInt() / 10f } } ?: 0.6f
    val stops = buildList {
        if (ui.mode.own && ui.wide != null && !ui.front) add(wideLabel.coerceAtMost(0.9f)) else if (!ui.mode.own && ui.minZoom < 0.95f) add(ui.minZoom) else if (ui.mode == LrMode.VIDEO && ui.wide != null && !ui.front && !ui.onCameraX && !ui.video.recording) add(wideLabel.coerceAtMost(0.9f))
        add(1f)
        if (ui.maxZoom >= 2f) add(2f)
        if (ui.maxZoom >= 5f) add(5f)
    }
    if (stops.size < 2) { Spacer(modifier.height(38.dp)); return }
    val current = stops.lastOrNull { it <= z + 0.02f } ?: stops.first()
    Row(modifier.clip(LrShapes.pill).background(Color(0x8C050609)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        for (s in stops) {
            val on = s == current
            val shown = if (on) z else s
            val text = (if (shown < 1f || (on && shown % 1f > 0.05f)) String.format(Locale("es", "AR"), "%.1f", shown) else "${shown.roundToInt()}") + if (on) "×" else ""
            Box(Modifier.size(if (on) 40.dp else 34.dp).clip(LrShapes.pill).then(if (on) Modifier.border(1.5.dp, Hole.Light, LrShapes.pill) else Modifier).lrPressable(role = Role.Button) { onZoom(s) }, contentAlignment = Alignment.Center) {
                LrText(text, style = Lr.type.caption.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"), color = if (on) Hole.Light else Lr.colors.textSecondary, maxLines = 1)
            }
        }
    }
}

/** Gallery: the last photo inside a ring. While something is being developed the ring closes with its real progress. */
@Composable
private fun GalleryOrb(thumb: ImageBitmap?, jobs: List<JobView>, progress: () -> Float?, onClick: () -> Unit) {
    val job = jobs.firstOrNull { it.preview != null } ?: jobs.firstOrNull()
    val picture = remember(job?.preview) { job?.preview?.asImageBitmap() }
    Box(Modifier.size(70.dp).lrPressable(role = Role.Button, onClick = onClick).semantics { contentDescription = "Galería" }, contentAlignment = Alignment.Center) {
        if (jobs.isNotEmpty()) ProgressHole(progress, size = 70.dp, ai = jobs.first().ai, disk = false)
        Box(Modifier.size(54.dp).clip(LrShapes.pill).background(Hole.Titanium).border(1.dp, Color(0x33F1F5F8), LrShapes.pill), contentAlignment = Alignment.Center) {
            val img = picture ?: thumb
            if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else LrIcon(LrIcons.Image, tint = Lr.colors.textTertiary, size = 22.dp)
        }
        if (jobs.size > 1) Box(Modifier.align(Alignment.TopEnd).size(20.dp).clip(LrShapes.pill).background(Hole.Light), contentAlignment = Alignment.Center) { LrText("${jobs.size}", style = Lr.type.caption.copy(fontWeight = FontWeight.SemiBold), color = Hole.Void) }
    }
}

@Composable
private fun RecordingBar(ui: CameraUi, onPause: () -> Unit) {
    val s = ui.video.ms / 1000
    Row(Modifier.height(46.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(LrShapes.pill).background(if (ui.video.paused) Color(0x80F1F5F8) else Color(0xFFF07167)))
        Spacer(Modifier.width(10.dp))
        LrText(String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60), style = Lr.type.headline.copy(fontFeatureSettings = "tnum"))
        LrText("   ${ui.video.bytes / 1_000_000} MB", style = Lr.type.label, color = Lr.colors.textSecondary)
        Spacer(Modifier.width(16.dp))
        OrbButton(if (ui.video.paused) LrIcons.Play else LrIcons.Pause, if (ui.video.paused) "Seguir" else "Pausar", onPause, size = 38.dp)
    }
}

/** The choices that change from photo to photo, one tap away. Everything else lives in the settings. */
@Composable
private fun QuickPanel(open: Boolean, ui: CameraUi, set: CameraSettings, actions: CameraActions, onClose: () -> Unit, tick: () -> Unit) {
    AnimatedVisibility(open, enter = fadeIn(tween(140)), exit = fadeOut(tween(140))) {
        Box(Modifier.fillMaxSize().background(Color(0x99050609)).pointerInput(Unit) { detectTapGestures { onClose() } })
    }
    val t by animateFloatAsState(if (open) 1f else 0f, spring(0.86f, 480f), label = "quick")
    if (t > 0.01f) Column(
        Modifier.padding(top = 92.dp, start = 14.dp, end = 14.dp).fillMaxWidth().graphicsLayer { alpha = t.coerceIn(0f, 1f); translationY = (t - 1f) * 40.dp.toPx(); val s = 0.96f + 0.04f * t; scaleX = s; scaleY = s }
            .clip(LrShapes.large).background(Hole.Graphite).border(1.dp, Color(0x24F1F5F8), LrShapes.large).pointerInput(Unit) { detectTapGestures { } }.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (ui.mode.own) {
            SmallTitle("Motor")
            RingChips(PhotoEngine.entries.map { it to it.label }, set.engine, { v -> tick(); if (v != set.engine) { actions.change { it.copy(engine = v) }; actions.reopen() } })
            LrText(set.engine.hint, style = Lr.type.caption, color = Lr.colors.textTertiary)
            Spacer(Modifier.height(4.dp))
            if (set.engine == PhotoEngine.LR) {
                SmallTitle("Color")
                RingChips(Look.choices.map { it to it.label }, set.look, { v -> tick(); actions.change { it.copy(look = v) } })
                LrText(set.look.hint, style = Lr.type.caption, color = Lr.colors.textTertiary)
                Spacer(Modifier.height(4.dp))
                SmallTitle("Procesamiento")
                RingChips(Profile.entries.map { it to it.label }, set.profile, { v -> tick(); actions.change { it.withProfile(v) } })
                LrText(if (set.profileEdited) "Con tus cambios en Ajustes" else set.profile.hint, style = Lr.type.caption, color = Lr.colors.textTertiary)
                Spacer(Modifier.height(4.dp))
            }
            SmallTitle("Formato")
            RingChips(PhotoAspect.entries.map { it to it.label }, set.aspect, { v -> tick(); actions.change { it.copy(aspect = v) } })
            Spacer(Modifier.height(4.dp))
        }
        if (ui.mode == LrMode.VIDEO) {
            SmallTitle("Resolución")
            RingChips(ui.video.sizes.ifEmpty { listOf(set.videoSize) }.map { it to it.label }, set.videoSize, { v -> tick(); actions.change { it.copy(videoSize = v) }; actions.reopen() })
            Spacer(Modifier.height(4.dp))
            SmallTitle("Cuadros por segundo")
            RingChips(ui.video.rates.ifEmpty { listOf(set.videoFps) }.map { it to "$it" }, set.videoFps, { v -> tick(); actions.change { it.copy(videoFps = v) }; actions.reopen() })
            Spacer(Modifier.height(4.dp))
        }
        SmallTitle("Temporizador")
        RingChips(listOf(0 to "No", 3 to "3 s", 10 to "10 s"), set.timerSeconds, { v -> tick(); actions.change { it.copy(timerSeconds = v) } })
        Spacer(Modifier.height(4.dp))
        SmallTitle("En pantalla")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ToggleChip("Cuadrícula", set.grid) { v -> tick(); actions.change { it.copy(grid = v) } }
            ToggleChip("Nivel", set.level) { v -> tick(); actions.change { it.copy(level = v) } }
            ToggleChip("Histograma", set.histogram) { v -> tick(); actions.change { it.copy(histogram = v) } }
        }
    }
}

@Composable
fun ToggleChip(label: String, on: Boolean, onChange: (Boolean) -> Unit) = RingChips(listOf(true to label), on, { onChange(!on) })
