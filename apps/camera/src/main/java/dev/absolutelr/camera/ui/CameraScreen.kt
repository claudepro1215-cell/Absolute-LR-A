package dev.absolutelr.camera.ui

import android.graphics.Bitmap
import android.view.Surface
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.camera.CameraActivity
import dev.absolutelr.camera.CameraSettingsStore
import dev.absolutelr.camera.CameraUiState
import dev.absolutelr.camera.FlashSetting
import dev.absolutelr.camera.LrCameraController
import dev.absolutelr.camera.LrMode
import dev.absolutelr.camera.PhotoAspect
import dev.absolutelr.camera.engine.BurstProgress
import dev.absolutelr.camera.engine.ProFrame
import dev.absolutelr.camera.gallery.MediaRepository
import dev.absolutelr.camera.gallery.shutterLabel
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrMotion
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

private val Coral = Color(0xFFF07167)
private val Glass = Color(0x99080B10)
private val GlassStrong = Color(0xCC080B10)

@Composable
fun CameraScreen(
    activity: CameraActivity,
    controller: LrCameraController,
    settingsStore: CameraSettingsStore,
    repo: MediaRepository,
    onOpenGallery: () -> Unit,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val settings by settingsStore.settings.collectAsStateWithLifecycle()
    val rotation by activity.deviceRotation.collectAsStateWithLifecycle()
    val proFrame by controller.proAnalyzer.frames.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var showSettings by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var focusKey by remember { mutableIntStateOf(0) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var timerJob by remember { mutableStateOf<Job?>(null) }
    val flashOverlay = remember { Animatable(0f) }
    var evDrag by remember { mutableFloatStateOf(0f) }
    var showEv by remember { mutableStateOf(false) }
    LaunchedEffect(state.evComp, showEv) { if (showEv && state.evComp == 0f) { delay(1500); showEv = false } }

    LaunchedEffect(rotation) { controller.setRotation(rotation) }
    LaunchedEffect(settings.zebra, settings.peaking) { controller.setProAssists(settings.zebra, settings.peaking) }
    LaunchedEffect(state.toast) { if (state.toast != null) { delay(2600); controller.clearToast() } }

    val iconRotation by animateFloatAsState(
        when (rotation) {
            Surface.ROTATION_90 -> 90f
            Surface.ROTATION_270 -> -90f
            Surface.ROTATION_180 -> 180f
            else -> 0f
        },
        tween(250),
        label = "iconRotation",
    )

    val busy = state.burst != null || state.liveSaving
    fun shutter() {
        if (busy) return
        if (state.mode == LrMode.VIDEO) {
            controller.shutter()
            return
        }
        if (timerJob?.isActive == true) {
            timerJob?.cancel(); countdown = null; return
        }
        val secs = settings.timerSeconds
        if (secs == 0) {
            controller.shutter()
            return
        }
        timerJob = scope.launch {
            for (n in secs downTo 1) { countdown = n; delay(1000) }
            countdown = null
            controller.shutter()
        }
    }

    LaunchedEffect(Unit) { activity.shutterKeys.collect { shutter() } }

    // RAW bursts: confirm when the burst starts (development continues in the background)
    LaunchedEffect(state.burst != null) {
        if (state.rawActive && state.burst != null) {
            flashOverlay.snapTo(0.6f)
            flashOverlay.animateTo(0f, tween(240))
        }
    }
    LaunchedEffect(state.captureCount) {
        if (state.captureCount > 0 && state.mode.isPhoto && !state.mode.isBurst && !state.rawActive) {
            flashOverlay.snapTo(0.6f)
            flashOverlay.animateTo(0f, tween(240))
        }
    }

    val modes = state.availableModes
    fun stepMode(dir: Int) {
        val i = modes.indexOf(state.mode)
        val next = modes.getOrNull(i + dir) ?: return
        controller.setMode(next)
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // ------------------------------------------------ viewfinder
        val video = state.mode == LrMode.VIDEO
        val ratio = if (video || settings.aspect == PhotoAspect.R16_9) 9f / 16f else 3f / 4f
        Box(
            Modifier
                .padding(top = if (ratio < 0.7f) 0.dp else topInset + 56.dp)
                .fillMaxWidth()
                .aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 0.7f)
                .align(if (ratio < 0.7f) Alignment.Center else Alignment.TopCenter)
                .clip(if (ratio < 0.7f) RoundedCornerShape(0.dp) else LrShapes.large)
                .background(Color.Black)
                .viewfinderGestures(
                    onTap = { p ->
                        controller.focusAt(p.x, p.y)
                        focusPoint = p
                        focusKey++
                    },
                    onZoom = controller::zoomBy,
                    onSwipe = { dir -> if (!state.recording) stepMode(dir) },
                    onExposure = { delta ->
                        if (state.mode != LrMode.PRO) {
                            evDrag += delta
                            controller.setEvComp(evDrag)
                            showEv = true
                        }
                    },
                    onExposureEnd = { evDrag = controller.state.value.evComp },
                ),
        ) {
            // LR Fusion draws the viewfinder from its own Camera2 session; other modes use CameraX.
            key(state.rawActive) {
                AndroidView(
                    factory = {
                        val v = if (state.rawActive) controller.rawPreview else controller.previewView
                        (v.parent as? ViewGroup)?.removeView(v)
                        v
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (state.mode == LrMode.PRO) {
                proFrame?.overlay?.let { overlay ->
                    val mirror = state.lensFacing == CameraSelector.LENS_FACING_FRONT
                    Image(
                        overlay.asImageBitmap(), null,
                        Modifier.fillMaxSize().graphicsLayer { if (mirror) scaleX = -1f },
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            if (settings.grid) GridOverlay()
            if (settings.level && state.ready) LevelOverlay()
            focusPoint?.let { FocusRing(it, focusKey) }
            countdown?.let { n ->
                LrText(
                    n.toString(),
                    style = Lr.type.display,
                    modifier = Modifier.align(Alignment.Center).graphicsLayer { rotationZ = iconRotation },
                )
            }
            if ((showEv || state.evComp != 0f) && state.mode != LrMode.PRO) {
                EvPill(state.evComp, Modifier.align(Alignment.CenterEnd).padding(end = LrSpacing.m)) {
                    evDrag = 0f
                    controller.setEvComp(0f)
                }
            }
            if (state.recording) RecordingPill(state.recordingMs, Modifier.align(Alignment.TopCenter).padding(top = LrSpacing.m))
            if (state.mode == LrMode.PRO && settings.histogram) {
                proFrame?.let { Histogram(it, Modifier.align(Alignment.BottomStart).padding(LrSpacing.m)) }
            }
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = flashOverlay.value }.background(Color.Black))
            state.burst?.let { BurstOverlay(it, iconRotation) }
            if (state.liveSaving) LiveSavingPill(Modifier.align(Alignment.TopCenter).padding(top = LrSpacing.m))
            if (state.developing > 0 && state.burst == null) {
                DevelopingPill(state.developing, Modifier.align(Alignment.BottomCenter).padding(bottom = LrSpacing.m))
            }
            if (!state.ready && state.error == null) OpeningIndicator()
            state.error?.let { ErrorCard(it, onRetry = { controller.clearError(); controller.rebind() }) }
        }

        // ------------------------------------------------ top
        Column(Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
            TopBar(
                state = state,
                timer = settings.timerSeconds,
                iconRotation = iconRotation,
                onFlash = { if (video) controller.toggleTorch() else controller.cycleFlash() },
                onOemHdr = controller::toggleOemHdr,
                onTimer = {
                    val next = when (settings.timerSeconds) { 0 -> 3; 3 -> 10; else -> 0 }
                    settingsStore.update { it.copy(timerSeconds = next) }
                },
                onSettings = { showSettings = true },
                topInset = topInset,
            )
            InfoStrip(state, iconRotation)
            AnimatedVisibility(state.toast != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.CenterHorizontally)) {
                LrText(
                    state.toast ?: "",
                    style = Lr.type.label,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = LrSpacing.s).clip(LrShapes.pill).background(GlassStrong)
                        .padding(horizontal = LrSpacing.l, vertical = LrSpacing.s),
                )
            }
        }

        // ------------------------------------------------ bottom
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, GlassStrong, Color.Black)))
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = LrSpacing.m, top = LrSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(
                state.mode == LrMode.PRO && state.ready,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
            ) {
                ProPanel(state, iconRotation, controller::updatePro)
            }
            ZoomControl(state, iconRotation, controller::setZoom, controller::zoomBy)
            Spacer(Modifier.height(LrSpacing.m))
            AnimatedVisibility(!state.recording, enter = fadeIn(), exit = fadeOut()) {
                ModeCarousel(modes, state.mode, enabled = !busy, onSelect = controller::setMode, onSwipe = ::stepMode)
            }
            Spacer(Modifier.height(LrSpacing.l))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = LrSpacing.xl),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LastCapture(state, repo, iconRotation, onOpenGallery)
                Shutter(state, countdown != null, ::shutter)
                val turn by animateFloatAsState(if (state.lensFacing == CameraSelector.LENS_FACING_FRONT) 180f else 0f, tween(300), label = "turn")
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(LrShapes.pill)
                        .background(Glass)
                        .border(1.dp, Color.White.copy(alpha = 0.12f), LrShapes.pill)
                        .lrPressable(enabled = state.hasFrontAndBack && !state.recording && !busy, role = Role.Button, onClick = controller::switchLens),
                    contentAlignment = Alignment.Center,
                ) {
                    LrIcon(
                        LrIcons.Rotate,
                        tint = if (state.recording || busy) Lr.colors.textTertiary else Lr.colors.textPrimary,
                        size = 24.dp,
                        contentDescription = "Cambiar cámara",
                        modifier = Modifier.graphicsLayer { rotationZ = turn + iconRotation },
                    )
                }
            }
        }

        SettingsSheet(
            visible = showSettings,
            state = state,
            settings = settings,
            onDismiss = { showSettings = false },
            onChange = { needsRebind, change ->
                settingsStore.update(change)
                if (needsRebind) controller.rebind()
            },
            onProbeHighRes = controller::probeHighRes,
        )
    }
}

