package dev.absolutelr.camera.gallery

import android.content.Intent
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrActionRow
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIconButton
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrMetricRow
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSheet
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.LrTone
import dev.absolutelr.sysinfo.Parsers
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GalleryScreen(repo: MediaRepository, openNewest: Boolean, onClose: () -> Unit, onCompare: () -> Unit = {}) {
    var items by remember { mutableStateOf<List<MediaItem>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(reload) {
        val loaded = repo.load()
        items = loaded
        if (openNewest && reload == 0 && loaded.isNotEmpty()) viewerIndex = 0
    }

    BackHandler(onBack = { if (viewerIndex != null) viewerIndex = null else onClose() })

    Box(Modifier.fillMaxSize().background(Lr.colors.background)) {
        GalleryGrid(items, repo, onClose, onCompare, onOpen = { viewerIndex = it })
        val list = items
        AnimatedVisibility(viewerIndex != null && list != null && list.isNotEmpty(), enter = fadeIn(tween(160)), exit = fadeOut(tween(140))) {
            if (list != null && list.isNotEmpty()) {
                Viewer(
                    items = list,
                    start = (viewerIndex ?: 0).coerceIn(0, list.lastIndex),
                    repo = repo,
                    onBack = { viewerIndex = null },
                    onChanged = { reload++ },
                )
            }
        }
    }
}

@Composable
private fun GalleryGrid(items: List<MediaItem>?, repo: MediaRepository, onClose: () -> Unit, onCompare: () -> Unit, onOpen: (Int) -> Unit) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(top = top).padding(horizontal = LrSpacing.s, vertical = LrSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LrIconButton(LrIcons.ChevronLeft, "Volver a la cámara", onClose, tint = Lr.colors.textPrimary)
            Column(Modifier.weight(1f)) {
                LrText("Galería", style = Lr.type.title)
                LrText(
                    items?.let { "${it.size} elementos · DCIM/LR Camera" } ?: "Cargando…",
                    style = Lr.type.caption,
                    color = Lr.colors.textTertiary,
                )
            }
            LrText(
                "Comparar",
                style = Lr.type.label,
                color = Lr.colors.accent,
                modifier = Modifier.clip(LrShapes.pill).border(1.dp, Lr.colors.accent, LrShapes.pill)
                    .pointerInput(Unit) { detectTapGestures { onCompare() } }
                    .padding(horizontal = LrSpacing.m, vertical = 6.dp),
            )
        }
        when {
            items == null -> Unit
            items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LrIcon(LrIcons.Camera, tint = Lr.colors.textTertiary, size = 32.dp)
                    Spacer(Modifier.height(LrSpacing.m))
                    LrText("Todavía no hay fotos ni videos", color = Lr.colors.textSecondary)
                }
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 2.dp, end = 2.dp, bottom = bottom + LrSpacing.l),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(items, key = { _, it -> it.id }) { i, item -> Thumb(item, repo) { onOpen(i) } }
            }
        }
    }
}

@Composable
private fun Thumb(item: MediaItem, repo: MediaRepository, onClick: () -> Unit) {
    val px = with(LocalDensity.current) { 140.dp.roundToPx() }
    val bmp by produceState<android.graphics.Bitmap?>(null, item.uri) { value = repo.thumbnail(item.uri, px) }
    Box(
        Modifier
            .aspectRatio(1f)
            .background(Lr.colors.surface)
            .pointerInput(item.id) { detectTapGestures { onClick() } },
    ) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        val badge = if (item.isLive) "LIVE" else item.engine
        if (badge != null) {
            LrText(
                badge,
                style = Lr.type.caption,
                color = Lr.colors.accent,
                modifier = Modifier.align(Alignment.TopEnd).padding(LrSpacing.xs).clip(LrShapes.pill)
                    .background(Lr.colors.scrim.copy(alpha = 0.75f)).padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
        if (item.isVideo) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(LrSpacing.xs).clip(LrShapes.pill)
                    .background(Lr.colors.scrim).padding(horizontal = LrSpacing.s, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LrIcon(LrIcons.Play, tint = Lr.colors.textPrimary, size = 10.dp)
                Spacer(Modifier.width(LrSpacing.xs))
                LrText(duration(item.durationMs), style = Lr.type.caption)
            }
        }
    }
}

