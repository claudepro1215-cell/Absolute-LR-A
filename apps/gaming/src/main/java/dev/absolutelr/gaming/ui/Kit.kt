package dev.absolutelr.gaming.ui

import androidx.compose.ui.layout.layout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.sysinfo.Quality
import dev.absolutelr.sysinfo.Reading

// ---------------------------------------------------------------- light

/** The ring of light of a hole: brighter on the side that turns towards you. Everything that is on in LR Gaming is lit like this. */
fun DrawScope.photon(c: Offset, r: Float, w: Float, angle: Float, alpha: Float = 1f) = rotate(angle, c) {
    drawCircle(Brush.sweepGradient(0f to Color.White, 0.16f to Horizon.Flare, 0.5f to Horizon.Crimson, 0.84f to Horizon.Flare, 1f to Color.White, center = c), r, c, alpha, Stroke(w))
}

fun DrawScope.halo(c: Offset, r: Float, reach: Float, alpha: Float) {
    val far = r * reach
    drawCircle(Brush.radialGradient(0f to Color.Transparent, 0.96f / reach to Color.Transparent, 1f / reach to Horizon.Crimson.copy(alpha = alpha), 1f to Color.Transparent, center = c, radius = far), far, c)
}

// ---------------------------------------------------------------- text

@Composable
fun Say(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.body, color: Color = Horizon.Ice, lines: Int = Int.MAX_VALUE, align: TextAlign? = null) = LrText(text, modifier, style, color, lines, TextOverflow.Ellipsis, align)

/** Numbers that change: all the digits as wide as each other. */
@Composable
fun Figure(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.figure, color: Color = Horizon.Ice) = BasicText(figures(text, style.fontWeight), modifier, style.copy(color = color), maxLines = 1, softWrap = false)

@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(Horizon.Line))

// ---------------------------------------------------------------- controls

enum class Weight { MAIN, PLAIN, QUIET }

@Composable
fun Act(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, weight: Weight = Weight.PLAIN, icon: ImageVector? = null, enabled: Boolean = true, tone: Color? = null) {
    val ink = when { !enabled -> Horizon.Dim; tone != null -> tone; weight == Weight.QUIET -> Horizon.Flare; else -> Horizon.Ice }
    val ground = when { weight == Weight.MAIN && enabled -> Modifier.background(Brush.horizontalGradient(listOf(Horizon.Crimson, Color(0xFF8E0814)))); weight == Weight.QUIET -> Modifier; else -> Modifier.background(Horizon.CoalHigh.copy(alpha = 0.75f)) }
    Row(
        modifier.heightIn(min = 44.dp).lrPressable(enabled, Role.Button, onClick = onClick).clip(LrShapes.pill).then(ground).padding(start = if (weight == Weight.QUIET) 0.dp else 18.dp, end = if (weight == Weight.QUIET) 12.dp else 18.dp), // the quiet ones line up with the text above them
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { LrIcon(icon, tint = ink, size = 18.dp); Spacer(Modifier.width(8.dp)) }
        Say(text, style = Type.label, color = ink, lines = 1)
    }
}

/**
 * A switch that is a small hole. Off, a dark disk. On, its ring of light turns on and closes around the core: the state is
 * read by shape and light, not only by colour. [locked]: what is missing for it to work; it is still touchable, to explain it.
 */
@Composable
fun Orb(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 50.dp, locked: Boolean = false, busy: Boolean = false, note: String? = null, bare: Boolean = false, room: Dp = 26.dp) {
    val calm = LocalCalm.current
    val lit = remember { Animatable(if (on) 1f else 0f) }
    val turn = remember { Animatable(-50f) }
    LaunchedEffect(on) { if (calm) lit.snapTo(if (on) 1f else 0f) else lit.animateTo(if (on) 1f else 0f, if (on) spring(0.72f, 260f) else tween(220)) }
    LaunchedEffect(on) { if (on && !calm) { turn.snapTo(-190f); turn.animateTo(-50f, spring(0.9f, 60f)) } }
    LaunchedEffect(busy) { if (busy && !calm) while (true) turn.animateTo(turn.value + 360f, tween(1100, easing = androidx.compose.animation.core.LinearEasing)) }
    Column(
        modifier.width(size + room).semantics(mergeDescendants = true) { if (bare) contentDescription = label; toggleableState = ToggleableState(on); if (locked) stateDescription = "Falta un permiso" }.lrPressable(role = Role.Switch, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val c = center
                val r = this.size.minDimension / 2 - 4.dp.toPx()
                val v = lit.value.coerceIn(0f, 1f)
                if (v > 0f) halo(c, r, 1.34f, 0.55f * v)
                drawCircle(if (v > 0.5f) Horizon.Void else Horizon.Coal.copy(alpha = 0.9f), r, c)
                drawCircle(if (locked) Horizon.Line else Horizon.Dim.copy(alpha = 0.55f), r, c, 1f - v, Stroke(1.2.dp.toPx()))
                if (v > 0f) photon(c, r * (1.16f - 0.16f * lit.value), 2.4.dp.toPx(), turn.value, v)
            }
            LrIcon(icon, tint = when { locked -> Horizon.Dim; on -> Horizon.Ice; else -> Horizon.Titanium }, size = size * 0.42f)
        }
        if (bare) return@Column
        Spacer(Modifier.height(5.dp))
        Say(label, style = Type.small, color = if (on) Horizon.Ice else if (locked) Horizon.Dim else Horizon.Titanium, lines = if (note == null) 2 else 1, align = TextAlign.Center)
        if (note != null) Say(note, style = Type.small, color = Horizon.Flare, lines = 1, align = TextAlign.Center)
    }
}

