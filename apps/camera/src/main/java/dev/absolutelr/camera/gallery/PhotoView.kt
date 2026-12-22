package dev.absolutelr.camera.gallery

import android.graphics.Bitmap
import android.graphics.Rect as PxRect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.absolutelr.camera.ui.Hole
import dev.absolutelr.camera.ui.StatusPill
import dev.absolutelr.camera.ui.photonRing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Zoom and position of a photo on screen. scale 1 = the whole photo fits. */
@Stable
class PhotoPose {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    /** Counts finished movements: the 100 % layer is read again after each one. */
    var settled by mutableIntStateOf(0)
    val zoomed: Boolean get() = scale > 1.01f
    fun reset() { scale = 1f; offset = Offset.Zero; settled++ }
}

private fun fit(w: Float, h: Float, box: Size): Size { val k = min(box.width / w, box.height / h); return Size(w * k, h * k) }
private fun limit(o: Offset, fitted: Size, scale: Float, box: Size): Offset {
    val mx = max(0f, (fitted.width * scale - box.width) / 2)
    val my = max(0f, (fitted.height * scale - box.height) / 2)
    return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
}

/**
 * A photo with fluid zoom up to several times its real pixels. The picture that fits the screen moves with the fingers;
 * when they stop, the visible part is read from the file at 100 %, so 12 and 200 MP cost the same memory.
 */
@Composable
fun PhotoView(item: MediaItem, loader: PhotoLoader, pose: PhotoPose, onTap: () -> Unit, modifier: Modifier = Modifier, onHdr: (Boolean) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val box = with(LocalDensity.current) { Size(maxWidth.toPx(), maxHeight.toPx()) }
        var base by remember(item.id) { mutableStateOf<Bitmap?>(loader.cached(item.id)) }
        var regions by remember(item.id) { mutableStateOf<PhotoLoader.Regions?>(null) }
        var tile by remember(item.id) { mutableStateOf<Pair<PxRect, Bitmap>?>(null) }
        LaunchedEffect(item.id) {
            if (base == null) base = loader.thumb(item, 512)
            loader.fit(item.uri, max(box.width, box.height).roundToInt())?.let { base = it; onHdr(android.os.Build.VERSION.SDK_INT >= 34 && it.hasGainmap()) }
            if (!item.isVideo && !item.isRaw) regions = loader.regions(item.uri)
        }
        DisposableEffect(regions) { val r = regions; onDispose { r?.close() } }
        val w = (regions?.width ?: base?.width ?: 3).toFloat()
        val h = (regions?.height ?: base?.height ?: 4).toFloat()
        val fitted = fit(w, h, box)
        // 1 photo pixel = 1 screen pixel
        val real = (w / fitted.width).coerceAtLeast(1f)
        val top = (real * 3f).coerceAtLeast(4f)
        LaunchedEffect(regions, pose.settled, pose.zoomed) {
            val r = regions
            if (r == null || pose.scale < 1.35f) { tile = null; return@LaunchedEffect }
            delay(70)
            val s = pose.scale
            val left = box.width / 2 + pose.offset.x - fitted.width * s / 2
            val up = box.height / 2 + pose.offset.y - fitted.height * s / 2
            val k = w / (fitted.width * s)
            val rect = PxRect(((-left) * k).toInt().coerceIn(0, r.width - 1), ((-up) * k).toInt().coerceIn(0, r.height - 1), ((box.width - left) * k).toInt().coerceIn(1, r.width), ((box.height - up) * k).toInt().coerceIn(1, r.height))
            if (rect.width() < 2 || rect.height() < 2) return@LaunchedEffect
            var sample = 1
            while (k / (sample * 2) >= 0.95f) sample *= 2
            r.read(rect, sample)?.let { tile = rect to it }
        }
        val tap by rememberUpdatedState(onTap)
        val limits by rememberUpdatedState(Triple(fitted, top, real))
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(item.id) {
                    detectTapGestures(onTap = { tap() }, onDoubleTap = { p ->
                        val (f, _, r) = limits
                        val to = if (pose.zoomed) 1f else r.coerceIn(2.2f, 8f)
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val end = if (to == 1f) Offset.Zero else limit((p - c) * (1f - to), f, to, Size(size.width.toFloat(), size.height.toFloat()))
                        val s0 = pose.scale
                        val o0 = pose.offset
                        scope.launch { Animatable(0f).animateTo(1f, spring(0.95f, 420f)) { pose.scale = s0 + (to - s0) * value; pose.offset = o0 + (end - o0) * value }; pose.settled++ }
                    })
                }
                .pointerInput(item.id) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var mine = false
                        do {
                            val e = awaitPointerEvent()
                            val two = e.changes.count { it.pressed } >= 2
                            if (two || pose.zoomed) {
                                mine = true
                                val (f, t, _) = limits
                                val c = Offset(size.width / 2f, size.height / 2f)
                                val z = e.calculateZoom()
                                val s1 = (pose.scale * z).coerceIn(1f, t)
                                val at = e.calculateCentroid()
                                val g = if (at.isSpecified()) at - c else Offset.Zero
                                val k = s1 / pose.scale
                                pose.offset = limit(g - (g - pose.offset) * k + e.calculatePan(), f, s1, Size(size.width.toFloat(), size.height.toFloat()))
                                pose.scale = s1
                                e.changes.forEach { it.consume() }
                            }
                        } while (e.changes.any { it.pressed })
                        if (mine) pose.settled++
                    }
                },
        ) {
            val b = base ?: return@Canvas
            place(b, fitted, pose.scale, pose.offset, if (pose.zoomed) FilterQuality.Low else FilterQuality.Medium)
            tile?.let { (r, t) ->
                val s = fitted.width * pose.scale / w
                val left = size.width / 2 + pose.offset.x - fitted.width * pose.scale / 2
                val up = size.height / 2 + pose.offset.y - fitted.height * pose.scale / 2
                drawImage(t.asImageBitmap(), IntOffset.Zero, IntSize(t.width, t.height), IntOffset((left + r.left * s).roundToInt(), (up + r.top * s).roundToInt()), IntSize((r.width() * s).roundToInt(), (r.height() * s).roundToInt()),
                    filterQuality = if (s > 1.5f) FilterQuality.None else FilterQuality.Low)
            }
        }
        if (pose.zoomed) StatusPill("${(pose.scale / real * 100).roundToInt()} %", Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp))
    }
}