// ===================================================================== gestures

/**
 * One gesture handler: tap = focus, pinch = zoom, horizontal swipe = change mode,
 * vertical drag = exposure compensation (up = brighter).
 */
private fun Modifier.viewfinderGestures(
    onTap: (Offset) -> Unit,
    onZoom: (Float) -> Unit,
    onSwipe: (Int) -> Unit,
    onExposure: (Float) -> Unit,
    onExposureEnd: () -> Unit,
): Modifier =
    pointerInput(Unit) {
        val swipeThreshold = 72.dp.toPx()
        val slop = viewConfiguration.touchSlop
        val pxPerStop = 110.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var pan = Offset.Zero
            var multi = false
            var swiped = false
            var exposing = false
            while (true) {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.isEmpty()) break
                if (pressed.size > 1) {
                    multi = true
                    val z = event.calculateZoom()
                    if (z != 1f) onZoom(z)
                    event.changes.forEach { it.consume() }
                } else if (!multi && !swiped) {
                    val d = pressed[0].positionChange()
                    pan += d
                    if (exposing) {
                        onExposure(-d.y / pxPerStop)
                        pressed[0].consume()
                    } else if (abs(pan.y) > slop * 2 && abs(pan.y) > abs(pan.x) * 1.5f) {
                        exposing = true
                        onExposure(-pan.y / pxPerStop)
                    } else if (abs(pan.x) > swipeThreshold && abs(pan.x) > abs(pan.y) * 1.5f) {
                        swiped = true
                        onSwipe(if (pan.x < 0) 1 else -1)
                    }
                }
            }
            if (exposing) onExposureEnd()
            if (!multi && !swiped && !exposing && pan.getDistance() < slop) onTap(down.position)
        }
    }

