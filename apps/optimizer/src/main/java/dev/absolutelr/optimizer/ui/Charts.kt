package dev.absolutelr.optimizer.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.LocalStillness
import dev.absolutelr.design.space.Space
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What a part of a whole is. The three hues were checked against this ground for the ones who do not tell colours apart; what is left over is not a hue. */
object Tint { val One = Color(0xFF1FA3B5); val Two = Color(0xFF7C6FE0); val Three = Color(0xFFC98A2B); val Rest = Color(0xFF56747E); val Empty = Color(0xFF173B47) }

internal val ES = Locale("es", "AR")
internal fun num(v: Float, d: Int = 1): String = String.format(ES, "%.${d}f", v)
/** kB as a person reads them. */
internal fun mem(kb: Long): String = when { kb >= 1_048_576 -> num(kb / 1_048_576f, if (kb >= 10_485_760) 1 else 2) + " GB"; kb >= 1024 -> "${(kb / 1024f).roundToInt()} MB"; else -> "$kb kB" }
internal fun bytes(b: Long): String = mem(b / 1024)
internal fun clock(ms: Long): String { val m = ms / 60_000; return when { m < 1 -> "menos de 1 min"; m < 60 -> "$m min"; else -> "${m / 60} h" + if (m % 60 > 0 && m < 600) " ${m % 60} min" else "" } }
internal fun ago(at: Long, now: Long = System.currentTimeMillis()): String { val m = (now - at) / 60_000; return when { m < 1 -> "recién"; m < 60 -> "hace $m min"; m < 1_440 -> "hace ${m / 60} h"; else -> "hace ${m / 1_440} ${if (m < 2_880) "día" else "días"}" } }

