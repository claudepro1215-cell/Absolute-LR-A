package dev.absolutelr.mc.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.mc.design.Glyphs

@Composable
fun Txt(text: String, style: TextStyle = Type.body, color: Color = Ink.text, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) =
    BasicText(text, modifier, style.copy(color = color), maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
fun Gap(h: Dp) = Spacer(Modifier.height(h))

/** An icon of [Glyphs]. The path is made once per size. */
@Composable
fun Icon(d: String, size: Dp = 22.dp, color: Color = Ink.text, modifier: Modifier = Modifier, weight: Float = 1.8f) = Spacer(
    modifier.size(size).drawWithCache {
        val path = Glyphs.path(d, 0f, 0f, this.size.minDimension).asComposePath()
        val stroke = Stroke(this.size.minDimension / 24f * weight, join = StrokeJoin.Miter)
        onDrawBehind { drawPath(path, color, style = stroke) }
    },
)

/** The mark of LZ. With [progress] the Z fills from its foot, which is how an installation is shown. */
@Composable
fun Mark(modifier: Modifier, l: Color = Ink.text, z: Color = Ink.accent, fold: Color = Ink.accentDeep, progress: Float? = null, empty: Color = Ink.raised) = Spacer(
    modifier.drawWithCache {
        val side = size.minDimension
        val pl = Glyphs.path(Glyphs.MARK_L, 0f, 0f, side, 96f).asComposePath()
        val pz = Glyphs.path(Glyphs.MARK_Z, 0f, 0f, side, 96f).asComposePath()
        val pf = Glyphs.path(Glyphs.MARK_FOLD, 0f, 0f, side, 96f).asComposePath()
        onDrawBehind {
            drawPath(pl, l)
            if (progress == null) { drawPath(pz, z); drawPath(pf, fold) } else {
                drawPath(pz, empty)
                val bottom = side * 62 / 96; val top = side * 8 / 96
                clipRect(0f, bottom - (bottom - top) * progress, side, bottom) { drawPath(pz, z); drawPath(pf, fold) }
            }
        }
    },
)

/** Answers in the same frame the finger lands: the change of light is not animated in, only out. */
@Composable
fun Modifier.press(enabled: Boolean = true, label: String? = null, onClick: () -> Unit): Modifier {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val light by animateFloatAsState(if (down) 0.62f else 1f, tween(if (down) 0 else Motion.QUICK), label = "press")
    return graphicsLayer { alpha = if (enabled) light else 0.4f }.clickable(touch, null, enabled, onClickLabel = label, role = Role.Button, onClick = onClick)
}

enum class Tone { PLAIN, DANGER }

/** What the screen is for. There is one per screen. */
@Composable
fun MainButton(label: String, modifier: Modifier = Modifier, glyph: String? = null, enabled: Boolean = true, onClick: () -> Unit) = Row(
    (if (enabled) modifier.press(onClick = onClick) else modifier).clip(CutShape()).background(if (enabled) Ink.accent else Ink.raised).heightIn(min = 60.dp).padding(horizontal = 22.dp),
    Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
) {
    if (glyph != null) Icon(glyph, 22.dp, weight = 2.2f)
    Txt(label, Type.title.copy(fontSize = Type.head.fontSize * 1.12f), if (enabled) Ink.text else Ink.soft, lines = 1)
}

@Composable
fun Btn(label: String, modifier: Modifier = Modifier, glyph: String? = null, tone: Tone = Tone.PLAIN, enabled: Boolean = true, onClick: () -> Unit) = Row(
    modifier.press(enabled, onClick = onClick).clip(RoundedCornerShape(10.dp)).background(Ink.raised).heightIn(min = 48.dp).padding(horizontal = 16.dp),
    Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
) {
    val color = if (tone == Tone.DANGER) Ink.error else Ink.text
    if (glyph != null) Icon(glyph, 18.dp, color)
    Txt(label, Type.strong, color, lines = 1)
}

@Composable
fun IconBtn(glyph: String, what: String, modifier: Modifier = Modifier, color: Color = Ink.text, enabled: Boolean = true, onClick: () -> Unit) = Box(
    modifier.size(48.dp).press(enabled, onClick = onClick).semantics { contentDescription = what }, Alignment.Center,
) { Icon(glyph, 22.dp, color) }

/** A line of a list: what it is, how it is now, and where it leads. Lists are lines, not boxes. */
@Composable
fun Line(
    title: String, detail: String = "", glyph: String? = null, value: String = "", selected: Boolean = false, valueColor: Color = Ink.soft,
    detailColor: Color = Ink.soft, end: @Composable RowScope.() -> Unit = {}, onClick: (() -> Unit)? = null,
) = Row(
    Modifier.fillMaxWidth().let { if (onClick != null) it.press(onClick = onClick) else it }.drawBehind {
        drawLine(Ink.line, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
        if (selected) drawRect(Ink.accent, Offset(0f, 12.dp.toPx()), Size(3.dp.toPx(), size.height - 24.dp.toPx()))
    }.heightIn(min = 60.dp).padding(start = if (selected) 14.dp else 0.dp, top = 10.dp, bottom = 10.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    if (glyph != null) Icon(glyph, 22.dp, if (selected) Ink.accentText else Ink.soft)
    Column(Modifier.weight(1f)) {
        Txt(title, Type.strong, lines = 2)
        if (detail.isNotEmpty()) Txt(detail, Type.small, detailColor, lines = 3)
    }
    if (value.isNotEmpty()) Txt(value, Type.small, valueColor, lines = 1, modifier = Modifier.widthIn(max = 150.dp))
    end()
    if (onClick != null && glyph != null) Icon(Glyphs.NEXT, 16.dp, Ink.faint)
}

@Composable
fun Section(title: String, about: String = "", modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(Space.m)) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Txt(title, Type.title)
        if (about.isNotEmpty()) Txt(about, Type.small, Ink.soft)
    }
    content()
}

@Composable
fun Plate(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.plate).padding(Space.m + 2.dp), Arrangement.spacedBy(Space.s), content = content)