/** A few options, one chosen. */
@Composable
fun <T> Choice(options: List<Pair<T, String>>, chosen: T?, onChoose: (T) -> Unit, modifier: Modifier = Modifier, fill: Boolean = false) {
    Row(modifier.clip(LrShapes.pill).background(Horizon.Coal.copy(alpha = 0.85f)).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEach { (v, name) ->
            val on = v == chosen
            val ground by animateColorAsState(if (on) Horizon.Crimson else Color.Transparent, tween(180), label = "choice")
            Box(
                Modifier.then(if (fill) Modifier.weight(1f) else Modifier).heightIn(min = 38.dp).semantics { stateDescription = if (on) "Elegido" else "" }.lrPressable(role = Role.RadioButton) { onChoose(v) }.clip(LrShapes.pill).background(ground).padding(horizontal = if (fill) 4.dp else 14.dp),
                contentAlignment = Alignment.Center,
            ) { Say(name, style = Type.label, color = if (on) Horizon.Ice else Horizon.Titanium, lines = 1) }
        }
    }
}

@Composable
internal fun SwitchFace(on: Boolean) {
    val x by animateFloatAsState(if (on) 1f else 0f, spring(0.8f, 600f), label = "switch")
    Canvas(Modifier.size(46.dp, 26.dp)) {
        val h = size.height
        val r = h / 2
        drawRoundRect(Horizon.CoalHigh, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
        if (x > 0f) drawRoundRect(Horizon.Crimson, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r), alpha = x.coerceIn(0f, 1f))
        val c = Offset(r + (size.width - h) * x, r)
        drawCircle(Horizon.Void, r - 3.dp.toPx(), c)
        if (x > 0.02f) photon(c, r - 4.dp.toPx(), 2.dp.toPx(), -50f + 180f * x, x.coerceIn(0f, 1f)) 
        drawCircle(Horizon.Titanium, r - 4.dp.toPx(), c, (1f - x).coerceIn(0f, 1f), Stroke(1.5.dp.toPx()))
    }
}

/** A setting that is on or off. The whole row answers. */
@Composable
fun Toggle(title: String, on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, detail: String? = null, enabled: Boolean = true) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).semantics(mergeDescendants = true) { toggleableState = ToggleableState(on) }.lrPressable(enabled, Role.Switch) { onChange(!on) }.padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 14.dp)) {
            Say(title, color = if (enabled) Horizon.Ice else Horizon.Dim)
            if (detail != null) Say(detail, style = Type.small, color = Horizon.Titanium)
        }
        SwitchFace(on)
    }
}

/** A side column: as wide as [most], but never more than a good third of the row. On a small screen what matters is on the other side. */
fun Modifier.side(most: Dp) = layout { m, c -> val w = minOf(most.roundToPx(), (c.maxWidth * 0.38f).toInt()); val p = m.measure(c.copy(minWidth = w, maxWidth = w)); layout(w, p.height) { p.place(0, 0) } }

/** A line with something at the end. */
@Composable
fun Line(title: String, modifier: Modifier = Modifier, detail: String? = null, end: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 14.dp)) {
            Say(title)
            if (detail != null) Say(detail, style = Type.small, color = Horizon.Titanium)
        }
        end()
    }
}