/** The line of the last minutes, with nothing around it: it goes beside a number that says the rest. */
@Composable
fun Spark(points: List<Float>, modifier: Modifier = Modifier, low: Float? = null, high: Float? = null, tint: Color = Space.Beam) {
    Box(modifier.drawWithCache {
        val seen = points.filter { it.isFinite() }
        if (seen.size < 2) return@drawWithCache onDrawBehind { }
        // a line that hardly moves must not look like a mountain: the scale has a least height
        var a = low ?: seen.min(); var b = high ?: seen.max(); val least = (abs(b) * 0.06f).coerceAtLeast(0.5f); if (b - a < least) { val c = (a + b) / 2; a = c - least / 2; b = c + least / 2 }
        val pad = 4.dp.toPx(); val w = size.width - 2 * pad; val h = size.height - 2 * pad; val step = w / (Trace.MOST - 1).coerceAtMost((points.size - 1).coerceAtLeast(29))
        val begin = size.width - pad - step * (points.size - 1)
        val line = Path(); val fill = Path(); var from = -1f; var x = 0f; var y = 0f
        for ((i, v) in points.withIndex()) {
            if (!v.isFinite()) { if (from >= 0) { fill.lineTo(x, size.height); fill.lineTo(from, size.height); fill.close(); from = -1f }; continue }
            x = begin + step * i; y = pad + h * (1 - ((v - a) / (b - a)).coerceIn(0f, 1f))
            if (from < 0) { line.moveTo(x, y); fill.moveTo(x, y); from = x } else { line.lineTo(x, y); fill.lineTo(x, y) }
        }
        if (from >= 0) { fill.lineTo(x, size.height); fill.lineTo(from, size.height); fill.close() }
        val wash = Brush.verticalGradient(listOf(tint.copy(alpha = 0.20f), tint.copy(alpha = 0f)))
        val last = points.last().isFinite()
        onDrawBehind {
            drawPath(fill, wash)
            drawPath(line, tint, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (last) { drawCircle(tint.copy(alpha = 0.22f), 6.dp.toPx(), Offset(x, y)); drawCircle(Space.Deep, 4.dp.toPx(), Offset(x, y)); drawCircle(Space.Ice, 2.4.dp.toPx(), Offset(x, y)) }
        }
    })
}

class Dot(val at: Long, val v: Float)
/** A line across the drawing, with its name: a limit, or a moment. */
class Limit(val v: Float, val name: String)

/**
 * Something along the time. A finger that slides over it reads the exact value of each moment; without a finger, the last one is shown. Where there is no
 * data there is no line. [split]: a moment that divides it in two, such as when a profile was put on.
 */
@Composable
fun Graph(title: String, dots: List<Dot>, unit: String, modifier: Modifier = Modifier, low: Float? = null, high: Float? = null, tint: Color = Space.Beam, digits: Int = 0, limit: Limit? = null, split: Pair<Long, String>? = null, short: Boolean = false) {
    val seen = remember(dots) { dots.filter { it.v.isFinite() } }
    var at by remember(dots.size > 1) { mutableIntStateOf(-1) }
    val zone = remember { ZoneId.systemDefault() }
    fun time(t: Long) = (if (short) HM_S else if (seen.isNotEmpty() && seen.last().at - seen.first().at > 30 * 3_600_000L) DAY else HM).format(Instant.ofEpochMilli(t).atZone(zone))
    fun say(v: Float) = num(v, digits) + (if (unit.isEmpty()) "" else " $unit")
    Column(modifier.fillMaxWidth()) {
        val one = seen.getOrNull(at) ?: seen.lastOrNull()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            LrText(title, Modifier.weight(1f), style = Lr.type.label, color = Space.Titanium, maxLines = 1)
            if (one != null) { if (at >= 0) { LrText(time(one.at), style = Lr.type.caption, color = Space.Dim); Spacer(Modifier.width(8.dp)) }; LrText(say(one.v), style = Lr.type.numeric) }
        }
        Spacer(Modifier.height(8.dp))
        if (seen.size < 2) { Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) { LrText("Todavía no hay suficientes datos", style = Lr.type.caption, color = Space.Dim) }; return@Column }
        val lo0 = low ?: seen.minOf { it.v }; val hi0 = maxOf(high ?: seen.maxOf { it.v }, limit?.v ?: Float.NEGATIVE_INFINITY)
        val least = (abs(hi0) * 0.08f).coerceAtLeast(if (digits > 0) 1f else 4f)
        val lo = if (low != null || hi0 - lo0 >= least) lo0 else (lo0 + hi0) / 2 - least / 2; val hi = if (hi0 - lo >= least) hi0 else lo + least
        val from = seen.first().at; val to = seen.last().at.coerceAtLeast(from + 1)
        // more than three times the usual step is a hole, not a line
        val usual = remember(seen) { seen.zipWithNext { a, b -> b.at - a.at }.sorted().let { it[it.size / 2] } }
        Box(
            Modifier.fillMaxWidth().height(116.dp).semantics { contentDescription = "$title: ${say(seen.last().v)}. Entre ${say(seen.minOf { it.v })} y ${say(seen.maxOf { it.v })}." }
                .pointerInput(seen) {
                    fun find(x: Float) { val t = from + ((to - from) * (x / size.width).coerceIn(0f, 1f)).toLong(); at = seen.indices.minByOrNull { abs(seen[it].at - t) } ?: -1 }
                    awaitEachGesture { val d = awaitFirstDown(); val s = awaitHorizontalTouchSlopOrCancellation(d.id) { c, _ -> c.consume() }; if (s != null) { find(s.position.x); horizontalDrag(s.id) { c -> find(c.position.x); c.consume() }; at = -1 } }
                }
                .drawWithCache {
                    fun x(t: Long) = (t - from).toFloat() / (to - from) * size.width
                    fun y(v: Float) = size.height * (1 - ((v - lo) / (hi - lo)).coerceIn(0f, 1f) * 0.92f - 0.04f)
                    val line = Path(); val fill = Path(); var begin = 0f; var last: Dot? = null
                    for (d in seen) {
                        val p = last
                        if (p == null || d.at - p.at > usual * 3 + 1_000) { if (p != null) { fill.lineTo(x(p.at), size.height); fill.lineTo(begin, size.height); fill.close() }; begin = x(d.at); line.moveTo(begin, y(d.v)); fill.moveTo(begin, y(d.v)) } else { line.lineTo(x(d.at), y(d.v)); fill.lineTo(x(d.at), y(d.v)) }
                        last = d
                    }
                    last?.let { fill.lineTo(x(it.at), size.height); fill.lineTo(begin, size.height); fill.close() }
                    val wash = Brush.verticalGradient(listOf(tint.copy(alpha = 0.16f), tint.copy(alpha = 0.02f)))
                    onDrawBehind {
                        for (g in 0..2) { val gy = size.height * (0.04f + 0.46f * g); drawLine(Space.Line, Offset(0f, gy), Offset(size.width, gy), 1.dp.toPx(), alpha = 0.8f) }
                        split?.let { (t, _) -> if (t in from..to) { drawRect(Space.Beam, Offset(x(t), 0f), Size(size.width - x(t), size.height), alpha = 0.05f); drawLine(Space.Sky, Offset(x(t), 0f), Offset(x(t), size.height), 1.dp.toPx(), alpha = 0.7f) } }
                        limit?.let { l -> var k = 0f; val ly = y(l.v); while (k < size.width) { drawLine(Space.Titanium, Offset(k, ly), Offset((k + 6.dp.toPx()).coerceAtMost(size.width), ly), 1.5.dp.toPx(), alpha = 0.7f); k += 10.dp.toPx() } }
                        drawPath(fill, wash); drawPath(line, tint, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        val s = seen.getOrNull(at) ?: seen.last(); val o = Offset(x(s.at).coerceIn(4.dp.toPx(), size.width - 4.dp.toPx()), y(s.v))
                        if (at >= 0) drawLine(Space.Titanium, Offset(o.x, 0f), Offset(o.x, size.height), 1.dp.toPx(), alpha = 0.6f)
                        drawCircle(Space.Marine, 6.dp.toPx(), o); drawCircle(Space.Ice, 4.dp.toPx(), o)
                    }
                },
        )
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            LrText(time(from), style = Lr.type.caption, color = Space.Dim)
            LrText("${say(seen.minOf { it.v })} – ${say(seen.maxOf { it.v })}", style = Lr.type.caption, color = Space.Dim)
            LrText(if (short) "ahora" else time(to), style = Lr.type.caption, color = Space.Dim)
        }
        if (limit != null) LrText("– –  ${limit.name}: ${say(limit.v)}", Modifier.padding(top = 2.dp), style = Lr.type.caption, color = Space.Titanium)
        if (split != null && split.first in from..to) LrText("Desde la línea: ${split.second}", Modifier.padding(top = 2.dp), style = Lr.type.caption, color = Space.Titanium)
    }
}
private val HM = DateTimeFormatter.ofPattern("HH:mm", ES); private val HM_S = DateTimeFormatter.ofPattern("HH:mm:ss", ES); private val DAY = DateTimeFormatter.ofPattern("d/M HH:mm", ES)

