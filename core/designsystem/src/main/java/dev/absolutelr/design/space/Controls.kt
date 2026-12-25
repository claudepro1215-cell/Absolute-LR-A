package dev.absolutelr.design.space

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The hole in small: a dark centre and its ring. [on]: how lit the ring is; off, it is open, so that it is told apart without the colour. */
private fun DrawScope.littleHole(at: Offset, r: Float, on: Float, held: Float = 0f) {
    val glow = 0.30f * on + 0.25f * held
    if (glow > 0.01f) drawCircle(Brush.radialGradient(0f to Space.Beam.copy(alpha = glow), 0.45f to Space.Beam.copy(alpha = glow * 0.55f), 1f to Color.Transparent, center = at, radius = r * 2.3f), r * 2.3f, at)
    drawCircle(Space.Void, r, at)
    val ring = lerp(Space.Dim, Space.Ice, on)
    val w = (1.5f + 0.9f * on).dp.toPx()
    val gap = 70f * (1 - on)
    drawArc(ring, -45f + gap / 2, 360f - gap, false, Offset(at.x - r, at.y - r), Size(2 * r, 2 * r), style = Stroke(w))
}

/** Off: an open ring at one side. On: the ring closes, lights up and goes to the other. */
@Composable
fun HoleSwitch(on: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val t by animateFloatAsState(if (on) 1f else 0f, Gravity.flick(), label = "switch")
    Canvas(modifier.size(54.dp, 32.dp)) {
        val v = t.coerceIn(0f, 1f)
        val h = 28.dp.toPx(); val y = (size.height - h) / 2
        val fade = if (enabled) 1f else 0.45f
        drawRoundRect(lerp(Space.Deep, Space.Ultramarine, v * 0.55f), Offset(0f, y), Size(size.width, h), CornerRadius(h / 2), alpha = fade)
        drawRoundRect(lerp(Space.Line, Space.Beam, v), Offset(0f, y), Size(size.width, h), CornerRadius(h / 2), style = Stroke(1.dp.toPx()), alpha = fade * 0.8f)
        val edge = h / 2
        littleHole(Offset(edge + (size.width - 2 * edge) * t, size.height / 2), 8.5.dp.toPx(), v * fade)
    }
}

/**
 * Light that grows along a line. Sliding moves it from where it is, so it never jumps under the finger; a touch takes it there. Only the drawing
 * depends on the finger: moving it neither composes nor measures anything.
 *
 * [stops]: if there are, it rests on one of them. [place] is where the phone says that it is.
 */
