package dev.absolutelr.camera.compare

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIconButton
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

/** One photo picked for comparison. Metrics are filled once both photos are loaded (same size). */
class PickedPhoto(
    val uri: Uri,
    val name: String,
    val bitmap: Bitmap,
    val fullWidth: Int,
    val fullHeight: Int,
    val sizeBytes: Long,
    val colorSpace: String,
    val processing: String?,
    val iso: String?,
    val exposure: String?,
)

private suspend fun loadPhoto(context: Context, uri: Uri): PickedPhoto? = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        var name = "foto"
        var size = 0L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) { name = c.getString(0) ?: name; size = c.getLong(1) }
        }
        var fw = 0
        var fh = 0
        var cs = "desconocido"
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { d, info, _ ->
            fw = info.size.width
            fh = info.size.height
            cs = info.colorSpace?.name ?: "sRGB"
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            // both pictures are decoded into the same wide space, so neither is clipped before measuring
            d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.DISPLAY_P3))
            val maxSide = 4096
            val s = maxSide.toFloat() / maxOf(fw, fh)
            if (s < 1f) d.setTargetSize((fw * s).roundToInt(), (fh * s).roundToInt())
        }
        val exif = resolver.openInputStream(uri)?.use { ExifInterface(it) }
        val exp = exif?.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0) ?: 0.0
        PickedPhoto(
            uri, name, bmp, fw, fh, size, cs,
            processing = exif?.getAttribute(ExifInterface.TAG_USER_COMMENT)?.takeIf { it.isNotBlank() },
            iso = exif?.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY),
            exposure = if (exp > 0) dev.absolutelr.camera.gallery.shutterLabel(exp) else null,
        )
    }.getOrNull()
}

/** Both photos centre-cropped to a common aspect and scaled to the same size, then measured. */
private suspend fun measure(a: Bitmap, b: Bitmap): Pair<ImageMetrics, ImageMetrics> = withContext(Dispatchers.Default) {
    val aspect = minOf(a.width.toFloat() / a.height, b.width.toFloat() / b.height)
    fun crop(x: Bitmap): Bitmap {
        val w = minOf(x.width, (x.height * aspect).roundToInt())
        val h = minOf(x.height, (w / aspect).roundToInt())
        return Bitmap.createBitmap(x, (x.width - w) / 2, (x.height - h) / 2, w, h)
    }
    val ca = crop(a)
    val cb = crop(b)
    val w = minOf(ca.width, cb.width)
    val h = minOf(ca.height, cb.height)
    fun pixels(x: Bitmap): IntArray {
        val s = if (x.width != w || x.height != h) Bitmap.createScaledBitmap(x, w, h, true) else x
        val px = IntArray(w * h)
        s.getPixels(px, 0, w, 0, 0, w, h)
        return px
    }
    ImageMetrics.compute(pixels(ca), w, h) to ImageMetrics.compute(pixels(cb), w, h)
}