/** A choice among a few, with what the chosen one means underneath. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choice(title: String, options: List<Pair<T, String>>, value: T, note: String = "", onPick: (T) -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(Space.s)) {
    if (title.isNotEmpty()) Txt(title, Type.strong)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        for ((v, label) in options) {
            val on = v == value
            val back by animateColorAsState(if (on) Ink.accent else Ink.raised, tween(Motion.QUICK), label = "option")
            Box(
                Modifier.press { onPick(v) }.semantics { stateDescription = if (on) "Elegido" else "" }.clip(RoundedCornerShape(8.dp)).drawBehind { drawRect(back) }.heightIn(min = 40.dp).padding(horizontal = 14.dp),
                Alignment.Center,
            ) { Txt(label, Type.small.copy(fontWeight = Type.strong.fontWeight), if (on) Ink.text else Ink.soft, lines = 1) }
        }
    }
    if (note.isNotEmpty()) Txt(note, Type.small, Ink.faint)
}

@Composable
fun Switch(title: String, on: Boolean, about: String = "", onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().press { onChange(!on) }.semantics { role = Role.Switch; stateDescription = if (on) "Encendido" else "Apagado" }.heightIn(min = 52.dp).padding(vertical = 6.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) { Txt(title, Type.strong); if (about.isNotEmpty()) Txt(about, Type.small, Ink.soft) }
    SwitchMark(on)
}

@Composable
fun SwitchMark(on: Boolean) {
    val x by animateFloatAsState(if (on) 1f else 0f, tween(Motion.QUICK), label = "switch")
    Canvas(Modifier.size(44.dp, 24.dp)) {
        val r = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx())
        drawRoundRect(if (on) Ink.accent else Ink.raised, cornerRadius = r)
        val side = size.height - 8.dp.toPx()
        drawRoundRect(if (on) Ink.text else Ink.faint, Offset(4.dp.toPx() + (size.width - side - 8.dp.toPx()) * x, 4.dp.toPx()), Size(side, side), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
    }
}

/** Slides or is tapped; the value follows the finger and is kept when it is lifted. */
@Composable
fun Slider(title: String, shown: String, value: Float, range: ClosedFloatingPointRange<Float>, step: Float, note: String = "", onDone: (Float) -> Unit = {}, onChange: (Float) -> Unit) {
    fun tidy(v: Float) = ((v / step).let { kotlin.math.round(it) } * step).coerceIn(range.start, range.endInclusive)
    var width by remember { mutableFloatStateOf(1f) }
    val now by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(title, Type.strong, modifier = Modifier.weight(1f))
            Txt(shown, Type.strong.copy(fontFeatureSettings = "tnum"), Ink.accentText)
        }
        Canvas(
            Modifier.fillMaxWidth().height(40.dp)
                .semantics { contentDescription = title; stateDescription = shown; progressBarRangeInfo = ProgressBarRangeInfo(value, range); setProgress { onChange(tidy(it)); onDone(tidy(it)); true } }
                .pointerInput(range) { detectTapGestures { p -> val v = tidy(range.start + (p.x / width).coerceIn(0f, 1f) * (range.endInclusive - range.start)); change(v); done(v) } }
                .pointerInput(range) { detectHorizontalDragGestures(onDragEnd = { done(now) }, onDragCancel = { done(now) }) { c, _ -> change(tidy(range.start + (c.position.x / width).coerceIn(0f, 1f) * (range.endInclusive - range.start))) } },
        ) {
            width = size.width
            val y = size.height / 2; val h = 4.dp.toPx(); val k = 18.dp.toPx()
            val x = k / 2 + (size.width - k) * ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
            drawRect(Ink.line, Offset(0f, y - h / 2), Size(size.width, h))
            drawRect(Ink.accent, Offset(0f, y - h / 2), Size(x, h))
            drawRoundRect(Ink.text, Offset(x - k / 2, y - k / 2), Size(k, k), androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
        }
        if (note.isNotEmpty()) Txt(note, Type.small, Ink.faint)
    }
}

