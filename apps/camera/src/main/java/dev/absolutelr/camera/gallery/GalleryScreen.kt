package dev.absolutelr.camera.gallery

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.absolutelr.camera.phone.PhoneCamera
import dev.absolutelr.camera.process.JobView
import dev.absolutelr.camera.store.HistoryStore
import dev.absolutelr.camera.store.MediaWriter
import dev.absolutelr.camera.ui.Hole
import dev.absolutelr.camera.ui.OrbButton
import dev.absolutelr.camera.ui.PageHeader
import dev.absolutelr.camera.ui.ProgressHole
import dev.absolutelr.camera.ui.RingChips
import dev.absolutelr.camera.ui.SmallTitle
import dev.absolutelr.camera.ui.StatusPill
import dev.absolutelr.camera.ui.mp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSheet
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.media.PhotoTraits
import dev.absolutelr.media.ShotHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Everything a photo says about itself. */
class PhotoFacts(val traits: PhotoTraits?, val details: PhotoDetails?, val measured: List<Pair<String, String>>)

private suspend fun readFacts(repo: MediaRepository, resolver: android.content.ContentResolver, history: HistoryStore, m: MediaItem): PhotoFacts = withContext(Dispatchers.IO) {
    val head = if (m.isVideo || m.isRaw) null else runCatching { resolver.openInputStream(m.uri)?.use { it.readNBytes(400_000) } }.getOrNull()
    val h = history.get(m.name)
    PhotoFacts(head?.let { PhotoTraits.read(it) }, repo.details(m), h?.keys()?.asSequence()?.map { k -> k.replaceFirstChar { it.uppercase() } to h.optString(k) }?.toList().orEmpty())
}

/** Short labels of what kind of file it is. Resolution is the real one of the file, and enlarged sources say so. */
fun labels(m: MediaItem, t: PhotoTraits?): List<String> = buildList {
    if (m.isVideo) add("Video ${m.durationMs / 60_000}:${"%02d".format(m.durationMs / 1000 % 60)}")
    val w = t?.width?.takeIf { it > 0 } ?: m.width
    val h = t?.height?.takeIf { it > 0 } ?: m.height
    if (w > 0 && h > 0) add(if (m.isVideo) "${maxOf(w, h)}×${minOf(w, h)}" else mp(w * h / 1e6f))
    if (m.isRaw) add("RAW") else if (!m.isVideo) add(if (t?.ultraHdr == true) "Ultra HDR" else "JPEG")
    if (m.isLive) add("Live")
    val r = t?.history?.get(ShotHistory.RESOLUTION).orEmpty()
    if (r.startsWith("multicuadro")) add("Multicuadro ×2")
    if (!t?.history?.get(ShotHistory.AI).isNullOrEmpty()) add("IA: menos ruido")
}

/** The "before" of a photo: a single frame, developed without merging, denoising or sharpening. Kept for the last ones. */
fun beforeFile(context: Context, name: String) = File(File(context.filesDir, "before"), name.substringBeforeLast('.') + ".jpg")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(repo: MediaRepository, history: HistoryStore, jobs: List<JobView>, progress: () -> Float?, saved: Uri?, openNewest: Boolean, onCompare: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val loader = remember { PhotoLoader(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<MediaItem>?>(null) }
    var at by remember { mutableStateOf<Long?>(null) }
    var first by remember { mutableStateOf(openNewest) }
    var pendingDelete by remember { mutableStateOf<MediaItem?>(null) }
    var source by remember { mutableStateOf(Source.LR) }
    val both = remember { PhoneCamera.available(context) }
    suspend fun reload() { items = repo.load(source) }
    LaunchedEffect(saved, jobs.size, source) {
        reload()
        if (first) { first = false; if (jobs.isEmpty()) at = items?.firstOrNull()?.id }
    }
    val confirm = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r -> if (r.resultCode == Activity.RESULT_OK) scope.launch { pendingDelete = null; reload() } }
    fun delete(m: MediaItem) = scope.launch {
        when (val r = repo.delete(m)) {
            is MediaRepository.DeleteResult.NeedsConfirmation -> { pendingDelete = m; confirm.launch(IntentSenderRequest.Builder(r.sender).build()) }
            else -> { beforeFile(context, m.name).delete(); reload() }
        }
    }
    BackHandler { if (at != null) at = null else onClose() }
    GalleryView(items, at, { at = it }, loader, if (source == Source.LR) jobs else emptyList(), progress, repo, history, { delete(it) }, onCompare, onClose, source = source.takeIf { both }, onSource = { items = null; source = it })
}