@Composable
fun CompareScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var lr by remember { mutableStateOf<PickedPhoto?>(null) }
    var other by remember { mutableStateOf<PickedPhoto?>(null) }
    var metrics by remember { mutableStateOf<Pair<ImageMetrics, ImageMetrics>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val pickLr = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { busy = true; lr = loadPhoto(context, uri).also { if (it == null) error = "No se pudo abrir la foto" }; busy = false }
    }
    val pickOther = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { busy = true; other = loadPhoto(context, uri).also { if (it == null) error = "No se pudo abrir la foto" }; busy = false }
    }
    LaunchedEffect(lr, other) {
        metrics = null
        val a = lr
        val b = other
        if (a != null && b != null) { busy = true; metrics = measure(a.bitmap, b.bitmap); busy = false }
    }
    BackHandler(onBack = onClose)

    Column(Modifier.fillMaxSize().background(Lr.colors.background).windowInsetsPadding(WindowInsets.statusBars)) {
        Row(Modifier.fillMaxWidth().padding(LrSpacing.s), verticalAlignment = Alignment.CenterVertically) {
            LrIconButton(LrIcons.ChevronLeft, "Volver", onClose, tint = Lr.colors.textPrimary)
            Column(Modifier.weight(1f)) {
                LrText("Comparar fotos", style = Lr.type.title)
                LrText("Misma escena, misma luz, mismo encuadre", style = Lr.type.caption, color = Lr.colors.textTertiary)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = LrSpacing.m), horizontalArrangement = Arrangement.spacedBy(LrSpacing.s)) {
            Slot("A · LR Camera", lr, Modifier.weight(1f)) { pickLr.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            Slot("B · Xiaomi u otra", other, Modifier.weight(1f)) { pickOther.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        val a = lr
        val b = other
        if (a != null && b != null) {
            Spacer(Modifier.height(LrSpacing.s))
            Curtain(a.bitmap, b.bitmap, Modifier.fillMaxWidth().aspectRatio(a.bitmap.width.toFloat() / a.bitmap.height))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(LrSpacing.m).windowInsetsPadding(WindowInsets.navigationBars)) {
                metrics?.let { MetricsTable(a, b, it.first, it.second) }
                    ?: LrText(if (busy) "Midiendo…" else "", color = Lr.colors.textTertiary)
            }
        } else {
            Box(Modifier.fillMaxWidth().weight(1f).padding(LrSpacing.xl), contentAlignment = Alignment.Center) {
                LrText(
                    error ?: if (busy) "Abriendo…" else
                        "Elegí una foto de LR Camera (A) y la misma escena tomada con Xiaomi Camera (B). " +
                        "Vas a poder compararlas con una cortina, ampliar al 100 % y ver mediciones objetivas.",
                    color = Lr.colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun Slot(title: String, photo: PickedPhoto?, modifier: Modifier, onPick: () -> Unit) {
    Column(
        modifier
            .clip(LrShapes.medium)
            .background(Lr.colors.surface)
            .border(1.dp, if (photo != null) Lr.colors.accent.copy(alpha = 0.5f) else Lr.colors.outline, LrShapes.medium)
            .lrPressable(role = Role.Button, onClick = onPick)
            .padding(LrSpacing.m),
    ) {
        LrText(title, style = Lr.type.label, color = Lr.colors.accent)
        LrText(photo?.name ?: "Elegir foto", style = Lr.type.caption, color = Lr.colors.textSecondary, maxLines = 1)
        photo?.let {
            LrText(String.format(Locale.ROOT, "%d×%d · %.1f MP", it.fullWidth, it.fullHeight, it.fullWidth * it.fullHeight / 1e6), style = Lr.type.caption, color = Lr.colors.textTertiary)
        }
    }
}

/** A on the left of the divider, B on the right; pinch, pan and double tap (100 %) move both together. */
@Composable
private fun Curtain(a: Bitmap, b: Bitmap, modifier: Modifier) {
    var divider by remember { mutableFloatStateOf(0.5f) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val imgA = remember(a) { a.asImageBitmap() }
    val imgB = remember(b) { b.asImageBitmap() }
    val transform = Modifier.fillMaxSize().graphicsLayer {
        scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
    }
    Box(
        modifier
            .background(Color.Black)
            .onSizeChanged { box = it }
            .clip(LrShapes.small)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    // 100 %: one image pixel per screen pixel
                    val full = a.width.toFloat() / box.width.coerceAtLeast(1)
                    if (scale > 1.05f) { scale = 1f; offset = Offset.Zero } else scale = full.coerceAtLeast(2f)
                })
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 12f)
                    val maxX = box.width * (scale - 1) / 2
                    val maxY = box.height * (scale - 1) / 2
                    offset = Offset((offset.x + pan.x).coerceIn(-maxX, maxX), (offset.y + pan.y).coerceIn(-maxY, maxY))
                }
            },
    ) {
        Image(imgA, "Foto A", transform, contentScale = ContentScale.Fit)
        Box(Modifier.fillMaxSize().drawWithContent { clipRect(left = size.width * divider) { this@drawWithContent.drawContent() } }) {
            Image(imgB, "Foto B", transform, contentScale = ContentScale.Fit)
        }
        val px = with(LocalDensity.current) { (box.width * divider).toDp() }
        Box(
            Modifier
                .fillMaxHeight()
                .width(36.dp)
                .offset(x = px - 18.dp)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { ch, dx ->
                        ch.consume()
                        divider = (divider + dx / box.width.coerceAtLeast(1)).coerceIn(0.02f, 0.98f)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.fillMaxHeight().width(2.dp).background(Color.White))
            Box(Modifier.size(28.dp).clip(LrShapes.pill).background(Color.White), contentAlignment = Alignment.Center) {
                LrText("⇆", color = Color.Black, style = Lr.type.label)
            }
        }
        LrText("A", style = Lr.type.label, modifier = Modifier.align(Alignment.TopStart).padding(LrSpacing.s).clip(LrShapes.pill).background(Color(0xAA000000)).padding(horizontal = 8.dp, vertical = 2.dp))
        LrText("B", style = Lr.type.label, modifier = Modifier.align(Alignment.TopEnd).padding(LrSpacing.s).clip(LrShapes.pill).background(Color(0xAA000000)).padding(horizontal = 8.dp, vertical = 2.dp))
        if (scale > 1.01f) {
            LrText(String.format(Locale.ROOT, "%.1f×", scale), style = Lr.type.caption, modifier = Modifier.align(Alignment.BottomCenter).padding(LrSpacing.s).offset { IntOffset(0, 0) })
        }
    }
}

@Composable
private fun MetricsTable(pa: PickedPhoto, pb: PickedPhoto, a: ImageMetrics, b: ImageMetrics) {
    @Composable
    fun row(label: String, va: String, vb: String, hint: String? = null) {
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1.4f)) {
                LrText(label, style = Lr.type.body)
                hint?.let { LrText(it, style = Lr.type.caption, color = Lr.colors.textTertiary) }
            }
            LrText(va, style = Lr.type.numeric, modifier = Modifier.weight(1f))
            LrText(vb, style = Lr.type.numeric, modifier = Modifier.weight(1f))
        }
    }
    fun f(v: Float, d: Int = 1) = String.format(Locale.ROOT, "%.${d}f", v)
    Row(Modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(1.4f))
        LrText("A · LR", style = Lr.type.label, color = Lr.colors.accent, modifier = Modifier.weight(1f))
        LrText("B", style = Lr.type.label, color = Lr.colors.accent, modifier = Modifier.weight(1f))
    }
    row("Resolución del archivo", String.format(Locale.ROOT, "%.1f MP", pa.fullWidth * pa.fullHeight / 1e6), String.format(Locale.ROOT, "%.1f MP", pb.fullWidth * pb.fullHeight / 1e6))
    row("Tamaño", "${pa.sizeBytes / 1024 / 1024} MB", "${pb.sizeBytes / 1024 / 1024} MB")
    row("Espacio de color", pa.colorSpace.take(14), pb.colorSpace.take(14))
    row("ISO · obturación", "${pa.iso ?: "–"} · ${pa.exposure ?: "–"}", "${pb.iso ?: "–"} · ${pb.exposure ?: "–"}")
    LrText(String.format(Locale.ROOT, "Medido a la misma escala: %d×%d", a.width, a.height), style = Lr.type.caption, color = Lr.colors.textTertiary, modifier = Modifier.padding(top = LrSpacing.s))
    row("Detalle", f(a.detail), f(b.detail), "energía de bordes en zonas con textura")
    row("Ruido en zonas lisas", f(a.noise, 2), f(b.noise, 2), "σ sobre 255 · menor es más limpio")
    row("Croma media", f(a.chroma, 2), f(b.chroma, 2), "Oklab · cuánto color tiene la foto")
    row("Colorido", f(a.colorfulness), f(b.colorfulness), "Hasler–Süsstrunk")
    row("Luminosidad media", f(a.lightness), f(b.lightness), "Oklab L ×100")
    row("Luces quemadas", f(a.clippedHighlightsPct, 2) + " %", f(b.clippedHighlightsPct, 2) + " %", "algún canal ≥ 250")
    row("Sombras empastadas", f(a.crushedShadowsPct, 2) + " %", f(b.crushedShadowsPct, 2) + " %", "luma ≤ 5")
    row("Rango tonal (1–99 %)", "${a.p1}–${a.p99}", "${b.p1}–${b.p99}")
    pa.processing?.let { LrText("A: $it", style = Lr.type.caption, color = Lr.colors.textTertiary, modifier = Modifier.padding(top = LrSpacing.s)) }
    Spacer(Modifier.height(LrSpacing.s))
    LrText(
        "Más detalle no siempre es mejor: también sube con ruido o enfoque exagerado; por eso se mide el ruido aparte. " +
            "Para decidir, mirá la cortina al 100 % en texturas finas, cielo y piel.",
        style = Lr.type.caption,
        color = Lr.colors.textTertiary,
    )
}