private fun Offset.isSpecified() = x.isFinite() && y.isFinite()

private fun DrawScope.place(b: Bitmap, fitted: Size, scale: Float, offset: Offset, q: FilterQuality) {
    val sw = fitted.width * scale
    val sh = fitted.height * scale
    drawImage(b.asImageBitmap(), IntOffset.Zero, IntSize(b.width, b.height), IntOffset((size.width / 2 + offset.x - sw / 2).roundToInt(), (size.height / 2 + offset.y - sh / 2).roundToInt()), IntSize(sw.roundToInt(), sh.roundToInt()), filterQuality = q)
}

/** Two versions of the same photo under a curtain, with shared zoom. */
@Composable
fun Curtain(before: Bitmap, after: Bitmap, labels: Pair<String, String>, modifier: Modifier = Modifier) {
    val pose = remember { PhotoPose() }
    var split by remember { mutableFloatStateOf(0.5f) }
    val still = LocalInspectionMode.current
    val open = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { open.animateTo(1f, spring(0.7f, 120f)) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val box = with(LocalDensity.current) { Size(maxWidth.toPx(), maxHeight.toPx()) }
        val fitted = fit(after.width.toFloat(), after.height.toFloat(), box)
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val d = awaitFirstDown(requireUnconsumed = false)
                        val line = size.width * split
                        val dragging = kotlin.math.abs(d.position.x - line) < 44.dp.toPx()
                        do {
                            val e = awaitPointerEvent()
                            val two = e.changes.count { it.pressed } >= 2
                            if (!two && (dragging || !pose.zoomed)) split = (split + e.calculatePan().x / size.width).coerceIn(0.02f, 0.98f)
                            else {
                                val s1 = (pose.scale * e.calculateZoom()).coerceIn(1f, 12f)
                                val c = Offset(size.width / 2f, size.height / 2f)
                                val at = e.calculateCentroid()
                                val g = if (at.isSpecified()) at - c else Offset.Zero
                                pose.offset = limit(g - (g - pose.offset) * (s1 / pose.scale) + e.calculatePan(), fitted, s1, Size(size.width.toFloat(), size.height.toFloat()))
                                pose.scale = s1
                            }
                            e.changes.forEach { it.consume() }
                        } while (e.changes.any { it.pressed })
                    }
                },
        ) {
            val x = size.width * (split * open.value)
            val q = if (pose.scale > 3f) FilterQuality.None else FilterQuality.Medium
            place(after, fitted, pose.scale, pose.offset, q)
            clipRect(right = x) { place(before, fitted, pose.scale, pose.offset, q) }
            drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
            val c = Offset(x, size.height * 0.72f)
            drawCircle(Hole.Void, 17.dp.toPx(), c)
            photonRing(c, 17.dp.toPx(), 2.6.dp.toPx(), split * 360f)
        }
        Box(Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = 96.dp)) { StatusPill(labels.first) }
        Box(Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = 96.dp)) { StatusPill(labels.second) }
    }
}
