package dev.absolutelr.camera.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.camera.BuildConfig
import dev.absolutelr.camera.CameraActivity
import dev.absolutelr.camera.CameraController
import dev.absolutelr.camera.LrMode
import dev.absolutelr.camera.ai.NeuralEngine
import dev.absolutelr.camera.capture.Lens
import dev.absolutelr.camera.compare.CompareScreen
import dev.absolutelr.camera.diag.Bench
import dev.absolutelr.camera.diag.Duel
import dev.absolutelr.camera.diag.Health
import dev.absolutelr.camera.diag.UiClock
import dev.absolutelr.camera.gallery.GalleryScreen
import dev.absolutelr.camera.gallery.MediaRepository
import dev.absolutelr.camera.phone.PhoneCamera
import dev.absolutelr.camera.preview.PreviewMeter
import dev.absolutelr.camera.store.CameraSettings
import dev.absolutelr.design.AbsoluteMark
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Page { CAMERA, GALLERY, COMPARE, SETTINGS, DIAGNOSTICS, EXPLORER, BENCH, DUEL }

@Composable
fun CameraApp(activity: CameraActivity) {
    fun has(p: String) = ContextCompat.checkSelfPermission(activity, p) == PackageManager.PERMISSION_GRANTED
    var camera by remember { mutableStateOf(has(Manifest.permission.CAMERA)) }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> camera = r[Manifest.permission.CAMERA] == true || has(Manifest.permission.CAMERA); asked = true; if (camera) activity.controller.show() }
    val all = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    LaunchedEffect(Unit) { if (!camera) ask.launch(all) }
    if (!camera) { Permission(asked) { ask.launch(all) }; return }
    Main(activity, activity.controller)
}

