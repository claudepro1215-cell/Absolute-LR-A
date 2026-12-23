package dev.absolutelr.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageFormat
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.hardware.camera2.CameraMetadata
import android.net.Uri
import android.util.Range
import android.util.Size
import android.util.SizeF
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import dev.absolutelr.camera.capture.EngineState
import dev.absolutelr.camera.capture.FocusState
import dev.absolutelr.camera.capture.Lens
import dev.absolutelr.camera.capture.RawStream
import dev.absolutelr.camera.capture.StreamPlan
import dev.absolutelr.camera.gallery.Curtain
import dev.absolutelr.camera.gallery.GalleryView
import dev.absolutelr.camera.gallery.MediaItem
import dev.absolutelr.camera.gallery.MediaRepository
import dev.absolutelr.camera.gallery.PhotoDetails
import dev.absolutelr.camera.gallery.PhotoFacts
import dev.absolutelr.camera.gallery.PhotoLoader
import dev.absolutelr.camera.preview.PreviewMeter
import dev.absolutelr.camera.process.JobPhase
import dev.absolutelr.camera.process.JobView
import dev.absolutelr.camera.store.CameraSettings
import dev.absolutelr.camera.store.HistoryStore
import dev.absolutelr.camera.ui.Assist
import dev.absolutelr.camera.ui.CameraActions
import dev.absolutelr.camera.ui.CameraChrome
import dev.absolutelr.camera.ui.DiagnosticsScreen
import dev.absolutelr.camera.ui.Hole
import dev.absolutelr.camera.ui.HoleTheme
import dev.absolutelr.camera.ui.IntroFrame
import dev.absolutelr.camera.ui.ProgressHole
import dev.absolutelr.camera.ui.Section
import dev.absolutelr.camera.ui.SettingsScreen
import dev.absolutelr.camera.ui.Shutter
import dev.absolutelr.camera.ui.ShutterLook
import dev.absolutelr.camera.ui.TaskScreen
import dev.absolutelr.camera.ui.diagnostics
import dev.absolutelr.camera.ui.proExample
import org.junit.Rule
import org.junit.Test

/**
 * Draws the real screens of LR Camera for visual review (-Psnapshots :apps:camera:recordPaparazziDebug).
 * The picture in the viewfinder is a DRAWING and every reading is an example: nothing here was captured or measured.
 */