// ===================================================================== top

@Composable
private fun TopBar(
    state: CameraUiState,
    timer: Int,
    iconRotation: Float,
    onFlash: () -> Unit,
    onOemHdr: () -> Unit,
    onTimer: () -> Unit,
    onSettings: () -> Unit,
    topInset: androidx.compose.ui.unit.Dp,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
            .padding(top = topInset)
            .padding(horizontal = LrSpacing.m, vertical = LrSpacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val video = state.mode == LrMode.VIDEO
        val flashUsable = state.hasFlash && state.mode != LrMode.PRO && !state.mode.isBurst
        if (flashUsable) {
            val on = if (video) state.torch else state.flash != FlashSetting.OFF
            TopButton(
                icon = if (on) LrIcons.Bolt else LrIcons.FlashOff,
                badge = if (!video && state.flash == FlashSetting.AUTO) "A" else null,
                active = on,
                rotation = iconRotation,
                description = if (video) "Linterna" else "Flash",
                onClick = onFlash,
            )
        } else {
            Spacer(Modifier.size(44.dp))
        }
        if (state.oemHdrAvailable && state.mode == LrMode.AUTO) {
            TextChip("HDR Xiaomi", state.oemHdrOn, iconRotation, onOemHdr)
        }
        if (!video) {
            TopButton(LrIcons.Timer, if (timer > 0) "${timer}s" else null, timer > 0, iconRotation, "Temporizador", onTimer)
        } else {
            Spacer(Modifier.size(44.dp))
        }
        TopButton(LrIcons.Sliders, null, false, iconRotation, "Ajustes", onSettings)
    }
}