@Composable
private fun Main(activity: CameraActivity, c: CameraController) {
    val scope = rememberCoroutineScope()
    val ui by c.ui.collectAsStateWithLifecycle()
    val set by c.settings.settings.collectAsStateWithLifecycle()
    val jobs by c.queue.jobs.collectAsStateWithLifecycle()
    val saved by c.lastSaved.collectAsStateWithLifecycle()
    val repo = remember { MediaRepository(activity.applicationContext) }
    var page by remember { mutableStateOf(Page.CAMERA) }
    /** Where the sensor explorer was opened from: it can be reached from three places, and Back returns to the same one. */
    var before by remember { mutableStateOf(Page.CAMERA) }
    val explore = remember { { before = page; page = Page.EXPLORER } }
    var intro by remember { mutableStateOf(!c.settings.introSeen || c.settings.current.introEveryTime) }
    val shutterAt = remember { arrayOfNulls<Offset>(1) }
    val turn by activity.lean.collectAsStateWithLifecycle()
    val progress: () -> Float? = remember { { c.queue.progress() } }

    // the camera streams only while its screen is visible
    LaunchedEffect(page) { activity.covered = page != Page.CAMERA; if (page == Page.CAMERA) c.show() else c.cover() }
    LaunchedEffect(Unit) { activity.shutterKeys.collect { at -> if (page == Page.CAMERA) c.shutter(at) } }

    val thumb by produceState<ImageBitmap?>(null, saved) {
        val uri = saved ?: withContext(Dispatchers.IO) { runCatching { repo.load().firstOrNull()?.uri }.getOrNull() } ?: return@produceState
        value = withContext(Dispatchers.IO) { runCatching { activity.contentResolver.loadThumbnail(uri, Size(192, 192), null).asImageBitmap() }.getOrNull() } ?: value
    }
    val assist by produceState<Assist?>(null, page, set.histogram, set.zebra, set.peaking, ui.mode, ui.ready) {
        val pro = ui.mode == LrMode.PRO
        if (page != Page.CAMERA || !ui.mode.own || !ui.ready || !(set.histogram || set.zebra || set.peaking || pro)) { value = null; return@produceState }
        val b = Bitmap.createBitmap(180, 240, Bitmap.Config.ARGB_8888)
        val px = IntArray(180 * 240)
        var phase = 0
        while (isActive) {
            if (c.viewfinder.copy(b)) value = withContext(Dispatchers.Default) {
                b.getPixels(px, 0, 180, 0, 0, 180, 240)
                val h = if (set.histogram || pro) PreviewMeter.histogram(px) else null
                val o = if (set.zebra || set.peaking) IntArray(px.size).also { PreviewMeter.assist(px, 180, 240, set.zebra, set.peaking, phase++, it) } else null
                Assist(h, o?.let { Bitmap.createBitmap(it, 180, 240, Bitmap.Config.ARGB_8888).asImageBitmap() })
            }
            delay(110)
        }
    }
    val actions = remember {
        CameraActions(
            shutter = c::shutter, mode = c::setMode, flash = c::cycleFlash, zoomTo = c::zoomTo, zoomBy = c::zoomBy, focus = c::focusAt, clearFocus = c::clearFocus, ev = c::setEv, flip = c::switchCamera,
            gallery = { page = Page.GALLERY }, settings = { page = Page.SETTINGS }, change = c.settings::update, pro = c::updatePro, explore = explore,
            phoneCamera = if (PhoneCamera.available(activity)) ({ if (!PhoneCamera.open(activity)) c.say("No se pudo abrir ${PhoneCamera.brand} Camera", true) }) else null,
            pauseVideo = c::pauseVideo, reopen = c::settingsNeedReopen, clearNotice = c::clearNotice, shutterAt = { shutterAt[0] = it },
        )
    }

    val subject = c.subject.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(Hole.Void)) {
        CameraChrome(ui, set, jobs, progress, thumb, actions, turn, { activity.roll }, assist, subject = { subject.value?.let { (u, v) -> Offset(u, v) } }) {
            Box(Modifier.fillMaxSize()) {
                AndroidView({ detach(c.viewfinder) }, Modifier.fillMaxSize(), update = { it.visibility = if (!ui.onCameraX) View.VISIBLE else View.GONE })
                if (ui.onCameraX) AndroidView({ detach(c.cameraXView) }, Modifier.fillMaxSize())
            }
        }
        Layer(page == Page.GALLERY || page == Page.COMPARE) {
            GalleryScreen(repo, c.queue.history, jobs, progress, saved, openNewest = true, onCompare = { page = Page.COMPARE }) { page = Page.CAMERA }
        }
        Layer(page == Page.COMPARE) { Box(Modifier.fillMaxSize().background(Hole.Void)) { CompareScreen { page = Page.GALLERY } } }
        Layer(page == Page.SETTINGS) {
            var measuring by remember { mutableStateOf(false) }
            var neural by remember { mutableStateOf(NeuralEngine.stored(activity)) }
            SettingsScreen(
                set, ui, neural, measuring, c.settings::update, c::settingsNeedReopen, onMeasureAi = { measuring = true; scope.launch { neural = withContext(Dispatchers.Default) { NeuralEngine.measure(activity) }; measuring = false } },
                onIntro = { page = Page.CAMERA; intro = true }, onDiagnostics = { page = Page.DIAGNOSTICS }, onExplore = explore, onBack = { page = Page.CAMERA },
            )
        }
        Layer(page == Page.DIAGNOSTICS) { Diagnostics(activity, c, explore, { page = Page.BENCH }, { page = Page.DUEL }, { page = Page.SETTINGS }) }
        Layer(page == Page.EXPLORER) {
            var running by remember { mutableStateOf(false) }
            var line by remember { mutableStateOf("") }
            var deep by remember { mutableStateOf(false) }
            var text by remember { mutableStateOf(c.explorer.lastReport) }
            TaskScreen(
                "Explorador del sensor",
                "Lee todo lo que las cámaras publican, prueba cada resolución alta con una captura real y revisa el espectro de la imagen para saber si es auténtica o una ampliación. Apuntá a una escena con detalle y buena luz, y dejá el teléfono quieto. No cambia nada del sistema.",
                running, line, text, "Empezar", onStart = { running = true; scope.launch { text = runCatching { c.explore(deep) { l -> line = l }.text }.getOrElse { "La exploración se interrumpió: ${it.message}" }; running = false } },
                onShare = { text?.let { share(activity, it) } }, onBack = { page = before }, option = "Prueba profunda" to "También prueba los tipos de sesión del fabricante. El servicio de cámara puede reiniciarse solo durante unos segundos", optionOn = deep, onOption = { deep = it },
            )
        }
        Layer(page == Page.BENCH) {
            var running by remember { mutableStateOf(false) }
            var line by remember { mutableStateOf("") }
            var text by remember { mutableStateOf(Bench.last(activity)) }
            var long by remember { mutableStateOf(false) }
            TaskScreen(
                "Banco de pruebas", "Mide en este teléfono el inicio, el visor, el enfoque, el disparo, el video, el revelado y la IA. Tarda cerca de dos minutos y no guarda fotos ni videos. Apuntá a una escena con detalle.",
                running, line, text, "Empezar",
                onStart = { running = true; scope.launch { c.show(); delay(1500); text = runCatching { Bench(activity, c).run(long) { l -> line = l } }.getOrElse { "La medición se interrumpió: ${it.message}" }; c.cover(); running = false } },
                onShare = { text?.let { share(activity, it) } }, onBack = { page = Page.DIAGNOSTICS },
                option = "Prueba de resistencia" to "Suma 20 fotos seguidas para saber cuánto tarda la última, cuánto se calienta y cuánta batería gasta. Con el cargador desconectado; unos minutos más", optionOn = long, onOption = { long = it },
            )
        }
        Layer(page == Page.DUEL) {
            var running by remember { mutableStateOf(false) }
            var line by remember { mutableStateOf("") }
            var text by remember { mutableStateOf(Duel.last(activity)) }
            TaskScreen(
                "Comparar motores", "Saca la misma escena con LR Fusion y con el procesamiento de ${PhoneCamera.brand}, por cada camino que el teléfono les abre a otras apps. Guarda las fotos en la galería y las mide. Apoyá el teléfono, apuntá a algo con detalle y no lo muevas: tarda cerca de un minuto.",
                running, line, text, "Empezar",
                onStart = { running = true; scope.launch { c.show(); delay(1200); text = runCatching { Duel(activity, c).run { l -> line = l } }.getOrElse { runCatching { c.endTrial() }; "La comparación se interrumpió: ${it.message}" }; c.cover(); running = false } },
                onShare = { text?.let { share(activity, it) } }, onBack = { page = Page.DIAGNOSTICS },
            )
        }
        if (intro) Intro({ shutterAt[0] }, { intro = false; c.settings.introSeen = true })
    }
}