class CameraScreensTest {
    // same size in dp as the Xiaomi 12T Pro (443 × 986)
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6.copy(screenWidth = 1164, screenHeight = 2588, nightMode = NightMode.NIGHT, softButtons = false),
        theme = "android:Theme.Material.NoActionBar",
        maxPercentDifference = 100.0,
    )

    /** Hills at sunset, drawn with polygons. */
    private fun scene(w: Int, h: Int, night: Boolean = false, flat: Boolean = false): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val sky = if (night) intArrayOf(0xFF0A1224.toInt(), 0xFF1B2A46.toInt(), 0xFF3A3F55.toInt()) else if (flat) intArrayOf(0xFF7C8896.toInt(), 0xFFA7A9A8.toInt(), 0xFFBDB3A4.toInt()) else intArrayOf(0xFF3F78B5.toInt(), 0xFF9DBBD0.toInt(), 0xFFF3C795.toInt())
        p.shader = LinearGradient(0f, 0f, 0f, h * 0.62f, sky, null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        val layers = if (night) listOf(0xFF1C2536, 0xFF151C2A, 0xFF0F141E, 0xFF0A0D14) else if (flat) listOf(0xFF8A8D92, 0xFF75756F, 0xFF66675A, 0xFF55564A) else listOf(0xFF7D93AC, 0xFF57708A, 0xFF46603F, 0xFF2D4428)
        val r = java.util.Random(7)
        layers.forEachIndexed { i, col ->
            val base = h * (0.50f + 0.13f * i)
            val path = Path().apply { moveTo(0f, h.toFloat()); lineTo(0f, base) }
            var x = 0f
            while (x < w) { x += w * (0.05f + r.nextFloat() * 0.07f); path.lineTo(x, base - h * (0.13f - 0.028f * i) * r.nextFloat()) }
            path.lineTo(w.toFloat(), h.toFloat()); path.close()
            p.color = col.toInt(); c.drawPath(path, p)
        }
        p.color = if (night) 0xFFE8E0B8.toInt() else if (flat) 0xFFCFC7B4.toInt() else 0xFFFFE9C4.toInt()
        c.drawCircle(w * 0.70f, h * 0.30f, w * 0.045f, p)
        return b
    }

    private val day by lazy { scene(900, 1200) }
    private val night by lazy { scene(900, 1200, night = true) }

    private fun lens(id: String, focal: Int, raw: Boolean = true) = Lens(
        id = id, facing = CameraMetadata.LENS_FACING_BACK, orientation = 90, level = 1, capabilities = setOf(1, 2, 3), activeArray = Rect(0, 0, 4080, 3072), pixelArray = Size(4080, 3072), physicalSize = SizeF(9.8f, 7.4f),
        focalMm = 5.6f, aperture = 1.7f, zoom = 1f..10f, minFocusDiopters = 10f, afModes = setOf(1, 4), afRegions = 1, aeRegions = 1, fpsRanges = listOf(Range(30, 30), Range(60, 60)), fpsIsSessionKey = false, evRange = -18..18, evStep = 1 / 6f,
        isoRange = 50..6400, exposureRange = 50_000L..30_000_000_000L, stabilized = true, flash = true, faceMode = 0, shadingMap = true, realtimeClock = true, viewfinder = Size(1440, 1080), liveSize = Size(1440, 1080), jpegSize = Size(4080, 3072),
        raws = if (raw) listOf(RawStream(ImageFormat.RAW10, Size(4080, 3072), 10, 33_333_333, 0)) else emptyList(), cfa = 0, black = floatArrayOf(64f, 64f, 64f, 64f), white = 1023, forwardMatrix = null, calibration = null, ultraHighResolution = false, physicalIds = emptySet(),
    ).also { require(focal > 0) }

    private val main = lens("0", 24)
    private val engine = EngineState(open = true, lens = main, plan = StreamPlan.RAW_LIVE, raw = main.raws.first(), ringOn = true, ringReady = 6, zoom = 1f, iso = 100, exposureNs = 4_000_000, focusDiopters = 0.4f)
    private val base = CameraUi(ready = true, engine = engine, wide = lens("2", 15))

    @Composable
    private fun Frame(content: @Composable () -> Unit) = CompositionLocalProvider(LocalInspectionMode provides true) { HoleTheme { Box(Modifier.fillMaxSize().background(Hole.Void)) { content() } } }

    @Composable
    private fun Screen(ui: CameraUi, set: CameraSettings = CameraSettings(), jobs: List<JobView> = emptyList(), progress: Float? = null, picture: Bitmap = day, assist: Assist? = null, quick: Boolean = false, roll: Float? = 1.4f, turn: Float = 0f) = Frame {
        CameraChrome(ui, set, jobs, { progress }, day.asImageBitmap(), CameraActions(), turn, { roll }, assist, startQuick = quick) { Image(picture.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }

    @Test fun camera_photo() = paparazzi.snapshot("1_foto") { Screen(base) }
    @Test fun camera_focus() = paparazzi.snapshot("2_foco") { Screen(base.copy(focus = FocusMark(0.36f, 0.58f, 1, true), evStops = 0.7f, engine = engine.copy(focus = FocusState.LOCKED)), CameraSettings(grid = true), roll = 0.1f) }
    @Test fun camera_developing() = paparazzi.snapshot("3_revelando") { Screen(base.copy(notice = Notice("Terminando de revelar una foto que quedó pendiente", 1)), jobs = listOf(JobView("a", "Foto", JobPhase.DEVELOPING, day), JobView("b", "Foto", JobPhase.WAITING)), progress = 0.62f) }
    @Test fun camera_night() = paparazzi.snapshot("4_noche") { Screen(base.copy(situation = dev.absolutelr.camera.capture.Situation.NIGHT, holdS = 2.4f), picture = night) }
    @Test fun camera_night_shooting() = paparazzi.snapshot("4b_noche_disparo") { Screen(base.copy(situation = dev.absolutelr.camera.capture.Situation.NIGHT, holdS = 2.4f, shooting = true, exposureMs = 2400), picture = night) }
    @Test fun camera_pro() = paparazzi.snapshot("5_pro") { val px = IntArray(day.width * day.height).also { day.getPixels(it, 0, day.width, 0, 0, day.width, day.height) }; Screen(base.copy(mode = LrMode.PRO, pro = proExample), assist = Assist(PreviewMeter.histogram(px), null)) }
    @Test fun camera_quick() = paparazzi.snapshot("6_panel_rapido") { Screen(base, quick = true) }
    @Test fun camera_200() = paparazzi.snapshot("8_200mp") { val x = dev.absolutelr.camera.diag.HighRes("0", 16320, 12240, ImageFormat.JPEG, true, 0, emptyList(), "ejemplo"); Screen(base.copy(mode = LrMode.MP200, native200 = x, modes = LrMode.available(true, false, true))) }
    @Test fun camera_live() = paparazzi.snapshot("9_live") { Screen(base.copy(live = true), CameraSettings(live = true, timerSeconds = 3)) }
    @Test fun camera_wide_aspect() = paparazzi.snapshot("10_16_9") { Screen(base, CameraSettings(aspect = dev.absolutelr.camera.store.PhotoAspect.R16_9), turn = 90f, roll = 3f) }
    @Test fun camera_switching() = paparazzi.snapshot("11_cambio") { Screen(base.copy(ready = false, frozen = day)) }

    @Test fun intro() {
        listOf(0.16f to 0f, 0.36f to 0f, 0.62f to 0f, 1f to 0f, 1f to 0.5f).forEachIndexed { i, (t, o) -> paparazzi.snapshot("20_inicio_$i") { Frame { IntroFrame({ t }, { o }, { null }) } } }
    }

    @Test fun shutters() = paparazzi.snapshot("21_disparadores") {
        Frame {
            Column(Modifier.padding(24.dp)) {
                for (row in ShutterLook.entries.chunked(2)) Row { for (l in row) Shutter(l, true, 0, 0, null, {}, {}, Modifier.padding(14.dp), size = 120.dp) }
                Row { ProgressHole({ 0.4f }, Modifier.padding(14.dp), 140.dp); ProgressHole({ 0.75f }, Modifier.padding(14.dp), 140.dp) }
            }
        }
    }

    @Test fun settings() = paparazzi.snapshot("30_ajustes") { Frame { SettingsScreen(CameraSettings(), base, {}, {}, {}, {}, {}, null, {}) } }
    @Test fun settings_sections() {
        for (s in Section.entries) if (s != Section.DIAGNOSTICS) paparazzi.snapshot("31_ajustes_${s.name.lowercase()}") { Frame { SettingsScreen(CameraSettings(saturation = 0.2f), base, {}, {}, {}, {}, {}, {}, {}, start = s) } }
    }

    @Test fun diagnostics_screen() = paparazzi.snapshot("40_diagnostico") {
        Frame { DiagnosticsScreen(diagnostics(base, null, null, listOf(main), 0, 0, emptyList(), true, null), 0, false, {}, {}, {}, {}, {}, {}, {}) }
    }
    @Test fun explorer() = paparazzi.snapshot("41_explorador") { Frame { TaskScreen("Explorador del sensor", "Lee todo lo que las cámaras publican y prueba cada resolución alta con una captura real.", false, "", null, "Empezar", {}, {}, {}, "Prueba profunda" to "También prueba los tipos de sesión del fabricante", false) } }

    private fun photos() = List(14) { i ->
        MediaItem(i + 1L, Uri.EMPTY, isVideo = i == 5, name = if (i == 2) "LR_20261220_150405_123MP.jpg" else if (i == 8) "LR_20261220_150405_123_RAW.dng" else "LR_20261220_15040${i % 10}_123.jpg", dateMs = 1_766_260_000_000 - i * 3_600_000L, width = 4080, height = 3072,
            sizeBytes = 8_400_000, durationMs = if (i == 5) 23_000 else 0, mime = if (i == 8) "image/x-adobe-dng" else if (i == 5) "video/mp4" else "image/jpeg")
    }
    private fun loader() = PhotoLoader(paparazzi.context).apply { photos().forEach { m -> keep(m.id, if (m.id % 4 == 0L) night else day) } }

    @Test fun gallery() = paparazzi.snapshot("50_galeria") {
        Frame { GalleryView(photos(), null, {}, loader(), listOf(JobView("a", "Foto", JobPhase.DEVELOPING, day)), { 0.45f }, MediaRepository(paparazzi.context), HistoryStore(paparazzi.context), {}, {}, {}) }
    }
    @Test fun gallery_photo() = paparazzi.snapshot("51_foto_abierta") {
        Frame { GalleryView(photos(), 1L, {}, loader(), emptyList(), { null }, MediaRepository(paparazzi.context), HistoryStore(paparazzi.context), {}, {}, {}, example = PhotoFacts(null, null, emptyList())) }
    }
    @Test fun gallery_info() = paparazzi.snapshot("52_informacion") {
        val facts = PhotoFacts(null, PhotoDetails("22081212UG", "100", "1/250 s", "f/1.7", "24 mm", "LR Fusion 2"), listOf("Cuadros" to "8", "Tiempo" to "ejemplo"))
        Frame { GalleryView(photos(), 1L, {}, loader(), emptyList(), { null }, MediaRepository(paparazzi.context), HistoryStore(paparazzi.context), {}, {}, {}, startInfo = true, example = facts) }
    }
    @Test fun curtain() = paparazzi.snapshot("53_antes_despues") { Frame { Curtain(scene(900, 1200, flat = true), day, "Un cuadro solo" to "LR Fusion") } }
}
