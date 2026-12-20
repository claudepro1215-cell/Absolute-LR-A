package dev.absolutelr.camera.ui

import android.graphics.Bitmap
import android.view.Surface
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.camera.CameraActivity
import dev.absolutelr.camera.CameraSettingsStore
import dev.absolutelr.camera.CaptureMode
import dev.absolutelr.camera.FlashSetting
import dev.absolutelr.camera.LrCameraController
import dev.absolutelr.camera.PhotoAspect
import dev.absolutelr.camera.gallery.MediaRepository
import dev.absolutelr.design.Lr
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
import kotlin.math.roundToInt

private val Coral = Color(0xFFF07167)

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
    val scope = rememberCoroutineScope()

    var showSettings by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var focusKey by remember { mutableIntStateOf(0) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var timerJob by remember { mutableStateOf<Job?>(null) }
    val flashOverlay = remember { Animatable(0f) }

    LaunchedEffect(rotation) { controller.setRotation(rotation) }

    // UI icons turn with the phone while the layout stays portrait.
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

    fun shutter() {
        if (state.mode == CaptureMode.VIDEO) {
            controller.toggleRecording()
            return
        }
        if (timerJob?.isActive == true) { // second press cancels the timer
            timerJob?.cancel(); countdown = null; return
        }
        val secs = settings.timerSeconds
        if (secs == 0) {
            controller.takePhoto()
            return
        }
        timerJob = scope.launch {
            for (n in secs downTo 1) { countdown = n; delay(1000) }
            countdown = null
            controller.takePhoto()
        }
    }

    LaunchedEffect(Unit) { activity.shutterKeys.collect { shutter() } }

    // Brief dim on every photo: confirms the capture without blocking the preview.
    LaunchedEffect(state.captureCount) {
        if (state.captureCount > 0 && state.mode.isPhoto) {
            flashOverlay.snapTo(0.55f)
            flashOverlay.animateTo(0f, tween(220))
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                state = state,
                timer = settings.timerSeconds,
                grid = settings.grid,
                iconRotation = iconRotation,
                onFlash = { if (state.mode == CaptureMode.VIDEO) controller.toggleTorch() else controller.cycleFlash() },
                onHdr = controller::toggleHdr,
                onTimer = {
                    val next = when (settings.timerSeconds) { 0 -> 3; 3 -> 10; else -> 0 }
                    settingsStore.update { it.copy(timerSeconds = next) }
                },
                onGrid = { settingsStore.update { it.copy(grid = !it.grid) } },
                onSettings = { showSettings = true },
            )

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                val ratio = if (state.mode == CaptureMode.VIDEO || settings.aspect == PhotoAspect.R16_9) 9f / 16f else 3f / 4f
                Box(
                    Modifier
                        .aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 0.7f)
                        .clip(LrShapes.medium)
                        .background(Color.Black)
                        .pointerInput(Unit) {
                            detectTapGestures { p ->
                                controller.focusAt(p.x, p.y)
                                focusPoint = p
                                focusKey++
                            }
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, _, zoom, _ -> if (zoom != 1f) controller.zoomBy(zoom) }
                        },
                ) {
                    AndroidView(
                        factory = {
                            (controller.previewView.parent as? ViewGroup)?.removeView(controller.previewView)
                            controller.previewView
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (settings.grid) GridOverlay()
                    focusPoint?.let { FocusRing(it, focusKey) }
                    countdown?.let { n ->
                        LrText(
                            n.toString(),
                            style = Lr.type.display,
                            modifier = Modifier.align(Alignment.Center).graphicsLayer { rotationZ = iconRotation },
                        )
                    }
                    if (state.recording) RecordingPill(state.recordingMs, Modifier.align(Alignment.TopCenter).padding(top = LrSpacing.m))
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = flashOverlay.value }.background(Color.Black))
                    if (!state.ready && state.error == null) {
                        LrText("Abriendo cámara…", color = Lr.colors.textTertiary, modifier = Modifier.align(Alignment.Center))
                    }
                    state.error?.let { ErrorCard(it, onRetry = { controller.clearError(); controller.rebind() }) }
                }
            }

            BottomControls(
                state = state,
                repo = repo,
                iconRotation = iconRotation,
                timerRunning = countdown != null,
                onZoom = controller::setZoom,
                onMode = controller::setMode,
                onShutter = ::shutter,
                onSwitch = controller::switchLens,
                onGallery = onOpenGallery,
            )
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
        )
    }
}