/** A line of light: what has been covered shines, and the core is what moves. */
@Composable
fun Slide(value: Float, onChange: (Float) -> Unit, name: String, modifier: Modifier = Modifier, range: ClosedFloatingPointRange<Float> = 0f..1f, onDone: () -> Unit = {}) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    var held by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (held) 1f else 0f, spring(0.7f, 700f), label = "grow")
    fun at(x: Float, w: Float) = range.start + (range.endInclusive - range.start) * (x / w).coerceIn(0f, 1f)
    Canvas(
        modifier.fillMaxWidth().height(44.dp)
            .semantics { contentDescription = name; progressBarRangeInfo = ProgressBarRangeInfo(value, range); setProgress { change(it.coerceIn(range)); done(); true } }
            .pointerInput(range) {
                val pad = 14.dp.toPx()
                awaitEachGesture {
                    val d = awaitFirstDown()
                    held = true
                    change(at(d.position.x - pad, size.width - 2 * pad)); d.consume()
                    horizontalDrag(d.id) { change(at(it.position.x - pad, size.width - 2 * pad)); it.consume() }
                    held = false
                    done()
                }
            },
    ) {
        val pad = 14.dp.toPx()
        val y = size.height / 2
        val x = pad + (size.width - 2 * pad) * ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        drawLine(Horizon.CoalHigh, Offset(pad, y), Offset(size.width - pad, y), 3.dp.toPx(), StrokeCap.Round)
        drawLine(Brush.horizontalGradient(listOf(Horizon.Crimson.copy(alpha = 0.5f), Horizon.Flare), pad, x + 1f), Offset(pad, y), Offset(x, y), 3.dp.toPx(), StrokeCap.Round)
        val r = 9.dp.toPx() * (1f + 0.22f * grow)
        halo(Offset(x, y), r, 1.7f, 0.45f + 0.3f * grow)
        drawCircle(Horizon.Void, r, Offset(x, y))
        photon(Offset(x, y), r, 2.dp.toPx(), -50f + 140f * grow)
    }
}

/** A word that says how something is. The colour never goes alone: the word is what counts. */
@Composable
fun Tag(text: String, tone: Color = Horizon.Titanium, modifier: Modifier = Modifier) = Box(modifier.border(1.dp, tone.copy(alpha = 0.55f), LrShapes.pill).padding(horizontal = 9.dp, vertical = 2.dp)) { Say(text, style = Type.small, color = tone, lines = 1) }

/** Something to write in. */
@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, icon: ImageVector? = null) = Row(modifier.heightIn(min = 44.dp).clip(LrShapes.pill).background(Horizon.Coal.copy(alpha = 0.9f)).border(1.dp, Horizon.Line, LrShapes.pill).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    if (icon != null) { LrIcon(icon, tint = Horizon.Titanium, size = 17.dp); Spacer(Modifier.width(10.dp)) }
    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) Say(hint, color = Horizon.Dim, lines = 1)
        androidx.compose.foundation.text.BasicTextField(value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = Type.body.copy(color = Horizon.Ice), singleLine = true, cursorBrush = androidx.compose.ui.graphics.SolidColor(Horizon.Flare))
    }
}

/** The switch alone, for a row that has something else to touch. */
@Composable
fun Flip(on: Boolean, name: String, enabled: Boolean = true, onChange: (Boolean) -> Unit) = Box(Modifier.size(62.dp, 46.dp).semantics { contentDescription = name; toggleableState = ToggleableState(on) }.lrPressable(enabled, Role.Switch) { onChange(!on) }, contentAlignment = Alignment.Center) { SwitchFace(on) }

/** A part of a page. */
@Composable
fun Head(text: String, modifier: Modifier = Modifier) = Say(text, modifier.padding(top = 14.dp, bottom = 4.dp), style = Type.title)

// ---------------------------------------------------------------- data

/**
 * A measurement. Three ways of showing it, never mixed: measured, the number alone; worked out, with "≈"; not available, a
 * dash. Touching it says where it comes from or why it is missing.
 */