/** The points of a [Trace], which are two seconds apart and end now. */
fun dots(l: List<Float>, now: Long): List<Dot> = l.mapIndexed { i, v -> Dot(now - (l.size - 1 - i) * 2_000L, v) }

class Part(val title: String, val amount: Long, val tint: Color, val said: String, val about: String? = null)

/** One whole, split into parts, and what each one is. */
@Composable
fun Whole(parts: List<Part>, modifier: Modifier = Modifier) {
    val all = parts.sumOf { it.amount }.coerceAtLeast(1)
    Column(modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(10.dp).semantics { contentDescription = parts.joinToString { "${it.title}: ${it.said}" } }) {
            val gap = 2.dp.toPx(); val shown = parts.filter { it.amount > 0 }; val room = size.width - gap * (shown.size - 1).coerceAtLeast(0); var x = 0f
            for (p in shown) { val w = room * p.amount / all; drawRoundRect(p.tint, Offset(x, 0f), Size(w.coerceAtLeast(1f), size.height), CornerRadius(minOf(size.height / 2, w / 2))); x += w + gap }
        }
        Spacer(Modifier.height(12.dp))
        for (p in parts) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).background(p.tint, CircleShape)); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) { LrText(p.title, style = Lr.type.label); if (p.about != null) LrText(p.about, style = Lr.type.caption, color = Space.Dim) }
            Spacer(Modifier.width(10.dp)); LrText(p.said, style = Lr.type.numeric, color = Space.Titanium, maxLines = 1)
        }
    }
}

/** How far something goes, of all that it could. */
@Composable
fun Meter(share: Float, modifier: Modifier = Modifier, tint: Color = Space.Beam, thick: Dp = 6.dp) {
    val s by animateFloatAsState(share.coerceIn(0f, 1f), tween(if (LocalStillness.current) 0 else 500), label = "meter")
    Canvas(modifier.fillMaxWidth().height(thick)) { val r = CornerRadius(size.height / 2); drawRoundRect(Tint.Empty, cornerRadius = r); if (s > 0.004f) drawRoundRect(tint, size = Size((size.width * s).coerceAtLeast(size.height), size.height), cornerRadius = r) }
}

/** The cores, one beside the other, by groups. */
@Composable
fun Cores(loads: List<Float>, groups: List<Int>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().semantics { contentDescription = loads.withIndex().joinToString { (i, v) -> "Núcleo $i: ${v.roundToInt()} %" } }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        loads.forEachIndexed { i, v ->
            val h by animateFloatAsState(v / 100f, tween(if (LocalStillness.current) 0 else 400), label = "core")
            Column(Modifier.weight(1f).padding(start = if (i > 0 && i in groups) 8.dp else 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                LrText("${v.roundToInt()}", style = Lr.type.caption, color = Space.Titanium, maxLines = 1)
                Spacer(Modifier.height(4.dp))
                Canvas(Modifier.width(16.dp).height(72.dp)) {
                    val r = CornerRadius(4.dp.toPx()); drawRoundRect(Tint.Empty, cornerRadius = r, alpha = 0.6f)
                    val t = (size.height * h).coerceAtLeast(2f)
                    drawRoundRect(Space.Beam, Offset(0f, size.height - t), Size(size.width, t), r)
                }
                Spacer(Modifier.height(4.dp)); LrText("$i", style = Lr.type.caption, color = Space.Dim, maxLines = 1)
            }
        }
    }
}
