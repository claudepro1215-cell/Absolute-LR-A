package dev.absolutelr.camera.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Round control on black: a hairline ring that lights up when it is active. */
@Composable
fun OrbButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, active: Boolean = false, size: Dp = 48.dp, rotation: Float = 0f, enabled: Boolean = true) {
    val line by animateColorAsState(if (active) Hole.Light else Color(0x29F1F5F8), label = "orb")
    Box(
        modifier.size(size).clip(LrShapes.pill).background(Color(0x990B0E13)).border(1.dp, line, LrShapes.pill).lrPressable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { LrIcon(icon, Modifier.graphicsLayer { rotationZ = rotation }, tint = if (active) Hole.Light else Hole.Cold.copy(alpha = if (enabled) 0.82f else 0.3f), size = size * 0.44f, contentDescription = description) }
}

/** Mutually exclusive options as small capsules; the chosen one wears the ring. Scrolls if they do not fit. */
@Composable
fun <T> RingChips(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((value, label) in options) {
            val on = value == selected
            val line by animateColorAsState(if (on) Hole.Light else Color(0x24F1F5F8), label = "chip")
            Box(
                Modifier.heightIn(min = 38.dp).clip(LrShapes.pill).background(if (on) Color(0x1FFFFFFF) else Color.Transparent).border(if (on) 1.5.dp else 1.dp, line, LrShapes.pill)
                    .lrPressable(role = Role.RadioButton) { onSelect(value) }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { LrText(label, style = Lr.type.label, color = if (on) Hole.Light else Lr.colors.textSecondary, maxLines = 1) }
        }
    }
}

@Composable
fun SmallTitle(text: String, modifier: Modifier = Modifier) =
    LrText(text.uppercase(), modifier, style = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.14.em), color = Lr.colors.textTertiary, maxLines = 1)

/** Small capsule over the viewfinder that says what the camera is doing. */
@Composable
fun StatusPill(text: String, modifier: Modifier = Modifier, dot: Color? = null) {
    Row(modifier.clip(LrShapes.pill).background(Color(0xB3050609)).padding(horizontal = 11.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (dot != null) { Box(Modifier.size(6.dp).clip(LrShapes.pill).background(dot)); Spacer(Modifier.width(7.dp)) }
        LrText(text, style = Lr.type.caption, color = Hole.Cold, maxLines = 1)
    }
}

/** Continuous value. The knob is a small event horizon; a double tap returns to [neutral]. */
@Composable
fun HoleSlider(value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit, modifier: Modifier = Modifier, neutral: Float? = null, onDone: () -> Unit = {}, description: String = "") {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    BoxWithConstraints(modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = description }) {
        val w = with(LocalDensity.current) { maxWidth.toPx() }
        val pad = with(LocalDensity.current) { 12.dp.toPx() }
        val span = range.endInclusive - range.start
        fun at(x: Float) = (range.start + ((x - pad) / (w - 2 * pad)).coerceIn(0f, 1f) * span)
        val pos = remember { floatArrayOf(0f) }
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(range, w) { detectTapGestures(onDoubleTap = { neutral?.let { n -> change(n); done() } }, onTap = { change(at(it.x)); done() }) }
                .draggable(rememberDraggableState { d -> pos[0] += d; change(at(pos[0])) }, Orientation.Horizontal, onDragStarted = { pos[0] = it.x }, onDragStopped = { done() }),
        ) {
            val y = size.height / 2
            val x = pad + ((value - range.start) / span).coerceIn(0f, 1f) * (w - 2 * pad)
            val zero = neutral?.let { pad + ((it - range.start) / span) * (w - 2 * pad) } ?: pad
            drawLine(Color(0x33F1F5F8), Offset(pad, y), Offset(w - pad, y), 2.dp.toPx(), StrokeCap.Round)
            drawLine(Hole.Light, Offset(zero, y), Offset(x, y), 2.dp.toPx(), StrokeCap.Round)
            if (neutral != null) drawCircle(Color(0x66F1F5F8), 2.5.dp.toPx(), Offset(zero, y))
            drawCircle(Hole.Void, 9.dp.toPx(), Offset(x, y))
            photonRing(Offset(x, y), 9.dp.toPx(), 2.6.dp.toPx(), -40f)
        }
    }
}

/**
 * Mode carousel. Labels have the same width, so the chosen one is always centred over the shutter; it can be dragged,
 * tapped, or changed by swiping on the viewfinder.
 */
@Composable
fun ModeDial(labels: List<String>, index: Int, onIndex: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val item = 86.dp
    val px = with(LocalDensity.current) { item.toPx() }
    val pos = remember { Animatable(index.toFloat()) }
    val scope = rememberCoroutineScope()
    val pick by rememberUpdatedState(onIndex)
    LaunchedEffect(index, labels.size) { pos.animateTo(index.toFloat(), spring(0.86f, 420f)) }
    Box(
        modifier.fillMaxWidth().height(46.dp).clipToBounds()
            .draggable(
                rememberDraggableState { d -> scope.launch { pos.snapTo((pos.value - d / px).coerceIn(-0.3f, labels.size - 0.7f)) } }, Orientation.Horizontal, enabled = enabled,
                onDragStopped = { v -> val to = (pos.value - v / px * 0.12f).roundToInt().coerceIn(0, labels.size - 1); if (to == index) pos.animateTo(index.toFloat(), spring(0.86f, 420f)) else pick(to) },
            ),
        contentAlignment = Alignment.TopCenter,
    ) {
        labels.forEachIndexed { i, l ->
            Box(
                Modifier.requiredWidth(item).height(34.dp).offset { IntOffset(((i - pos.value) * px).roundToInt(), 0) }
                    .graphicsLayer { val d = abs(i - pos.value); alpha = (1f - 0.56f * d.coerceAtMost(1f) - 0.10f * (d - 1f).coerceIn(0f, 2f)); val s = 1f + 0.07f * (1f - d.coerceAtMost(1f)); scaleX = s; scaleY = s }
                    .lrPressable(enabled = enabled, role = Role.Tab) { pick(i) },
                contentAlignment = Alignment.Center,
            ) { LrText(l, style = TextStyle(fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 0.09.em), color = Hole.Cold, maxLines = 1, textAlign = TextAlign.Center) }
        }
        // a tiny ring in orbit marks the centre; it leans while the dial moves
        Canvas(Modifier.align(Alignment.BottomCenter).size(24.dp, 10.dp)) {
            val lean = (pos.value - pos.targetValue).coerceIn(-1f, 1f)
            photonRing(Offset(size.width / 2 - lean * 8.dp.toPx(), size.height / 2), 3.2.dp.toPx(), 1.6.dp.toPx(), pos.value * 120f)
        }
    }
}

/** Two sides of the same photo under a curtain. [split] 0..1. */
@Composable
fun rememberLean(degrees: Float): Float { val a by animateFloatAsState(degrees, spring(0.8f, 260f), label = "lean"); return a }

/** Title + explanation + control, the unit of every settings page. */
@Composable
fun SettingBlock(title: String, detail: String? = null, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        LrText(title, style = Lr.type.body)
        if (detail != null) LrText(detail, Modifier.padding(top = 2.dp), style = Lr.type.caption, color = Lr.colors.textTertiary)
        Spacer(Modifier.height(10.dp))
        content()
    }
}