/** Real numbers only: what is bound and what the sensor reports, never a target value. */
@Composable
private fun InfoStrip(state: CameraUiState, iconRotation: Float) {
    if (!state.ready) return
    val tags = buildList {
        val kind = state.mode.rawKind
        add(if (state.rawActive && kind != null) kind.label.uppercase(Locale.ROOT) else state.mode.engine.uppercase(Locale.ROOT))
        if (state.rawActive) add("RAW")
        val res = when {
            state.rawActive -> state.photoResolution
            state.mode.isBurst -> state.streamResolution
            state.mode == LrMode.VIDEO -> null
            else -> state.photoResolution
        }
        res?.let { add(mp(it.width, it.height)) }
        if (state.mode == LrMode.PRO && state.pro.raw && state.proCaps.rawSupported) add("RAW+JPEG")
        if (state.mode == LrMode.LIVE) add("LIVE ±1.5 s")
        if (state.mode == LrMode.AUTO && state.oemHdrOn) add("HDR OEM")
        state.meta.fps?.let { add("${it.roundToInt()} FPS") }
        if (state.mode == LrMode.PRO || state.mode.isBurst || state.rawActive) {
            state.meta.iso?.let { add("ISO $it") }
            state.meta.exposureNs?.let { add(shutterLabel(it / 1e9)) }
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        tags.forEachIndexed { i, t ->
            LrText(
                t,
                style = Lr.type.caption,
                color = if (i == 0) Lr.colors.accent else Lr.colors.textSecondary,
                modifier = Modifier.clip(LrShapes.pill).background(Glass).padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
    }
}

private fun mp(w: Int, h: Int): String {
    val m = w.toLong() * h / 1e6
    return if (m >= 10) "${m.roundToInt()} MP" else String.format(Locale.ROOT, "%.1f MP", m)
}

@Composable
private fun TopButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    badge: String?,
    active: Boolean,
    rotation: Float,
    description: String,
    onClick: () -> Unit,
) {
    val tint by animateColorAsState(if (active) Lr.colors.accent else Lr.colors.textPrimary, LrMotion.quick(), label = "tint")
    Box(
        Modifier.size(44.dp).clip(LrShapes.pill).lrPressable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.graphicsLayer { rotationZ = rotation }, contentAlignment = Alignment.Center) {
            LrIcon(icon, tint = tint, size = 22.dp, contentDescription = description)
            if (badge != null) {
                LrText(
                    badge,
                    style = Lr.type.caption.copy(fontSize = Lr.type.caption.fontSize * 0.8f),
                    color = tint,
                    modifier = Modifier.offset(x = 12.dp, y = 9.dp),
                )
            }
        }
    }
}

@Composable
private fun TextChip(text: String, on: Boolean, rotation: Float, onClick: () -> Unit) {
    val c = Lr.colors
    Box(
        Modifier
            .clip(LrShapes.pill)
            .border(1.dp, if (on) c.accent else c.textTertiary, LrShapes.pill)
            .lrPressable(role = Role.Switch, onClick = onClick)
            .padding(horizontal = LrSpacing.s, vertical = 3.dp)
            .graphicsLayer { rotationZ = rotation },
    ) { LrText(text, style = Lr.type.caption, color = if (on) c.accent else c.textPrimary) }
}

// ===================================================================== zoom

@Composable
private fun ZoomControl(state: CameraUiState, iconRotation: Float, onZoom: (Float) -> Unit, onZoomBy: (Float) -> Unit) {
    if (!state.ready || state.maxZoom <= 1f) {
        Spacer(Modifier.height(44.dp))
        return
    }
    val stops = buildList {
        if (state.minZoom < 0.95f) add(state.minZoom)
        add(1f)
        if (state.maxZoom >= 2f) add(2f)
        if (state.maxZoom >= 5f) add(5f)
        if (state.maxZoom >= 10f) add(10f)
    }
    val nearest = stops.minByOrNull { abs(it - state.zoom) } ?: 1f
    var dragging by remember { mutableStateOf(false) }
    Box(contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .clip(LrShapes.pill)
                .background(Glass)
                .border(1.dp, Color.White.copy(alpha = 0.08f), LrShapes.pill)
                // Drag along the chips for smooth, continuous zoom.
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, dx ->
                        change.consume()
                        onZoomBy(exp(dx / 260f))
                    }
                }
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            stops.forEach { stop ->
                val selected = stop == nearest
                val size by animateDpAsState(if (selected) 40.dp else 34.dp, LrMotion.quick(), label = "chip")
                Box(
                    Modifier
                        .size(size)
                        .clip(LrShapes.pill)
                        .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                        .lrPressable(role = Role.Button) { onZoom(stop) },
                    contentAlignment = Alignment.Center,
                ) {
                    val label = if (selected && abs(state.zoom - stop) > 0.05f) formatZoom(state.zoom) else formatZoom(stop)
                    LrText(
                        label,
                        style = Lr.type.caption,
                        color = if (selected) Lr.colors.accent else Lr.colors.textSecondary,
                        modifier = Modifier.graphicsLayer { rotationZ = iconRotation },
                    )
                }
            }
        }
        if (dragging) {
            LrText(
                formatZoom(state.zoom),
                style = Lr.type.numeric,
                color = Lr.colors.accent,
                modifier = Modifier.offset(y = (-44).dp).clip(LrShapes.pill).background(GlassStrong).padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

private fun formatZoom(z: Float): String {
    val r = (z * 10).roundToInt() / 10f
    return if (r % 1f == 0f) "${r.toInt()}×" else String.format(Locale.ROOT, "%.1f×", r)
}

// ===================================================================== modes

@Composable
private fun ModeCarousel(modes: List<LrMode>, selected: LrMode, enabled: Boolean, onSelect: (LrMode) -> Unit, onSwipe: (Int) -> Unit) {
    val centers = remember { mutableStateMapOf<LrMode, Float>() }
    var width by remember { mutableFloatStateOf(0f) }
    val target = (width / 2f) - (centers[selected] ?: (width / 2f))
    val shift by animateFloatAsState(target, LrMotion.panel(), label = "carousel")
    val onSwipeState by rememberUpdatedState(onSwipe)
    Box(
        Modifier
            .fillMaxWidth()
            .height(36.dp)
            .onGloballyPositioned { width = it.size.width.toFloat() }
            .pointerInput(Unit) {
                var acc = 0f
                detectHorizontalDragGestures(onDragStart = { acc = 0f }) { change, dx ->
                    change.consume()
                    acc += dx
                    if (abs(acc) > 56.dp.toPx()) {
                        onSwipeState(if (acc < 0) 1 else -1)
                        acc = 0f
                    }
                }
            },
    ) {
        Row(
            Modifier.wrapContentWidth(unbounded = true, align = Alignment.Start).offset { IntOffset(shift.roundToInt(), 0) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            modes.forEach { m ->
                val on = m == selected
                val color by animateColorAsState(if (on) Lr.colors.accent else Lr.colors.textSecondary, LrMotion.quick(), label = "mode")
                val scale by animateFloatAsState(if (on) 1.08f else 1f, LrMotion.quick(), label = "modeScale")
                LrText(
                    m.label,
                    style = Lr.type.label,
                    color = color,
                    modifier = Modifier
                        .onGloballyPositioned { centers[m] = it.positionInParent().x + it.size.width / 2f }
                        .clip(LrShapes.pill)
                        .lrPressable(enabled = enabled, role = Role.Tab) { onSelect(m) }
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .padding(horizontal = 14.dp, vertical = LrSpacing.s),
                )
            }
        }
    }
}

// ===================================================================== shutter & thumbnail

@Composable
private fun Shutter(state: CameraUiState, timerRunning: Boolean, onClick: () -> Unit) {
    val video = state.mode == LrMode.VIDEO
    val burst = state.burst
    val innerSize by animateDpAsState(if (state.recording) 28.dp else if (burst != null) 50.dp else 62.dp, LrMotion.quick(), label = "inner")
    val innerCorner by animateDpAsState(if (state.recording) 8.dp else 31.dp, LrMotion.quick(), label = "corner")
    val innerColor by animateColorAsState(
        when {
            video -> Coral
            burst != null -> Lr.colors.textTertiary
            timerRunning -> Lr.colors.accent
            state.capturing -> Lr.colors.textSecondary
            state.mode == LrMode.NIGHT -> Color(0xFFD9E4F2)
            else -> Lr.colors.textPrimary
        },
        LrMotion.quick(),
        label = "innerColor",
    )
    val ringColor = when (state.mode) {
        LrMode.NIGHT, LrMode.HDR, LrMode.LIVE, LrMode.PRO -> Lr.colors.accent
        else -> Lr.colors.textPrimary
    }
    val progress = burst?.let {
        when (it.phase) {
            BurstProgress.Phase.COLLECTING -> 0.7f * it.collected / it.total.coerceAtLeast(1)
            BurstProgress.Phase.PROCESSING -> 0.85f
            BurstProgress.Phase.SAVING -> 0.97f
        }
    }
    val animatedProgress by animateFloatAsState(progress ?: 0f, tween(200), label = "progress")
    Box(
        Modifier
            .size(80.dp)
            .clip(LrShapes.pill)
            .lrPressable(enabled = state.ready && burst == null && !state.liveSaving, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 4.dp.toPx()
            drawCircle(ringColor.copy(alpha = if (progress != null) 0.25f else 1f), radius = size.minDimension / 2 - stroke / 2, style = Stroke(stroke))
            if (progress != null) {
                drawArc(
                    ringColor, -90f, 360f * animatedProgress, false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        Box(Modifier.size(innerSize).clip(RoundedCornerShape(innerCorner)).background(innerColor))
    }
}

@Composable
private fun LastCapture(state: CameraUiState, repo: MediaRepository, iconRotation: Float, onClick: () -> Unit) {
    val px = with(LocalDensity.current) { 52.dp.roundToPx() }
    val thumb by produceState<Bitmap?>(null, state.lastCapture, state.captureCount) {
        val uri = state.lastCapture ?: repo.load().firstOrNull()?.uri
        value = uri?.let { repo.thumbnail(it, px) }
    }
    Box(
        Modifier
            .size(52.dp)
            .graphicsLayer { rotationZ = iconRotation }
            .clip(LrShapes.medium)
            .background(Glass)
            .border(1.5.dp, Color.White.copy(alpha = 0.8f), LrShapes.medium)
            .lrPressable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val b = thumb
        if (b != null) {
            Image(b.asImageBitmap(), "Última captura", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            LrIcon(LrIcons.Image, tint = Lr.colors.textTertiary, size = 22.dp)
        }
    }
}

// ===================================================================== overlays

@Composable
private fun BoxScope.BurstOverlay(p: BurstProgress, iconRotation: Float) {
    val title = when (p.phase) {
        BurstProgress.Phase.COLLECTING -> "Mantené el teléfono quieto"
        BurstProgress.Phase.PROCESSING -> "Fusionando ${p.collected} cuadros"
        BurstProgress.Phase.SAVING -> "Guardando"
    }
    val detail = when (p.phase) {
        BurstProgress.Phase.COLLECTING -> "${p.label} · cuadro ${p.collected} de ${p.total}"
        BurstProgress.Phase.PROCESSING -> "Alineación, reducción de ruido y tono"
        BurstProgress.Phase.SAVING -> "JPEG en DCIM/LR Camera"
    }
    val pulse = rememberInfiniteTransition(label = "burst")
    val a by pulse.animateFloat(0.55f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (p.phase == BurstProgress.Phase.COLLECTING) 0.15f else 0.45f)))
    Column(
        Modifier
            .align(Alignment.Center)
            .graphicsLayer { rotationZ = iconRotation }
            .clip(LrShapes.large)
            .background(GlassStrong)
            .border(1.dp, Color.White.copy(alpha = 0.1f), LrShapes.large)
            .padding(horizontal = LrSpacing.xl, vertical = LrSpacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LrText(title, style = Lr.type.title, modifier = Modifier.graphicsLayer { alpha = a })
        Spacer(Modifier.height(LrSpacing.xs))
        LrText(detail, style = Lr.type.caption, color = Lr.colors.textSecondary)
    }
}

@Composable
private fun LiveSavingPill(modifier: Modifier) {
    Row(
        modifier.clip(LrShapes.pill).background(GlassStrong).padding(horizontal = LrSpacing.m, vertical = LrSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(LrShapes.pill).background(Lr.colors.accent))
        Spacer(Modifier.width(LrSpacing.s))
        LrText("Grabando movimiento…", style = Lr.type.caption)
    }
}

/** Exposure compensation scale: drag up/down on the viewfinder; tap to reset. */
@Composable
private fun EvPill(ev: Float, modifier: Modifier, onReset: () -> Unit) {
    val accent = Lr.colors.accent
    Column(
        modifier
            .clip(LrShapes.pill)
            .background(GlassStrong)
            .lrPressable(role = Role.Button, onClick = onReset)
            .padding(horizontal = 6.dp, vertical = LrSpacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LrIcon(LrIcons.Bolt, tint = if (ev != 0f) accent else Lr.colors.textSecondary, size = 16.dp)
        Spacer(Modifier.height(4.dp))
        Canvas(Modifier.size(width = 6.dp, height = 110.dp)) {
            drawLine(Color.White.copy(alpha = 0.25f), Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.dp.toPx())
            val y = size.height / 2 - ev / 2f * (size.height / 2)
            drawLine(accent, Offset(size.width / 2, size.height / 2), Offset(size.width / 2, y), 3.dp.toPx(), StrokeCap.Round)
            drawCircle(Color.White, 4.dp.toPx(), Offset(size.width / 2, y))
        }
        Spacer(Modifier.height(4.dp))
        LrText(String.format(Locale.ROOT, "%+.1f", ev), style = Lr.type.caption, color = if (ev != 0f) accent else Lr.colors.textSecondary)
    }
}

@Composable
private fun DevelopingPill(count: Int, modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "dev")
    val a by t.animateFloat(0.4f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "devA")
    Row(
        modifier.clip(LrShapes.pill).background(GlassStrong).padding(horizontal = LrSpacing.m, vertical = LrSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).graphicsLayer { alpha = a }.clip(LrShapes.pill).background(Lr.colors.accent))
        Spacer(Modifier.width(LrSpacing.s))
        LrText(if (count > 1) "Revelando $count fotos RAW…" else "Revelando RAW…", style = Lr.type.caption)
    }
}

@Composable
private fun BoxScope.OpeningIndicator() {
    val t = rememberInfiniteTransition(label = "open")
    val a by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "a")
    LrText("Abriendo cámara…", color = Lr.colors.textTertiary, modifier = Modifier.align(Alignment.Center).graphicsLayer { alpha = a })
}

@Composable
private fun Histogram(frame: ProFrame, modifier: Modifier) {
    Box(modifier.size(120.dp, 56.dp).clip(LrShapes.small).background(Glass)) {
        Canvas(Modifier.fillMaxSize().padding(4.dp)) {
            val h = frame.histogram
            val path = Path().apply {
                moveTo(0f, size.height)
                h.forEachIndexed { i, v -> lineTo(size.width * i / (h.size - 1), size.height * (1f - v)) }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(path, Color.White.copy(alpha = 0.75f))
            if (frame.clippedPercent > 0.5f) {
                drawRect(Coral, Offset(size.width - 3.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height))
            }
        }
    }
}

@Composable
private fun GridOverlay() {
    Canvas(Modifier.fillMaxSize()) {
        val c = Color.White.copy(alpha = 0.28f)
        val w = 1.dp.toPx()
        for (i in 1..2) {
            val x = size.width * i / 3f
            val y = size.height * i / 3f
            drawLine(c, Offset(x, 0f), Offset(x, size.height), w)
            drawLine(c, Offset(0f, y), Offset(size.width, y), w)
        }
    }
}

/** Horizon line from the gravity sensor. Turns cyan when level within 1°. */
@Composable
private fun LevelOverlay() {
    val tilt = rememberTilt() ?: return
    if (tilt.flat || abs(tilt.deviation) > 25f) return
    val level = abs(tilt.deviation) < 1f
    val color by animateColorAsState(if (level) Lr.colors.accent else Color.White.copy(alpha = 0.7f), LrMotion.quick(), label = "level")
    Canvas(Modifier.fillMaxSize()) {
        val c = center
        val half = size.minDimension * 0.16f
        rotate(tilt.snap, c) {
            drawLine(color.copy(alpha = 0.6f), Offset(c.x - half * 1.5f, c.y), Offset(c.x - half * 1.1f, c.y), 1.5.dp.toPx())
            drawLine(color.copy(alpha = 0.6f), Offset(c.x + half * 1.1f, c.y), Offset(c.x + half * 1.5f, c.y), 1.5.dp.toPx())
        }
        rotate(tilt.roll, c) {
            drawLine(color, Offset(c.x - half, c.y), Offset(c.x + half, c.y), (if (level) 2.dp else 1.5.dp).toPx(), cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun BoxScope.FocusRing(at: Offset, key: Int) {
    val anim = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        anim.snapTo(0f)
        anim.animateTo(1f, tween(900))
    }
    val sizePx = with(LocalDensity.current) { 72.dp.toPx() }
    val accent = Lr.colors.accent
    Canvas(
        Modifier
            .size(72.dp)
            .offset { IntOffset((at.x - sizePx / 2).toInt(), (at.y - sizePx / 2).toInt()) }
            .graphicsLayer {
                val t = anim.value
                val s = 1.25f - 0.25f * (t * 4f).coerceAtMost(1f)
                scaleX = s
                scaleY = s
                alpha = if (t < 0.7f) 1f else (1f - (t - 0.7f) / 0.3f)
            },
    ) {
        drawCircle(accent, radius = size.minDimension / 2 - 2.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        drawCircle(Color.White, radius = 2.dp.toPx())
    }
}

@Composable
private fun RecordingPill(ms: Long, modifier: Modifier) {
    val s = ms / 1000
    Row(
        modifier.clip(LrShapes.pill).background(GlassStrong).padding(horizontal = LrSpacing.m, vertical = LrSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(LrShapes.pill).background(Coral))
        Spacer(Modifier.width(LrSpacing.s))
        LrText(String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60), style = Lr.type.numeric)
    }
}

@Composable
private fun BoxScope.ErrorCard(message: String, onRetry: () -> Unit) {
    Column(
        Modifier
            .align(Alignment.Center)
            .padding(LrSpacing.l)
            .clip(LrShapes.large)
            .background(GlassStrong)
            .border(1.dp, Color.White.copy(alpha = 0.1f), LrShapes.large)
            .padding(LrSpacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LrIcon(LrIcons.Info, tint = Lr.colors.warning, size = 28.dp)
        Spacer(Modifier.height(LrSpacing.s))
        LrText(message, color = Lr.colors.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(LrSpacing.m))
        LrButton("Reintentar", onRetry, style = LrButtonStyle.Primary)
    }
}