/** The gallery itself, given its photos. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryView(
    items: List<MediaItem>?, at: Long?, onOpen: (Long?) -> Unit, loader: PhotoLoader, jobs: List<JobView>, progress: () -> Float?, repo: MediaRepository, history: HistoryStore,
    onDelete: (MediaItem) -> Unit, onCompare: () -> Unit, onClose: () -> Unit, startInfo: Boolean = false, example: PhotoFacts? = null, source: Source? = null, onSource: (Source) -> Unit = {},
) {
    val list = items.orEmpty()
    Box(Modifier.fillMaxSize().background(Hole.Void)) {
        Column(Modifier.fillMaxSize()) {
            PageHeader("Galería", onClose) { OrbButton(LrIcons.Sliders, "Comparar dos fotos", onCompare, size = 42.dp) }
            if (source != null) RingChips(listOf(Source.LR to "LR Camera", Source.PHONE to PhoneCamera.brand), source, onSource, Modifier.padding(start = 14.dp, bottom = 10.dp))
            val state = rememberLazyGridState()
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), state, contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 40.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(jobs, key = { "job-${it.id}" }) { j -> JobCell(j, if (j === jobs.first()) progress else ({ 0f })) }
                items(list, key = { it.id }) { m -> Cell(m, loader) { onOpen(m.id) } }
                if (items != null && list.isEmpty() && jobs.isEmpty()) item(span = { GridItemSpan(3) }) {
                    Column(Modifier.fillMaxWidth().padding(top = 120.dp), horizontalAlignment = Alignment.CenterHorizontally) { LrText("Todavía no hay fotos", style = Lr.type.headline); LrText(if (source == Source.PHONE) "Acá se ven las de la cámara del teléfono, si LR tiene permiso para ver tus fotos." else "Las que saques aparecen acá.", style = Lr.type.label, color = Lr.colors.textTertiary) }
                }
            }
        }
        val start = list.indexOfFirst { it.id == at }
        AnimatedVisibility(start >= 0, enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) {
            if (start >= 0) Viewer(list, start, loader, repo, history, startInfo, example, onDelete) { onOpen(null) }
        }
    }
}

@Composable
private fun Cell(m: MediaItem, loader: PhotoLoader, onClick: () -> Unit) {
    var b by remember(m.id) { mutableStateOf(loader.cached(m.id)) }
    LaunchedEffect(m.id) { if (b == null) b = loader.thumb(m, 384) }
    Box(Modifier.aspectRatio(1f).clip(LrShapes.small).background(Hole.Graphite).lrPressable(role = Role.Image, onClick = onClick)) {
        b?.let { Image(it.asImageBitmap(), m.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        val t = when { m.isVideo -> "%d:%02d".format(m.durationMs / 60_000, m.durationMs / 1000 % 60); m.isLive -> "LIVE"; m.isRaw -> "RAW"; else -> null }
        if (t != null) LrText(t, Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(LrShapes.pill).background(Color(0xB3050609)).padding(horizontal = 7.dp, vertical = 2.dp), style = Lr.type.caption, color = Hole.Cold)
    }
}

@Composable
private fun JobCell(j: JobView, progress: () -> Float?) {
    Box(Modifier.aspectRatio(1f).clip(LrShapes.small).background(Hole.Graphite), contentAlignment = Alignment.Center) {
        j.preview?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer { alpha = 0.45f }, contentScale = ContentScale.Crop) }
        ProgressHole(progress, size = 86.dp, ai = j.ai)
        if (j.recovered) LrText("recuperada", Modifier.align(Alignment.BottomCenter).padding(6.dp), style = Lr.type.caption, color = Hole.Cold)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Viewer(list: List<MediaItem>, start: Int, loader: PhotoLoader, repo: MediaRepository, history: HistoryStore, startInfo: Boolean, example: PhotoFacts?, onDelete: (MediaItem) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(start) { list.size }
    val pose = remember { PhotoPose() }
    var chrome by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf(startInfo) }
    var playing by remember { mutableStateOf<Uri?>(null) }
    var compare by remember { mutableStateOf<Pair<Bitmap, Bitmap>?>(null) }
    var sure by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(note) { if (note != null) { kotlinx.coroutines.delay(2200); note = null } }
    val item = list.getOrNull(pager.currentPage) ?: return
    var facts by remember { mutableStateOf(example) }
    LaunchedEffect(pager.currentPage) { pose.reset(); playing = null; compare = null; sure = false }
    LaunchedEffect(item.id) { if (example == null) { facts = null; facts = readFacts(repo, context.contentResolver, history, item) } }
    val window = (context as? Activity)?.window
    DisposableEffect(Unit) { onDispose { window?.colorMode = ActivityInfo.COLOR_MODE_DEFAULT } }
    BackHandler { if (info) info = false else if (compare != null) compare = null else if (playing != null) playing = null else onClose() }
    val still = LocalInspectionMode.current
    val rise = remember { Animatable(if (still) 1f else 0.94f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, spring(0.82f, 380f)) }
    Box(Modifier.fillMaxSize().background(Color.Black).graphicsLayer { scaleX = rise.value; scaleY = rise.value }) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !pose.zoomed && compare == null && playing == null, key = { list.getOrNull(it)?.id ?: it }, pageSpacing = 14.dp) { p ->
            val m = list.getOrNull(p) ?: return@HorizontalPager
            val mine = p == pager.currentPage
            val own = remember { PhotoPose() }
            PhotoView(m, loader, if (mine) pose else own, { if (m.isVideo) playing = m.uri else chrome = !chrome }, onHdr = { hdr -> if (mine && android.os.Build.VERSION.SDK_INT >= 34) window?.colorMode = if (hdr) ActivityInfo.COLOR_MODE_HDR else ActivityInfo.COLOR_MODE_DEFAULT })
            if (m.isVideo && playing == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { OrbButton(LrIcons.Play, "Reproducir", { playing = m.uri }, size = 72.dp) }
        }
        compare?.let { (a, b) -> Box(Modifier.fillMaxSize().background(Color.Black)) { Curtain(a, b, "Un cuadro solo" to "LR Fusion") } }
        playing?.let { uri -> Player(uri, loop = !item.isVideo) { playing = null } }

        AnimatedVisibility(chrome && !pose.zoomed, enter = fadeIn(tween(140)), exit = fadeOut(tween(140))) {
            Box(Modifier.fillMaxSize()) {
                Row(Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color(0x99050609)).padding(start = 12.dp, end = 12.dp, top = 38.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OrbButton(LrIcons.ChevronLeft, "Volver", { if (compare != null) compare = null else onClose() }, size = 42.dp)
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        LrText(SimpleDateFormat("d 'de' MMMM, HH:mm", Locale("es", "AR")).format(Date(item.dateMs)), style = Lr.type.label, color = Hole.Cold, maxLines = 1)
                        LrText(labels(item, facts?.traits).joinToString("  ·  "), style = Lr.type.caption, color = Lr.colors.textSecondary, maxLines = 1)
                    }
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99050609)).navigationBarsPadding().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    note?.let { StatusPill(it, Modifier.padding(bottom = 12.dp)) }
                    if (sure) Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LrText("¿Borrar esta ${if (item.isVideo) "grabación" else "foto"}?", style = Lr.type.label)
                        Pill("Borrar") { sure = false; onDelete(item); if (list.size <= 1) onClose() }
                        Pill("No") { sure = false }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        OrbButton(LrIcons.Info, "Información", { info = true })
                        val before = remember(item.id) { beforeFile(context, item.name) }
                        if (!item.isVideo && before.exists()) OrbButton(LrIcons.Sliders, "Antes y después", {
                            scope.launch {
                                val a = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(before.path) }
                                val b = loader.fit(item.uri, maxOf(a?.width ?: 0, a?.height ?: 0, 2400))
                                if (a != null && b != null) compare = a to b
                            }
                        }, active = compare != null)
                        if (item.isLive) {
                            OrbButton(LrIcons.Play, "Ver el movimiento", { scope.launch { repo.motionClip(item)?.let { playing = Uri.fromFile(it) } } })
                            OrbButton(LrIcons.Video, "Guardar el movimiento como video", { scope.launch { note = if (repo.exportMotion(item) != null) "Movimiento guardado como video" else "No se pudo guardar el movimiento" } })
                        }
                        OrbButton(LrIcons.Share, "Compartir", {
                            val send = Intent(Intent.ACTION_SEND).setType(item.mime.ifEmpty { if (item.isVideo) "video/mp4" else "image/jpeg" }).putExtra(Intent.EXTRA_STREAM, item.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            send.clipData = ClipData.newRawUri(null, item.uri)
                            context.startActivity(Intent.createChooser(send, null))
                        })
                        OrbButton(LrIcons.Trash, "Borrar", { sure = true })
                    }
                }
            }
        }
        LrSheet(info, { info = false }) { Facts(item, facts) }
    }
}

@Composable
private fun Pill(t: String, onClick: () -> Unit) = Box(Modifier.heightIn(min = 36.dp).clip(LrShapes.pill).border(1.dp, Color(0x66F1F5F8), LrShapes.pill).lrPressable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { LrText(t, style = Lr.type.label) }

@Composable
private fun Facts(m: MediaItem, f: PhotoFacts?) {
    Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (l in labels(m, f?.traits)) StatusPill(l) }
        Spacer(Modifier.height(14.dp))
        val d = f?.details
        val t = f?.traits
        Group("Archivo", buildList {
            add("Nombre" to m.name)
            add("Tamaño real" to ((t?.takeIf { it.width > 0 }?.let { "${it.width} × ${it.height}" } ?: "${m.width} × ${m.height}") + ", ${"%.1f".format(Locale("es", "AR"), m.sizeBytes / 1e6)} MB"))
            add("Carpeta" to MediaWriter.DIR)
        })
        if (d != null) Group("Cámara", listOfNotNull(d.model?.let { "Equipo" to it }, d.exposure?.let { "Tiempo" to it }, d.iso?.let { "ISO" to it }, d.aperture?.let { "Apertura" to it }, d.focal?.let { "Distancia focal" to it }))
        val h = t?.history
        if (h != null && !h.isEmpty) Group("Cómo se hizo", listOf(ShotHistory.ENGINE to "Motor", ShotHistory.MODE to "Modo", ShotHistory.STRATEGY to "Captura", ShotHistory.RESOLUTION to "Resolución", ShotHistory.PROCESSING to "Procesamiento", ShotHistory.LOOK to "Color", ShotHistory.AI to "IA").mapNotNull { (k, n) -> h[k]?.let { n to it } })
        else if (d?.processing != null) Group("Cómo se hizo", listOf("Procesamiento" to d.processing))
        if (!f?.measured.isNullOrEmpty()) Group("Medido durante el revelado", f!!.measured)
    }
}

@Composable
private fun Group(title: String, rows: List<Pair<String, String>>) {
    if (rows.isEmpty()) return
    SmallTitle(title, Modifier.padding(bottom = 4.dp))
    for ((k, v) in rows) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        LrText(k, Modifier.weight(0.36f), style = Lr.type.label, color = Lr.colors.textTertiary)
        LrText(v, Modifier.weight(0.64f), style = Lr.type.label, color = Hole.Cold)
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun Player(uri: Uri, loop: Boolean, onEnd: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView({ c ->
            VideoView(c).apply {
                setVideoURI(uri)
                setOnPreparedListener { it.isLooping = loop; start() }
                setOnCompletionListener { if (!loop) onEnd() }
                setOnErrorListener { _, _, _ -> onEnd(); true }
            }
        }, Modifier.fillMaxWidth(), onRelease = { it.stopPlayback() })
    }
}