/** A page that opens over the camera, growing from the ring. */
@Composable
private fun Layer(visible: Boolean, content: @Composable () -> Unit) = AnimatedVisibility(
    visible, enter = fadeIn(tween(170)) + scaleIn(spring(0.88f, 420f), initialScale = 0.95f), exit = fadeOut(tween(150)) + scaleOut(tween(170), targetScale = 0.97f),
) { Box(Modifier.fillMaxSize().background(Hole.Void)) { content() } }

private fun <V : View> detach(v: V): V { (v.parent as? ViewGroup)?.removeView(v); return v }

@Composable
private fun Diagnostics(activity: CameraActivity, c: CameraController, onExplore: () -> Unit, onBench: () -> Unit, onDuel: () -> Unit, onBack: () -> Unit) {
    val ui by c.ui.collectAsStateWithLifecycle()
    val jobs by c.queue.jobs.collectAsStateWithLifecycle()
    val clock = remember { UiClock() }
    val meter = remember { Health(activity.applicationContext) }
    var health by remember { mutableStateOf<Health.Now?>(null) }
    var frames by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var failed by remember { mutableStateOf(0) }
    val lenses by produceState(emptyList<Lens>()) { value = withContext(Dispatchers.Default) { Lens.all(activity) } }
    DisposableEffect(Unit) { clock.start(); onDispose { clock.stop() } }
    LaunchedEffect(Unit) { while (isActive) { health = withContext(Dispatchers.Default) { meter.read(true) }; failed = withContext(Dispatchers.IO) { c.queue.failed() }; frames = clock.report(); delay(1200) } }
    val groups = diagnostics(ui, health, frames, lenses, NeuralEngine.stored(activity), jobs.size, failed, c.engine.planLog, c.engine.motion.available, c.engine.focusMs.median, c.videoLog)
    val set by c.settings.settings.collectAsStateWithLifecycle()
    DiagnosticsScreen(
        groups, failed, set.rawSample, { on -> c.settings.update { it.copy(rawSample = on) } }, onExplore, onBench,
        onShare = { share(activity, report(groups, "LR Camera ${BuildConfig.VERSION_NAME} · Diagnóstico\n${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} (${android.os.Build.DEVICE}) · Android ${android.os.Build.VERSION.RELEASE}") + listOfNotNull(dev.absolutelr.camera.phone.BarLog.read(activity)?.let { "LR sobre la cámara del teléfono\n$it" }, Bench.last(activity), Duel.last(activity), c.explorer.lastReport).joinToString("") { "\n\n$it" }) },
        onRetry = { c.queue.retryFailed() }, onDiscard = { c.queue.discardFailed() }, onBack = onBack, onDuel = onDuel,
    )
}

/** Sends a text report. It is also copied: some apps cut long texts. */
private fun share(activity: CameraActivity, text: String) {
    runCatching { activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("LR Camera", text)) }
    val dir = java.io.File(activity.cacheDir, "reports").apply { mkdirs() }
    val file = java.io.File(dir, "LR_Camera_informe.txt").apply { writeText(text) }
    val uri: Uri = androidx.core.content.FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, "Informe de LR Camera").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    activity.startActivity(Intent.createChooser(send, null))
}

@Composable
private fun Permission(asked: Boolean, onAsk: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Hole.Void).padding(28.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AbsoluteMark(Modifier.size(150.dp))
            Spacer(Modifier.height(18.dp))
            LrText("LR Camera necesita la cámara", style = Lr.type.title, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            LrText("El micrófono es para el sonido de los videos. Las fotos se guardan en DCIM/LR Camera y nunca salen del teléfono: la app no tiene permiso de internet.", color = Lr.colors.textSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(22.dp))
            LrButton(if (asked) "Volver a intentar" else "Permitir", onAsk, style = LrButtonStyle.Primary)
            if (asked) { Spacer(Modifier.height(10.dp)); LrText("Si Android ya no pregunta, activalo en Ajustes › Apps › LR Camera › Permisos.", style = Lr.type.caption, color = Lr.colors.textTertiary, textAlign = TextAlign.Center) }
        }
    }
}

/** Example values used by the screens drawn on the build server. */
internal val previewSettings = CameraSettings()