@Composable
private fun Viewer(items: List<MediaItem>, start: Int, repo: MediaRepository, onBack: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = start) { items.size }
    var chrome by remember { mutableStateOf(true) }
    var infoFor by remember { mutableStateOf<MediaItem?>(null) }
    var confirmDelete by remember { mutableStateOf<MediaItem?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toast) { if (toast != null) { kotlinx.coroutines.delay(2200); toast = null } }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { onChanged() }
    val maxPx = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.roundToPx() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { items[it].id }) { page ->
            val item = items[page]
            if (item.isVideo) {
                VideoPage(item, active = page == pager.currentPage, onTap = { chrome = !chrome })
            } else {
                PhotoPage(item, repo, maxPx, active = page == pager.currentPage, onTap = { chrome = !chrome })
            }
        }

        val current = items.getOrNull(pager.currentPage)
        AnimatedVisibility(chrome, enter = fadeIn(tween(120)), exit = fadeOut(tween(120))) {
            Box(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().background(Lr.colors.scrim.copy(alpha = 0.55f))
                        .windowInsetsPadding(WindowInsets.statusBars).padding(LrSpacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LrIconButton(LrIcons.ChevronLeft, "Volver", onBack, tint = Lr.colors.textPrimary)
                    current?.let {
                        Column(Modifier.weight(1f)) {
                            LrText(date(it.dateMs), style = Lr.type.label)
                            LrText("${pager.currentPage + 1} de ${items.size}", style = Lr.type.caption, color = Lr.colors.textTertiary)
                        }
                    }
                }
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Lr.colors.scrim.copy(alpha = 0.55f))
                        .windowInsetsPadding(WindowInsets.navigationBars).padding(LrSpacing.m),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    LrIconButton(LrIcons.Share, "Compartir", {
                        current?.let { item ->
                            val send = Intent(Intent.ACTION_SEND)
                                .setType(item.mime.ifBlank { if (item.isVideo) "video/mp4" else "image/jpeg" })
                                .putExtra(Intent.EXTRA_STREAM, item.uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            context.startActivity(Intent.createChooser(send, "Compartir"))
                        }
                    }, tint = Lr.colors.textPrimary)
                    if (current?.isLive == true) {
                        LrIconButton(LrIcons.Video, "Guardar el movimiento como video", {
                            scope.launch {
                                val uri = repo.exportMotion(current)
                                toast = if (uri != null) "Movimiento guardado como video" else "No se pudo exportar el movimiento"
                                if (uri != null) onChanged()
                            }
                        }, tint = Lr.colors.textPrimary)
                    }
                    LrIconButton(LrIcons.Info, "Información", { infoFor = current }, tint = Lr.colors.textPrimary)
                    LrIconButton(LrIcons.Trash, "Eliminar", { confirmDelete = current }, tint = Lr.colors.textPrimary)
                }
            }
        }

        LrSheet(visible = infoFor != null, onDismiss = { infoFor = null }) {
            infoFor?.let { it ->
                LrText(it.name, style = Lr.type.headline, maxLines = 1)
                Spacer(Modifier.height(LrSpacing.s))
                LrMetricRow("Fecha", date(it.dateMs))
                if (it.width > 0) LrMetricRow("Resolución", "${it.width} × ${it.height} · ${String.format(Locale.ROOT, "%.1f", it.width.toLong() * it.height / 1e6)} MP")
                LrMetricRow("Tamaño", Parsers.formatBytes(it.sizeBytes))
                if (it.isVideo) LrMetricRow("Duración", duration(it.durationMs))
                if (it.isLive) LrMetricRow("Tipo", "Motion Photo (foto + video)")
                if (it.isRaw) LrMetricRow("Tipo", "RAW DNG del sensor")
                val details by produceState<PhotoDetails?>(null, it.id) { value = repo.details(it) }
                details?.let { d ->
                    d.model?.let { v -> LrMetricRow("Cámara", v) }
                    d.iso?.let { v -> LrMetricRow("ISO", v) }
                    d.exposure?.let { v -> LrMetricRow("Obturación", v) }
                    d.aperture?.let { v -> LrMetricRow("Apertura", v) }
                    d.focal?.let { v -> LrMetricRow("Focal", v) }
                    d.processing?.let { v ->
                        Spacer(Modifier.height(LrSpacing.s))
                        LrText("Procesamiento", style = Lr.type.label, color = Lr.colors.textSecondary)
                        LrText(v, style = Lr.type.caption, color = Lr.colors.textTertiary)
                    }
                }
            }
        }

        toast?.let { msg ->
            LrText(
                msg,
                style = Lr.type.label,
                modifier = Modifier.align(Alignment.Center).clip(LrShapes.pill).background(Lr.colors.scrim.copy(alpha = 0.85f))
                    .padding(horizontal = LrSpacing.l, vertical = LrSpacing.s),
            )
        }

        LrSheet(visible = confirmDelete != null, onDismiss = { confirmDelete = null }) {
            confirmDelete?.let { item ->
                LrText(if (item.isVideo) "¿Eliminar este video?" else "¿Eliminar esta foto?", style = Lr.type.headline)
                Spacer(Modifier.height(LrSpacing.m))
                LrActionRow("Eliminar", LrIcons.Trash, {
                    confirmDelete = null
                    scope.launch {
                        when (val r = repo.delete(item)) {
                            MediaRepository.DeleteResult.Deleted -> onChanged()
                            is MediaRepository.DeleteResult.NeedsConfirmation ->
                                deleteLauncher.launch(IntentSenderRequest.Builder(r.sender).build())
                            MediaRepository.DeleteResult.Failed -> Unit
                        }
                    }
                }, tone = LrTone.Critical)
                LrActionRow("Cancelar", LrIcons.Close, { confirmDelete = null })
            }
        }
    }
}