// ===================================================================== top bar

@Composable
private fun TopBar(
    state: dev.absolutelr.camera.CameraUiState,
    timer: Int,
    grid: Boolean,
    iconRotation: Float,
    onFlash: () -> Unit,
    onHdr: () -> Unit,
    onTimer: () -> Unit,
    onGrid: () -> Unit,
    onSettings: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = LrSpacing.m, vertical = LrSpacing.s),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val video = state.mode == CaptureMode.VIDEO
        if (state.hasFlash) {
            val on = if (video) state.torch else state.flash != FlashSetting.OFF
            TopButton(
                icon = if (on) LrIcons.Bolt else LrIcons.FlashOff,
                badge = if (!video && state.flash == FlashSetting.AUTO) "A" else null,
                active = on,
                rotation = iconRotation,
                description = "Flash",
                onClick = onFlash,
            )
        } else {
            Spacer(Modifier.size(44.dp))
        }
        if (state.hdrAvailable && state.mode == CaptureMode.PHOTO) {
            TextChip("HDR", state.hdrOn, iconRotation, onHdr)
        }
        if (!video) {
            TopButton(LrIcons.Timer, if (timer > 0) "${timer}s" else null, timer > 0, iconRotation, "Temporizador", onTimer)
        }
        TopButton(LrIcons.GridLines, null, grid, iconRotation, "Cuadrícula", onGrid)
        TopButton(LrIcons.Sliders, null, false, iconRotation, "Ajustes", onSettings)
    }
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

// ===================================================================== bottom

@Composable
private fun BottomControls(
    state: dev.absolutelr.camera.CameraUiState,
    repo: MediaRepository,
    iconRotation: Float,
    timerRunning: Boolean,
    onZoom: (Float) -> Unit,
    onMode: (CaptureMode) -> Unit,
    onShutter: () -> Unit,
    onSwitch: () -> Unit,
    onGallery: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = LrSpacing.m),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(LrSpacing.m))
        ZoomChips(state, iconRotation, onZoom)
        Spacer(Modifier.height(LrSpacing.m))
        AnimatedVisibility(!state.recording, enter = fadeIn(), exit = fadeOut()) {
            ModeSelector(state.availableModes, state.mode, onMode)
        }
        Spacer(Modifier.height(LrSpacing.l))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = LrSpacing.xl),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LastCapture(state, repo, iconRotation, onGallery)
            Shutter(state, timerRunning, onShutter)
            val turn by animateFloatAsState(if (state.lensFacing == CameraSelector.LENS_FACING_FRONT) 180f else 0f, tween(300), label = "turn")
            Box(
                Modifier
                    .size(52.dp)
                    .clip(LrShapes.pill)
                    .background(Lr.colors.surface.copy(alpha = 0.85f))
                    .lrPressable(enabled = state.hasFrontAndBack && !state.recording, role = Role.Button, onClick = onSwitch),
                contentAlignment = Alignment.Center,
            ) {
                LrIcon(
                    LrIcons.Rotate,
                    tint = if (state.recording) Lr.colors.textTertiary else Lr.colors.textPrimary,
                    size = 24.dp,
                    contentDescription = "Cambiar cámara",
                    modifier = Modifier.graphicsLayer { rotationZ = turn + iconRotation },
                )
            }
        }
    }
}

