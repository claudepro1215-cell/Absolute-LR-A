package dev.absolutelr.mc.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Space black, navy and one ultramarine light. The light marks what can be done now, and there is one per screen. */
object Ink {
    val space = Color(0xFF05070D)
    val navy = Color(0xFF0D1424)
    val raised = Color(0xFF162038)
    val line = Color(0x1FBFCBFF)
    val light = Color(0xFF3D5AE0)
    val glow = Color(0xFF8FA4FF)
    val text = Color(0xFFEEF1FB)
    val soft = Color(0xFFA3AECB)
    val faint = Color(0xFF6B7694)
    val good = Color(0xFF79D2A6)
    val warn = Color(0xFFE9BB6B)
    val bad = Color(0xFFF0806F)
}

object Type {
    val hero = TextStyle(fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp)
    val title = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.2).sp)
    val body = TextStyle(fontSize = 15.sp, lineHeight = 21.sp)
    val strong = body.copy(fontWeight = FontWeight.SemiBold)
    val small = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val number = TextStyle(fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum")
}

@Composable
fun Txt(text: String, style: TextStyle = Type.body, color: Color = Ink.text, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) =
    BasicText(text, modifier, style.copy(color = color), maxLines = lines, overflow = TextOverflow.Ellipsis)

/** Shrinks a little under the finger: one property of the layer, nothing is measured or drawn again. */
@Composable
fun Modifier.press(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) 0.97f else 1f, spring(dampingRatio = 0.8f, stiffness = 1400f), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }.clickable(touch, null, enabled, role = Role.Button, onClick = onClick)
}

enum class Tone { MAIN, PLAIN, DANGER }

@Composable
fun Btn(label: String, modifier: Modifier = Modifier, tone: Tone = Tone.PLAIN, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val back = when (tone) { Tone.MAIN -> Ink.light; Tone.PLAIN -> Ink.raised; Tone.DANGER -> Ink.raised }
    Box(
        modifier.graphicsLayer { alpha = if (enabled) 1f else 0.4f }.press(enabled, onClick).clip(shape).background(back).heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) { Txt(label, Type.strong, if (tone == Tone.DANGER) Ink.bad else Ink.text, lines = 1) }
}

/** The one big button. While something is being prepared it fills up with the progress and pressing it cancels. */
@Composable
fun PlayButton(label: String, work: Work?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val progress by animateFloatAsState(work?.fraction ?: 0f, tween(220), label = "progress")
    val back by animateColorAsState(if (work == null) Ink.light else Ink.raised, tween(260), label = "back")
    Box(
        modifier.press(onClick = onClick).clip(RoundedCornerShape(20.dp)).drawBehind {
            drawRect(back)
            if (work != null) drawRect(Ink.light, size = Size(size.width * progress, size.height))
        }.heightIn(min = 64.dp).padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Txt(work?.title ?: label, Type.title.copy(fontSize = 18.sp), lines = 1)
            if (work != null && work.detail.isNotEmpty()) Txt(work.detail, Type.small, Ink.text.copy(alpha = 0.75f), lines = 1)
        }
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, selected: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        (if (onClick != null) modifier.press(onClick = onClick) else modifier).fillMaxWidth().clip(shape).background(Ink.navy)
            .border(1.dp, if (selected) Ink.light else Ink.line, shape).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), content = content,
    )
}

/** A choice among a few, with what the chosen one means underneath. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choice(title: String, options: List<Pair<T, String>>, value: T, note: String = "", onPick: (T) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Txt(title, Type.strong)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((v, label) in options) {
                val on = v == value
                val back by animateColorAsState(if (on) Ink.light else Ink.raised, tween(160), label = "chip")
                Box(Modifier.press { onPick(v) }.clip(RoundedCornerShape(12.dp)).drawBehind { drawRect(back) }.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Txt(label, Type.small.copy(fontWeight = FontWeight.Medium), if (on) Ink.text else Ink.soft)
                }
            }
        }
        if (note.isNotEmpty()) Txt(note, Type.small, Ink.faint)
    }
}

@Composable
fun Stepper(title: String, value: String, note: String = "", onLess: () -> Unit, onMore: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Txt(title, Type.strong, modifier = Modifier.weight(1f))
            Btn("−", onClick = onLess)
            Txt(value, Type.strong.copy(fontFeatureSettings = "tnum"), Ink.glow)
            Btn("+", onClick = onMore)
        }
        if (note.isNotEmpty()) Txt(note, Type.small, Ink.faint)
    }
}

@Composable
fun Figure(value: String, label: String, modifier: Modifier = Modifier, color: Color = Ink.text) = Column(modifier) {
    Txt(value, Type.number, color, lines = 1)
    Txt(label, Type.small, Ink.faint, lines = 2)
}

@Composable
fun Gap(h: Dp) = Spacer(Modifier.height(h))

val screenPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 32.dp)

/** The mark: a block with one lit side, over the glow of its own light. Drawn once; nothing here moves by itself. */
fun DrawScope.block(center: Offset, r: Float) {
    // Reaches zero exactly at the nearest border of the drawing area.
    val reach = minOf(center.y, size.height - center.y, center.x + 24 * density)
    drawCircle(Brush.radialGradient(0f to Ink.light.copy(alpha = 0.42f), 0.6f to Ink.light.copy(alpha = 0.14f), 1f to Color.Transparent, center = center, radius = reach), reach, center)
    fun face(color: Brush, p: List<Offset>) = drawPath(Path().apply { moveTo(p[0].x, p[0].y); for (i in 1 until p.size) lineTo(p[i].x, p[i].y); close() }, color)
    val (cx, cy) = center
    val w = r * 0.866f
    val h = r * 0.5f
    face(Brush.linearGradient(listOf(Color(0xFFB9C6FF), Color(0xFF5B78F5)), Offset(cx - w, cy - r), Offset(cx + w, cy)), listOf(Offset(cx, cy - r), Offset(cx + w, cy - h), Offset(cx, cy), Offset(cx - w, cy - h)))
    face(Brush.verticalGradient(listOf(Color(0xFF2C45BF), Color(0xFF0E1740)), cy - h, cy + r), listOf(Offset(cx - w, cy - h), Offset(cx, cy), Offset(cx, cy + r), Offset(cx - w, cy + h)))
    face(Brush.verticalGradient(listOf(Color(0xFF15225C), Color(0xFF080C1E)), cy - h, cy + r), listOf(Offset(cx + w, cy - h), Offset(cx, cy), Offset(cx, cy + r), Offset(cx + w, cy + h)))
}