@Composable
fun LightSlider(
    place: Float,
    name: String,
    said: String,
    onSlide: (Float) -> Unit,
    onSettle: (Float) -> Unit,
    modifier: Modifier = Modifier,
    stops: Int = 0,
    marks: Boolean = false,
    locked: Boolean = false,
    onLocked: () -> Unit = {},
) {
    val shown = remember { Animatable(place) }
    val press = remember { Animatable(0f) }
    var held by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pulse = rememberPulse()
    val slide by rememberUpdatedState(onSlide)
    val settle by rememberUpdatedState(onSettle)
    val shut by rememberUpdatedState(locked)
    val refuse by rememberUpdatedState(onLocked)
    LaunchedEffect(place, held) { if (!held) shown.animateTo(place, Gravity.flick()) }
    fun rest(p: Float) = if (stops > 1) (p * (stops - 1)).roundToInt() / (stops - 1f) else p

    Canvas(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .semantics {
                contentDescription = name
                stateDescription = said
                if (locked) disabled()
                progressBarRangeInfo = ProgressBarRangeInfo(place, 0f..1f, if (stops > 2) stops - 2 else 0)
                setProgress { p -> if (shut) { refuse(); true } else { settle(rest(p.coerceIn(0f, 1f))); true } }
            }
            .pointerInput(stops) {
                val inset = KNOB.toPx() + 3.dp.toPx()
                val run = (size.width - 2 * inset).coerceAtLeast(1f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (shut) {
                        // a touch says what is missing; anything else is the page being moved
                        val up = awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ -> c.consume() }
                        if (up != null || currentEvent.changes.all { !it.pressed && !it.isConsumed }) refuse()
                        return@awaitEachGesture
                    }
                    var at = shown.value
                    var last = rest(at)
                    val from = awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ -> c.consume() }
                    if (from == null) {
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        if (up != null && !up.pressed && !up.isConsumed && abs(up.position.x - down.position.x) < viewConfiguration.touchSlop) {
                            val p = rest(((up.position.x - inset) / run).coerceIn(0f, 1f))
                            pulse.step(); settle(p)
                        }
                        return@awaitEachGesture
                    }
                    held = true
                    scope.launch { press.animateTo(1f, Gravity.flick()) }
                    var x = from.position.x
                    fun follow(to: Float) {
                        val before = at
                        at = (at + (to - x) / run).coerceIn(0f, 1f); x = to
                        val r = rest(at)
                        if (stops > 1 && r != last) pulse.step() else if (stops <= 1 && at != before && (at == 0f || at == 1f)) pulse.edge()
                        val moved = r != last
                        last = r
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { shown.snapTo(at) }
                        if (moved) slide(r)
                    }
                    horizontalDrag(from.id) { c -> follow(c.position.x); c.consume() }
                    settle(rest(at))
                    held = false
                    scope.launch { press.animateTo(0f, Gravity.glow()) }
                }
            },
    ) {
        val knob = KNOB.toPx()
        val inset = knob + 3.dp.toPx()
        val run = size.width - 2 * inset
        val y = size.height / 2
        val x = inset + run * shown.value
        val fade = if (locked) 0.4f else 1f
        val thin = 3.dp.toPx()
        drawRoundRect(Space.MarineHigh, Offset(inset - thin, y - thin / 2), Size(run + 2 * thin, thin), CornerRadius(thin), alpha = fade)
        if (marks && stops in 2..12) for (i in 0 until stops) drawCircle(if (i / (stops - 1f) <= shown.value) Space.Sky else Space.Dim, 2.dp.toPx(), Offset(inset + run * i / (stops - 1), y), alpha = fade * 0.9f)
        if (x > inset) {
            val thick = (4f + 1.5f * press.value).dp.toPx()
            drawRoundRect(Brush.horizontalGradient(0f to Space.Ultramarine.copy(alpha = 0.55f), 0.6f to Space.Beam, 1f to Space.Ice, startX = inset - thin, endX = x), Offset(inset - thin, y - thick / 2), Size(x - inset + thin, thick), CornerRadius(thick), alpha = fade)
        }
        littleHole(Offset(x, y), knob * (1 + 0.14f * press.value), fade, press.value)
    }
}

private val KNOB = 10.dp

/** Two to four things that exclude one another. The ring goes to the one that is chosen. */
@Composable
fun OrbitChoice(titles: List<String>, chosen: Int, onChoose: (Int) -> Unit, modifier: Modifier = Modifier, locked: Boolean = false) {
    val at by animateFloatAsState(chosen.coerceAtLeast(0).toFloat(), Gravity.flick(), label = "orbit")
    val pulse = rememberPulse()
    Row(
        modifier.fillMaxWidth().height(48.dp).selectableGroup().drawBehind {
            val w = size.width / titles.size.coerceAtLeast(1)
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Space.Void, cornerRadius = r, alpha = 0.7f)
            drawRoundRect(Space.Line, cornerRadius = r, style = Stroke(1.dp.toPx()))
            if (chosen >= 0) {
                val gap = 4.dp.toPx()
                val o = Offset(w * at + gap, gap); val s = Size(w - 2 * gap, size.height - 2 * gap); val q = CornerRadius(s.height / 2)
                val fade = if (locked) 0.4f else 1f
                drawRoundRect(Space.Ultramarine, o, s, q, alpha = 0.42f * fade)
                drawRoundRect(Brush.verticalGradient(listOf(Space.Ice, Space.Beam), o.y, o.y + s.height), o, s, q, style = Stroke(1.5.dp.toPx()), alpha = fade)
            }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        titles.forEachIndexed { i, t ->
            Box(
                Modifier.weight(1f).height(48.dp).selectable(i == chosen, interactionSource = null, indication = null, role = Role.RadioButton) { if (i != chosen) pulse.flip(true); onChoose(i) },
                contentAlignment = Alignment.Center,
            ) { LrText(t, style = Lr.type.label, color = if (i == chosen) Space.Ice else Space.Titanium, maxLines = 1) }
        }
    }
}