@Composable
private fun ZoomChips(state: dev.absolutelr.camera.CameraUiState, iconRotation: Float, onZoom: (Float) -> Unit) {
    if (!state.ready || state.maxZoom <= 1f) {
        Spacer(Modifier.height(40.dp))
        return
    }
    val stops = buildList {
        if (state.minZoom < 0.95f) add(state.minZoom)
        add(1f)
        if (state.maxZoom >= 2f) add(2f)
        if (state.maxZoom >= 5f) add(5f)
    }
    val nearest = stops.minByOrNull { abs(it - state.zoom) } ?: 1f
    Row(
        Modifier.clip(LrShapes.pill).background(Lr.colors.surface.copy(alpha = 0.55f)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        stops.forEach { stop ->
            val selected = stop == nearest
            val size by animateDpAsState(if (selected) 40.dp else 34.dp, LrMotion.quick(), label = "chip")
            Box(
                Modifier
                    .size(size)
                    .clip(LrShapes.pill)
                    .background(if (selected) Lr.colors.scrim else Color.Transparent)
                    .lrPressable(role = Role.Button) { onZoom(stop) },
                contentAlignment = Alignment.Center,
            ) {
                val label = if (selected && abs(state.zoom - stop) > 0.05f) formatZoom(state.zoom) else formatZoom(stop)
                LrText(
                    label,
                    style = Lr.type.caption,
                    color = if (selected) Lr.colors.textPrimary else Lr.colors.textSecondary,
                    modifier = Modifier.graphicsLayer { rotationZ = iconRotation },
                )
            }
        }
    }
}

private fun formatZoom(z: Float): String {
    val r = (z * 10).roundToInt() / 10f
    return if (r % 1f == 0f) "${r.toInt()}×" else String.format(Locale.ROOT, "%.1f×", r)
}

@Composable
private fun ModeSelector(modes: List<CaptureMode>, selected: CaptureMode, onSelect: (CaptureMode) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(LrSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
        modes.forEach { m ->
            val on = m == selected
            val color by animateColorAsState(if (on) Lr.colors.textPrimary else Lr.colors.textTertiary, LrMotion.quick(), label = "mode")
            Column(
                Modifier.clip(LrShapes.pill).lrPressable(role = Role.Tab) { onSelect(m) }.padding(horizontal = LrSpacing.m, vertical = LrSpacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LrText(m.label, style = Lr.type.label, color = color)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.size(4.dp).clip(LrShapes.pill).background(if (on) Lr.colors.accent else Color.Transparent))
            }
        }
    }
}

@Composable
private fun Shutter(state: dev.absolutelr.camera.CameraUiState, timerRunning: Boolean, onClick: () -> Unit) {
    val video = state.mode == CaptureMode.VIDEO
    val innerSize by animateDpAsState(if (state.recording) 28.dp else 62.dp, LrMotion.quick(), label = "inner")
    val innerCorner by animateDpAsState(if (state.recording) 8.dp else 31.dp, LrMotion.quick(), label = "corner")
    val innerColor by animateColorAsState(
        when {
            video -> Coral
            timerRunning -> Lr.colors.accent
            state.capturing -> Lr.colors.textSecondary
            else -> Lr.colors.textPrimary
        },
        LrMotion.quick(),
        label = "innerColor",
    )
    Box(
        Modifier
            .size(78.dp)
            .clip(LrShapes.pill)
            .border(4.dp, Lr.colors.textPrimary, LrShapes.pill)
            .lrPressable(enabled = state.ready, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(innerSize)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(innerCorner))
                .background(innerColor),
        )
    }
}

@Composable
private fun LastCapture(state: dev.absolutelr.camera.CameraUiState, repo: MediaRepository, iconRotation: Float, onClick: () -> Unit) {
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
            .background(Lr.colors.surface)
            .border(1.5.dp, Lr.colors.textPrimary.copy(alpha = 0.8f), LrShapes.medium)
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

@Composable
private fun BoxScope.FocusRing(at: Offset, key: Int) {
    val anim = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        anim.snapTo(0f)
        anim.animateTo(1f, tween(900))
    }
    val sizePx = with(LocalDensity.current) { 72.dp.toPx() }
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
        drawCircle(Color.White, radius = size.minDimension / 2 - 2.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        drawCircle(Color.White, radius = 2.dp.toPx())
    }
}

@Composable
private fun RecordingPill(ms: Long, modifier: Modifier) {
    val s = ms / 1000
    Row(
        modifier.clip(LrShapes.pill).background(Lr.colors.scrim.copy(alpha = 0.7f)).padding(horizontal = LrSpacing.m, vertical = LrSpacing.xs),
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
            .clip(LrShapes.medium)
            .background(Lr.colors.surface)
            .padding(LrSpacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LrText(message, color = Lr.colors.textPrimary)
        Spacer(Modifier.height(LrSpacing.m))
        dev.absolutelr.design.LrButton("Reintentar", onRetry, style = dev.absolutelr.design.LrButtonStyle.Primary)
    }
}