@Composable
private fun PhotoPage(item: MediaItem, repo: MediaRepository, maxPx: Int, active: Boolean, onTap: () -> Unit) {
    val bmp by produceState<android.graphics.Bitmap?>(null, item.uri) { value = repo.fullImage(item.uri, maxPx) }
    var zoomed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (zoomed) 2.5f else 1f, tween(220), label = "zoom")
    var clip by remember { mutableStateOf<java.io.File?>(null) }
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(item.id, active) {
        if (item.isLive && active) {
            clip = repo.motionClip(item)
            if (clip != null) playing = true // play once when the photo comes into view, like a Live Photo
        } else {
            playing = false
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(item.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { zoomed = !zoomed },
                    onLongPress = { if (clip != null) playing = true },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        bmp?.let {
            Image(
                it.asImageBitmap(), null,
                Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale },
                contentScale = ContentScale.Fit,
            )
        }
        val file = clip
        if (playing && file != null) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoPath(file.path)
                        setOnPreparedListener { mp -> mp.setVolume(0f, 0f); start() }
                        setOnCompletionListener { playing = false }
                        setOnErrorListener { _, _, _ -> playing = false; true }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                onRelease = { it.stopPlayback() },
            )
        }
        if (item.isLive) {
            LrText(
                if (playing) "● LIVE" else "LIVE · mantené presionado",
                style = Lr.type.caption,
                color = if (playing) Lr.colors.accent else Lr.colors.textPrimary,
                modifier = Modifier.align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.statusBars).padding(top = 64.dp, start = LrSpacing.m)
                    .clip(LrShapes.pill).background(Lr.colors.scrim.copy(alpha = 0.7f))
                    .padding(horizontal = LrSpacing.s, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun VideoPage(item: MediaItem, active: Boolean, onTap: () -> Unit) {
    var playing by remember { mutableStateOf(false) }
    val view = remember { arrayOfNulls<VideoView>(1) }
    LaunchedEffect(active) { if (!active) { view[0]?.pause(); playing = false } }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setVideoURI(item.uri)
                    setOnPreparedListener { mp -> mp.isLooping = false; seekTo(1) }
                    setOnCompletionListener { playing = false }
                    view[0] = this
                }
            },
            modifier = Modifier.fillMaxWidth(),
            onRelease = { it.stopPlayback() },
        )
        Box(
            Modifier.fillMaxSize().pointerInput(item.id) {
                detectTapGestures {
                    val v = view[0]
                    if (v != null) {
                        if (v.isPlaying) { v.pause(); playing = false } else { v.start(); playing = true }
                    }
                    onTap()
                }
            },
        )
        if (!playing) {
            Box(
                Modifier.size(72.dp).clip(LrShapes.pill).background(Lr.colors.scrim.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center,
            ) { LrIcon(LrIcons.Play, tint = Lr.colors.textPrimary, size = 30.dp) }
        }
    }
}

private fun duration(ms: Long): String {
    val s = ms / 1000
    return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

private fun date(ms: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault()).format(Date(ms))