@Composable
fun Figure(value: String, label: String, modifier: Modifier = Modifier, color: Color = Ink.text) = Column(modifier) {
    Txt(value, Type.number, color, lines = 1)
    Txt(label, Type.small, Ink.soft, lines = 2)
}

@Composable
fun Field(value: String, hint: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) = Box(
    modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Ink.plate).drawBehind { drawRect(Ink.line, Offset(0f, size.height - 2f), Size(size.width, 2f)) }.heightIn(min = 52.dp).padding(horizontal = 14.dp),
    Alignment.CenterStart,
) {
    if (value.isEmpty()) Txt(hint, color = Ink.faint, lines = 1)
    BasicTextField(value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = Type.body.copy(color = Ink.text), singleLine = true, cursorBrush = SolidColor(Ink.accentText))
}

/** A long job: what it is doing, how much is left when that is known, and a way to stop it. */
@Composable
fun WorkPanel(work: Work, modifier: Modifier = Modifier, onCancel: () -> Unit) = Row(
    modifier.clip(CutShape()).background(Ink.raised).drawBehind { work.fraction?.let { drawRect(Ink.accentDeep, size = Size(size.width * it, size.height)) } }.heightIn(min = 60.dp).padding(start = 18.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(vertical = 9.dp)) {
        Txt(work.title + (work.fraction?.let { "  ${(it * 100).toInt()} %" } ?: ""), Type.strong, lines = 1)
        if (work.detail.isNotEmpty()) Txt(work.detail, Type.small, Ink.text.copy(alpha = 0.8f), lines = 1)
    }
    IconBtn(Glyphs.CLOSE, "Cancelar", Modifier.padding(end = 10.dp), onClick = onCancel)
}

/** Title of a screen that was entered from another, with the way back. */
@Composable
fun Head(title: String, about: String = "", back: (() -> Unit)? = null, end: @Composable RowScope.() -> Unit = {}) = Row(Modifier.fillMaxWidth().padding(bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
    if (back != null) IconBtn(Glyphs.BACK, "Volver", Modifier.padding(end = 4.dp), onClick = back)
    Column(Modifier.weight(1f)) {
        Txt(title, Type.title.copy(fontSize = Type.title.fontSize * 1.18f, lineHeight = Type.title.lineHeight * 1.18f), lines = 2)
        if (about.isNotEmpty()) Txt(about, Type.small, Ink.soft, lines = 2)
    }
    end()
}