@Composable
fun Datum(label: String, reading: Reading<*>, text: String?, modifier: Modifier = Modifier, share: Float? = null, tone: Color = Horizon.Ice, suffix: String? = null) {
    var open by remember { mutableStateOf(false) }
    val there = reading.isAvailable && text != null
    Column(modifier.fillMaxWidth().lrPressable { open = !open }.padding(vertical = 5.dp).semantics(mergeDescendants = true) { }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Say(label, style = Type.body, color = Horizon.Titanium, lines = 1)
            // the explanation is what gives way if there is no room, never the number
            Box(Modifier.weight(1f)) { if (suffix != null) Say(suffix, style = Type.small, color = Horizon.Dim, lines = 1, modifier = Modifier.padding(horizontal = 6.dp)) }
            if (there) Figure((if (reading.quality == Quality.ESTIMATED) "≈ " else "") + text, color = tone) else Say("—", style = Type.figure, color = Horizon.Dim)
        }
        if (share != null && there) {
            val v by animateFloatAsState(share.coerceIn(0f, 1f), tween(500), label = "share")
            Canvas(Modifier.fillMaxWidth().padding(top = 3.dp).height(2.dp)) {
                drawLine(Horizon.Line, Offset(0f, 1f), Offset(size.width, 1f), size.height)
                drawLine(Brush.horizontalGradient(listOf(Horizon.Crimson, if (tone == Horizon.Ice) Horizon.Flare else tone), 0f, size.width), Offset(0f, 1f), Offset(size.width * v, 1f), size.height)
            }
        }
        if (open) Say(when (reading.quality) { Quality.MEASURED -> "Medido. "; Quality.ESTIMATED -> "Estimado. "; Quality.UNAVAILABLE -> "No disponible. " } + reading.note.orEmpty(), style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(top = 3.dp))
    }
}

/** FPS over time. The band behind marks the seconds in which it fell; the gaps are seconds that were not measured. */
@Composable
fun Trace(values: FloatArray, modifier: Modifier = Modifier, top: Float? = null, falls: List<IntRange> = emptyList(), second: FloatArray? = null, fill: Boolean = true, floor: Float = 0f, color: Color = Horizon.Flare) {
    Canvas(modifier) {
        val all = (values.asSequence() + (second?.asSequence() ?: emptySequence())).filter { it.isFinite() }
        val hi = maxOf(top ?: 0f, (all.maxOrNull() ?: 1f) * 1.06f, floor + 1f)
        val n = maxOf(values.size, second?.size ?: 0)
        if (n < 2) return@Canvas
        fun x(i: Int) = size.width * i / (n - 1)
        fun y(v: Float) = size.height * (1f - ((v - floor) / (hi - floor)).coerceIn(0f, 1f))
        for (f in falls) drawRect(Horizon.Alarm.copy(alpha = 0.20f), Offset(x(f.first), 0f), Size((x(f.last) - x(f.first)).coerceAtLeast(3.dp.toPx()), size.height))
        fun draw(v: FloatArray, c: Color, w: Float, under: Boolean) {
            // a point per pixel at most, keeping the worst value of each group: a hitch must not disappear when zooming out
            val step = maxOf(1, v.size / (size.width / 1.5f).toInt().coerceAtLeast(1))
            val line = Path()
            var from = -1
            var last = 0
            for (i in v.indices step step) {
                val g = (i until minOf(i + step, v.size)).map { v[it] }.filter { it.isFinite() }.minOrNull()
                if (g == null) { if (from >= 0) { finish(line, x(from), x(last), under, c, w); line.reset(); from = -1 }; continue }
                if (from < 0) { line.moveTo(x(i), y(g)); from = i } else line.lineTo(x(i), y(g))
                last = i
            }
            if (from >= 0) finish(line, x(from), x(last), under, c, w)
        }
        second?.let { draw(it, Horizon.Rose, 1.5.dp.toPx(), false) }
        draw(values, color, 1.8.dp.toPx(), fill)
    }
}

private fun DrawScope.finish(line: Path, from: Float, to: Float, under: Boolean, c: Color, w: Float) {
    if (under && to > from) {
        val area = Path().apply { addPath(line); lineTo(to, size.height); lineTo(from, size.height); close() }
        drawPath(area, Brush.verticalGradient(listOf(Horizon.Crimson.copy(alpha = 0.40f), Horizon.Crimson.copy(alpha = 0f))))
    }
    drawPath(line, c, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

// ---------------------------------------------------------------- surfaces

/** The side of a screen: dark at the edge, and gone before it reaches the hole. No boxes. */
fun Modifier.wing(left: Boolean, strength: Float = 0.86f): Modifier = drawBehind {
    val dark = Horizon.Abyss.copy(alpha = strength)
    drawRect(Brush.horizontalGradient(if (left) listOf(dark, dark, Color.Transparent) else listOf(Color.Transparent, dark, dark)))
}

/** A panel that has to be read by itself (over a game, or in the middle of the screen). */
@Composable
fun Slab(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) = Box(modifier.clip(LrShapes.large).background(Horizon.Abyss.copy(alpha = 0.94f)).border(1.dp, Horizon.Line, LrShapes.large), content = content)
