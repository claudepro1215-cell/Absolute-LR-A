package dev.absolutelr.gaming.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.absolutelr.gaming.ai.Autonomy
import dev.absolutelr.gaming.ai.Decision
import dev.absolutelr.gaming.ai.Finding
import dev.absolutelr.gaming.ai.Forecast
import dev.absolutelr.gaming.ai.GameMemory
import dev.absolutelr.gaming.ai.Lever
import dev.absolutelr.gaming.ai.Phase
import dev.absolutelr.gaming.ai.PilotView
import dev.absolutelr.gaming.ai.Rung
import dev.absolutelr.gaming.ai.Source
import dev.absolutelr.gaming.ai.Study
import dev.absolutelr.gaming.ai.Verdict
import dev.absolutelr.gaming.overlay.HudText
import dev.absolutelr.gaming.perf.Limit
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.sysinfo.Quality
import kotlin.math.roundToInt

/**
 * LR AI. The temperature that the person does not want to pass is the horizon of the hole: what was measured is a solid line,
 * what is expected is a dashed one, and it can be seen whether the game is going to fall in, and when.
 */
@Composable
fun AiScreen(ui: Ui, o: Orders) {
    val edges = LocalEdges.current
    val dir = LocalLayoutDirection.current
    val live = ui.live
    val p = live?.pilot
    val pkg = live?.pkg ?: ui.chosen?.pkg
    val name = live?.label ?: ui.chosen?.label
    val memory = pkg?.let { ui.memories[it] ?: GameMemory(it) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = if (maxWidth < 800.dp) 208.dp else 252.dp
        val gap = 34.dp
        val from = edges.calculateStartPadding(dir) + side + gap
        if (ui.aiTab == AiTab.NOW) {
            val pose = Place.AI.pose
            Fall(p, ui, from, maxWidth * pose.cx - maxHeight * pose.shadow, maxHeight * pose.cy, maxHeight * 0.585f, Modifier.fillMaxSize())
        }
        Row(Modifier.fillMaxSize().padding(edges)) {
            Pilot(ui, o, p, memory, name, Modifier.width(side).fillMaxHeight())
            Spacer(Modifier.width(gap))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(Modifier.horizontalScroll(rememberScrollState())) { Choice(AiTab.entries.map { it to it.title }, ui.aiTab, o::aiTab) }
                when (ui.aiTab) {
                    AiTab.NOW -> { Spacer(Modifier.weight(1f)); Now(p, ui, memory, Modifier.fillMaxWidth().height(this@BoxWithConstraints.maxHeight * 0.325f)) }
                    AiTab.GAME -> Portrait(memory, name, o)
                    AiTab.LOG -> Log((p?.decisions.orEmpty() + memory?.decisions.orEmpty()).distinctBy { it.at to it.second }.sortedByDescending { it.at }, name)
                    AiTab.SENSORS -> Sensors(ui, o)
                    AiTab.CONTROL -> Control(ui, o, pkg, name)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- what it is doing

@Composable
private fun Pilot(ui: Ui, o: Orders, p: PilotView?, memory: GameMemory?, name: String?, modifier: Modifier) {
    val mode = ui.settings.ai.autonomy
    Column(modifier) {
        Say("LR AI", style = Type.place)
        Say(name ?: "Sin juego elegido", style = Type.small, color = Horizon.Titanium, lines = 1)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 18.dp)) {
            val stage = p?.stage ?: Study.stage(memory ?: GameMemory(""))
            if (p != null) {
                Say(if (p.phase == Phase.HOLDING) "Sosteniendo ${p.tune.words}" else p.phase.title, style = Type.name.copy(fontSize = 24.sp, lineHeight = 28.sp), color = if (p.phase == Phase.GUARDING) Horizon.Red else Horizon.Ice)
                Spacer(Modifier.height(6.dp))
                Say(p.said.ifEmpty { "Mirando cómo empieza." }, color = Horizon.Titanium)
                p.advice?.let { Spacer(Modifier.height(10.dp)); Act("Probar ${it.tune.words}", o::aiAccept, weight = Weight.MAIN) }
            } else {
                Say(if (mode == Autonomy.OFF) "Apagado" else stage.title, style = Type.name.copy(fontSize = 24.sp, lineHeight = 28.sp))
                Spacer(Modifier.height(6.dp))
                Say(if (mode == Autonomy.OFF) "Mide y recuerda cada sesión, pero no toca nada." else stage.about, color = Horizon.Titanium)
            }
            if (p != null && (p.phase == Phase.MANUAL || p.phase == Phase.YIELDED)) { Spacer(Modifier.height(10.dp)); Act("Volver a automático", o::aiSwitch) }
            else if (p != null && p.phase != Phase.OFF && mode == Autonomy.AUTO) { Spacer(Modifier.height(10.dp)); Act("Tomar el control", o::aiSwitch) }
            if (ui.rival) Say("Void ADB está instalado. Si los dos ajustan a la vez se pisan: usá uno por partida. LR AI se aparta si nota que otro cambió el límite.", style = Type.small, color = Horizon.Warm, modifier = Modifier.padding(top = 12.dp))
        }
        Choice(listOf(Autonomy.AUTO to "Auto", Autonomy.ADVISE to "Sugiere", Autonomy.OFF to "Apagado"), mode, { v -> o.ai { it.copy(autonomy = v) } }, Modifier.fillMaxWidth(), fill = true)
        if (ui.live != null && p != null) Say("El cambio vale desde la próxima sesión.", style = Type.small, color = Horizon.Dim, lines = 1, modifier = Modifier.padding(top = 3.dp))
    }
}

// ---------------------------------------------------------------- where the temperature goes

private const val PAST = 60 // points of ten seconds: ten minutes
private const val AHEAD = 40 // steps of fifteen seconds: ten minutes

/** [left], [right]: where the path starts and where the hole is. [line]: height of the horizon, which is the target. */
@Composable
private fun Fall(p: PilotView?, ui: Ui, left: Dp, right: Dp, line: Dp, bottom: Dp, modifier: Modifier) {
    val target = p?.target ?: ui.settings.ai.target
    val temps = p?.temps?.let { it.copyOfRange((it.size - PAST).coerceAtLeast(0), it.size) } ?: FloatArray(0)
    val f = p?.forecast
    val (reading, where) = ui.vitals.temperature
    val now = f?.now ?: temps.lastOrNull { it.isFinite() } ?: if (p == null) reading.value else null
    val low = minOf(target - 9f, (temps.filter { it.isFinite() }.minOrNull() ?: target) - 1f, (now ?: target) - 2f)
    val scale = (bottom - line) / (target - low) // dp per degree
    fun y(t: Float): Dp = (line + scale * (target - t)).coerceIn(line - 62.dp, bottom)
    val middle = left + (right - left) * 0.54f
    val said = when { now == null -> "Sin temperatura"; f?.reaches(target) == null -> "${number(now, 1)} grados, por debajo del objetivo de ${number(target, 0)}"; else -> "${number(now, 1)} grados, llegaría al objetivo en ${f.reaches(target)!! / 60} minutos" }
    Box(modifier.semantics { contentDescription = said }) {
        Canvas(Modifier.fillMaxSize()) {
            val x0 = left.toPx(); val xm = middle.toPx(); val x1 = right.toPx(); val yt = line.toPx()
            // the horizon, brighter as it gets to the hole
            drawLine(Brush.horizontalGradient(listOf(Horizon.Line, Horizon.Electric.copy(alpha = 0.75f)), x0, x1), Offset(x0, yt), Offset(x1, yt), 1.2.dp.toPx())
            for (k in 0..1) { val x = if (k == 0) x0 else xm; drawLine(Horizon.Line, Offset(x, yt), Offset(x, bottom.toPx()), 1.dp.toPx()) }
            fun hue(t: Float) = if (t >= target) Horizon.Red else if (t >= target - 1.5f) Horizon.Warm else Horizon.Electric
            // measured
            if (temps.size >= 2) {
                var last: Offset? = null
                val dx = (xm - x0) / (PAST - 1)
                temps.forEachIndexed { i, t ->
                    val at = if (t.isFinite()) Offset(xm - (temps.size - 1 - i) * dx, y(t).toPx()) else null
                    val l = last
                    if (at != null && l != null) drawLine(hue(t), l, at, 2.4.dp.toPx(), StrokeCap.Round)
                    last = at
                }
            }
            // expected: the wider the shade, the less it is known
            if (f != null) {
                val dx = (x1 - xm) / AHEAD
                val cone = Path(); val path = Path()
                for (i in 0..AHEAD) { val x = xm + i * dx; val t = f.path[i]; if (i == 0) { cone.moveTo(x, y(t + f.spread[i]).toPx()); path.moveTo(x, y(t).toPx()) } else { cone.lineTo(x, y(t + f.spread[i]).toPx()); path.lineTo(x, y(t).toPx()) } }
                for (i in AHEAD downTo 0) cone.lineTo(xm + i * dx, y(f.path[i] - f.spread[i]).toPx())
                cone.close()
                drawPath(cone, Brush.horizontalGradient(listOf(Horizon.Ultramarine.copy(alpha = 0.42f), Horizon.Ultramarine.copy(alpha = 0.10f)), xm, x1))
                drawPath(path, Brush.horizontalGradient(listOf(hue(f.now), hue(f.path[AHEAD])), xm, x1), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 6.dp.toPx()))))
            }
            if (now != null) { val c = Offset(xm, y(now).toPx()); halo(c, 5.dp.toPx(), 2.2f, 0.7f); drawCircle(Horizon.Void, 5.dp.toPx(), c); photon(c, 5.dp.toPx(), 2.dp.toPx(), -50f) }
        }
        val source = p?.source?.title?.lowercase() ?: where
        Say("${number(target, if (target % 1f == 0f) 0 else 1)} °C, tu objetivo", style = Type.small, color = Horizon.Titanium, lines = 1, modifier = Modifier.offset(left, line - 21.dp))
        if (now != null) {
            // the number goes on the side of the line where there is room
            val at = if (y(now) < bottom - 60.dp) y(now) + 8.dp else if (y(now) - 54.dp > line + 2.dp) y(now) - 54.dp else line - 60.dp
            Column(Modifier.offset(middle + 12.dp, at)) {
                Figure("${number(now, 1)} °C", style = Type.big.copy(fontSize = 28.sp, lineHeight = 32.sp), color = if (now >= target) Horizon.Red else Horizon.Ice)
                Say(source.replaceFirstChar(Char::uppercase) + ", medido", style = Type.small, color = Horizon.Titanium, lines = 1)
            }
        }
        val below = bottom + 3.dp
        if (temps.size >= 2) Say("Hace 10 min", style = Type.small, color = Horizon.Dim, lines = 1, modifier = Modifier.offset(left, below))
        if (f != null) {
            if (right - middle > 180.dp) Say("Ahora", style = Type.small, color = Horizon.Dim, lines = 1, modifier = Modifier.offset(middle, below))
            Say("En 10 min, estimado", style = Type.small, color = Horizon.Dim, lines = 1, align = TextAlign.End, modifier = Modifier.offset(right - 130.dp, below).width(130.dp))
        } else Say(if (p == null) "El pronóstico aparece durante un juego" else "Midiendo para el pronóstico", style = Type.small, color = Horizon.Dim, lines = 1, modifier = Modifier.offset(if (temps.size >= 2) middle else left, below))
    }
}


// ---------------------------------------------------------------- now

@Composable
private fun Now(p: PilotView?, ui: Ui, memory: GameMemory?, modifier: Modifier) {
    val s = p?.shot
    val last = memory?.visits?.lastOrNull()
    Column(modifier.verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            @Composable fun n(label: String, value: String) = Column { Figure(value, style = Type.big.copy(fontSize = 25.sp, lineHeight = 29.sp)); Say(label, style = Type.small, color = Horizon.Titanium, lines = 1) }
            n("FPS estables", number(s?.stable ?: last?.stable))
            n("1 % más lento", number(s?.low ?: last?.low))
            n("ms por cuadro", number(s?.avg?.let { 1000f / it } ?: last?.avg?.let { 1000f / it }, 1))
            n("Microtirones por min", number(s?.hitches ?: last?.hitches))
        }
        Say(if (p != null) "Del último minuto de juego" else if (last != null) "De tu última sesión, ${day(last.start)}" else "Se miden durante el juego, con el enlace avanzado", style = Type.small, color = Horizon.Dim, modifier = Modifier.padding(top = 1.dp, bottom = 7.dp))
        val d = p?.diagnosis
        if (d != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Say("Lo frena: ${d.limit.title.replaceFirstChar(Char::lowercase)}", style = Type.title, color = if (d.limit == Limit.HEAT) Horizon.Red else Horizon.Ice, lines = 1)
                Spacer(Modifier.width(12.dp)); Trust(d.trust)
            }
            Say(d.evidence, style = Type.small, color = Horizon.Titanium)
            if (d.missing.isNotEmpty()) Say("Falta para estar más seguro: ${d.missing.joinToString(", ")}.", style = Type.small, color = Horizon.Dim)
        } else if (last != null) {
            Row(verticalAlignment = Alignment.CenterVertically) { Say("Lo frenó: ${last.limit.title.replaceFirstChar(Char::lowercase)}", style = Type.title, lines = 1); Spacer(Modifier.width(12.dp)); Trust(last.limitTrust) }
            last.fadeAt?.let { Say("Empezó a perder cuadros a los ${it / 60} minutos" + (if (last.fadeHeat) ", con ${number(last.fadeTemp, 1)} °C." else ", sin relación con el calor."), style = Type.small, color = Horizon.Titanium) }
        }
    }
}

/** How sure it is, in a word and in light. Never a verdict without this next to it. */
@Composable
private fun Trust(v: Float, modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Canvas(Modifier.size(38.dp, 8.dp)) {
        val r = 3.dp.toPx(); val on = when { v >= 0.75f -> 3; v >= 0.45f -> 2; v > 0f -> 1; else -> 0 }
        for (i in 0..2) { val c = Offset(r + 1.dp.toPx() + i * 13.dp.toPx(), size.height / 2); if (i < on) drawCircle(Horizon.Electric, r, c) else drawCircle(Horizon.Dim, r - 0.5.dp.toPx(), c, style = Stroke(1.dp.toPx())) }
    }
    Spacer(Modifier.width(6.dp))
    Say(when { v >= 0.75f -> "confianza alta"; v >= 0.45f -> "confianza media"; v > 0f -> "confianza baja"; else -> "sin datos" }, style = Type.small, color = Horizon.Titanium, lines = 1)
}

// ---------------------------------------------------------------- the game

@Composable
private fun Portrait(m: GameMemory?, name: String?, o: Orders) {
    if (m == null || m.visits.isEmpty()) { Empty("Todavía no conoce ${name ?: "ningún juego"}", "Jugá una sesión de más de 3 minutos iniciada desde LR Gaming. Con el enlace avanzado aprende de los cuadros; sin él, solo del calor."); return }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp)) {
        val stage = Study.stage(m)
        Say("${stage.title}, con ${if (m.lessons == 1) "1 sesión" else "${m.lessons} sesiones"}", style = Type.title)
        Say(listOfNotNull(m.picture?.let { "Dibuja a $it" }, m.thread?.let { "su hilo principal es «$it»" }, if (m.ram > 0) "ocupa ${number(m.ram / 1024f, 1)} GB" else null).joinToString(", ").replaceFirstChar(Char::uppercase).ifEmpty { "Sin datos de cómo dibuja: faltan sesiones con el enlace avanzado." }, style = Type.small, color = Horizon.Titanium)

        val rungs = m.rungs.filter { it.stable.isFinite() && it.seconds >= 60 }
        if (rungs.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Say("Qué pasó con cada ritmo", style = Type.title)
            Say("La barra es lo que sostuvo el 95 % del tiempo; la marca, el 1 % más lento.", style = Type.small, color = Horizon.Dim)
            val top = maxOf(rungs.maxOf { it.stable }, 60f) * 1.05f
            rungs.forEach { RungLine(it, top) }
        }
        val seen = Study.patterns(m)
        if (seen.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Say("Lo que se repite", style = Type.title)
            seen.forEach { x -> Column(Modifier.padding(vertical = 5.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Say("${x.title}, en ${x.times} de ${x.of}", lines = 1); Spacer(Modifier.width(10.dp)); Trust(x.trust) }; Say(x.detail, style = Type.small, color = Horizon.Titanium) } }
        }
        val v = m.visits.filter { it.stable.isFinite() && it.seconds >= GameMemory.LESSON }
        if (v.size >= 2) {
            Spacer(Modifier.height(14.dp))
            Say("Sesión a sesión", style = Type.title)
            val a = v.first(); val b = v.last()
            Say("FPS estables: de ${number(a.stable)} a ${number(b.stable)}." + (if (a.source == b.source && a.tempMax.isFinite() && b.tempMax.isFinite()) " Temperatura máxima: de ${number(a.tempMax, 1)} a ${number(b.tempMax, 1)} °C." else "") + " Son partidas distintas: importa la tendencia, no cada una.", style = Type.small, color = Horizon.Titanium)
            Evolution("FPS estables", v.map { it.stable }, Horizon.Electric, 0)
            val t = v.map { it.tempMax }
            if (t.count { it.isFinite() } >= 2) Evolution("Temperatura máxima, °C", t, Horizon.Warm, 1)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Say(day(a.start), style = Type.small, color = Horizon.Dim); Say(day(b.start), style = Type.small, color = Horizon.Dim) }
        }
        Spacer(Modifier.height(10.dp))
        Act("Olvidar lo aprendido de este juego", { o.aiForget(m.pkg) }, weight = Weight.QUIET)
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun RungLine(r: Rung, top: Float) = Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.width(112.dp)) { Say(if (r.cap == 0) "Sin límite" else "${r.cap} FPS", lines = 1); Say(listOfNotNull(span(r.seconds.toLong()), if (r.scale < 100) "al ${r.scale} %" else null).joinToString(", "), style = Type.small, color = Horizon.Dim, lines = 1) }
    Canvas(Modifier.weight(1f).height(14.dp)) {
        val y = size.height / 2; val x = size.width * (r.stable / top).coerceIn(0f, 1f); val l = size.width * (r.low / top).coerceIn(0f, 1f)
        drawLine(Horizon.Line, Offset(0f, y), Offset(size.width, y), 3.dp.toPx(), StrokeCap.Round)
        drawLine(Brush.horizontalGradient(listOf(Horizon.Ultramarine, Horizon.Electric), 0f, x + 1f), Offset(0f, y), Offset(x, y), 5.dp.toPx(), StrokeCap.Round)
        drawLine(Horizon.Ice, Offset(l, 1f), Offset(l, size.height - 1f), 2.dp.toPx())
    }
    Spacer(Modifier.width(14.dp))
    Column(Modifier.width(76.dp)) { Figure("${number(r.stable)} FPS"); Say("1 %: ${number(r.low)}", style = Type.small, color = Horizon.Dim, lines = 1) }
    Say(if (r.settle.isFinite()) "≈ ${number(r.settle, 1)} °C" else "—", color = Horizon.Titanium, lines = 1, modifier = Modifier.width(74.dp))
}

@Composable
private fun Evolution(label: String, v: List<Float>, tone: Color, dec: Int) = Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    val ok = v.filter { it.isFinite() }
    val lo = ok.min(); val hi = ok.max()
    Column(Modifier.width(112.dp)) { Say(label, style = Type.small, color = Horizon.Titanium, lines = 2) }
    Canvas(Modifier.weight(1f).height(38.dp)) {
        val pad = 5.dp.toPx(); val range = maxOf(hi - lo, if (dec == 0) 6f else 2f); val base = (hi + lo) / 2 - range / 2
        fun at(i: Int) = Offset(pad + (size.width - 2 * pad) * (if (v.size == 1) 0.5f else i / (v.size - 1f)), size.height - pad - (size.height - 2 * pad) * ((v[i] - base) / range))
        var last: Offset? = null
        for (i in v.indices) { if (!v[i].isFinite()) { last = null; continue }; val c = at(i); last?.let { drawLine(tone.copy(alpha = 0.6f), it, c, 1.6.dp.toPx(), StrokeCap.Round) }; last = c }
        for (i in v.indices) if (v[i].isFinite()) { drawCircle(Horizon.Void, 4.dp.toPx(), at(i)); drawCircle(tone, 3.dp.toPx(), at(i)) }
    }
    Spacer(Modifier.width(14.dp))
    Figure(number(v.last(), dec), modifier = Modifier.width(76.dp)); Spacer(Modifier.width(74.dp))
}

@Composable
private fun Empty(title: String, detail: String) = Column(Modifier.fillMaxWidth(0.72f).padding(top = 40.dp)) { Say(title, style = Type.name.copy(fontSize = 24.sp, lineHeight = 28.sp)); Spacer(Modifier.height(6.dp)); Say(detail, color = Horizon.Titanium) }

// ---------------------------------------------------------------- decisions

@Composable
private fun Log(l: List<Decision>, name: String?) {
    if (l.isEmpty()) { Empty("Ninguna decisión todavía", "Cada vez que LR AI cambie algo en ${name ?: "un juego"} va a quedar acá: qué cambió, por qué y si sirvió."); return }
    LazyColumn(Modifier.fillMaxSize().padding(top = 10.dp)) {
        items(l, key = { "${it.at}-${it.second}-${it.goal}" }) { d ->
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                Column(Modifier.width(98.dp)) { Say(day(d.at).substringBefore(','), style = Type.small, color = Horizon.Titanium, lines = 1); Figure(if (d.second == 0) "sesión" else HudText.clock(d.second), style = Type.small, color = Horizon.Dim) }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Say(d.verdict.title, style = Type.title, lines = 1, color = when (d.verdict) { Verdict.HELPED -> Horizon.Electric; Verdict.COST -> Horizon.Warm; Verdict.HURT -> Horizon.Red; Verdict.RUNNING -> Horizon.Ice; else -> Horizon.Titanium })
                        if (d.verdict != Verdict.RUNNING && d.trust > 0f) { Spacer(Modifier.width(12.dp)); Trust(d.trust) }
                    }
                    Say("${d.goal.title}: ${d.from.words} → ${d.to.words}" + (if (!d.kept && d.verdict != Verdict.RUNNING) ". Ya no está puesto" else ""), lines = 2)
                    Say(d.why, style = Type.small, color = Horizon.Titanium)
                    if (d.result.isNotEmpty()) Say(d.result, style = Type.small, color = Horizon.Titanium)
                }
            }
            Hairline()
        }
    }
}

// ---------------------------------------------------------------- sensors

@Composable
private fun Sensors(ui: Ui, o: Orders) {
    val l = ui.survey
    val using = ui.live?.pilot?.source ?: ui.settings.ai.source ?: if (l?.any { it.followed == Source.SKIN } == true) Source.SKIN else Source.BATTERY
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Say(if (ui.surveying) "Preguntándole al teléfono" else "Lo que este teléfono deja medir", style = Type.title, modifier = Modifier.weight(1f))
            Act("Medir de nuevo", o::survey, enabled = !ui.surveying, weight = Weight.QUIET)
        }
        Say("Se sigue: ${using.title.lowercase()}. ${using.about}", style = Type.small, color = Horizon.Titanium)
        l.orEmpty().groupBy { it.group }.forEach { (g, rows) ->
            Spacer(Modifier.height(12.dp)); Say(g, style = Type.small, color = Horizon.Dim)
            rows.forEach { Seen(it, it.followed == using) }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Seen(f: Finding, on: Boolean) = Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
    Canvas(Modifier.padding(top = 4.dp).size(12.dp)) { val r = size.minDimension / 2 - 1.5.dp.toPx(); if (on) { drawCircle(Horizon.Void, r); photon(center, r, 2.dp.toPx(), -50f) } else if (f.quality != Quality.UNAVAILABLE) drawCircle(Horizon.Dim, 2.dp.toPx()) }
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
        Row { Say(f.name, lines = 1); Spacer(Modifier.width(8.dp)); Say(f.what, style = Type.small, color = Horizon.Titanium, lines = 1, modifier = Modifier.weight(1f).padding(top = 2.dp)) }
        Say(f.note, style = Type.small, color = Horizon.Dim)
    }
    Spacer(Modifier.width(12.dp))
    Column(horizontalAlignment = Alignment.End) {
        if (f.value != null) Figure((if (f.quality == Quality.ESTIMATED) "≈ " else "") + f.value) else Say("—", color = Horizon.Dim)
        Say(when (f.quality) { Quality.MEASURED -> "medido"; Quality.ESTIMATED -> "estimado"; Quality.UNAVAILABLE -> "no disponible" }, style = Type.small, color = Horizon.Dim)
    }
}

// ---------------------------------------------------------------- control

@Composable
private fun Control(ui: Ui, o: Orders, pkg: String?, name: String?) {
    val s = ui.settings.ai
    var target by remember(s.target) { mutableFloatStateOf(s.target) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Say("Temperatura objetivo", style = Type.title, modifier = Modifier.weight(1f)); Figure("${number(target, if (target % 1f == 0f) 0 else 1)} °C", style = Type.big.copy(fontSize = 24.sp, lineHeight = 28.sp)) }
        Slide(target, { target = (it * 2).roundToInt() / 2f }, "Temperatura objetivo", range = 38f..45f, onDone = { o.ai { it.copy(target = target) } })
        Say("Es lo que buscás, no una garantía ni un límite de seguridad: esos los pone Android y LR AI no los toca. Con mucho calor en el ambiente puede no alcanzar.", style = Type.small, color = Horizon.Titanium)
        Line("Seguir la temperatura de", detail = s.source?.about ?: "La carcasa si el fabricante la publica; si no, la batería") { Choice(listOf(null to "La mejor", Source.SKIN to "Carcasa", Source.BATTERY to "Batería"), s.source, { v -> o.ai { it.copy(source = v) } }) }
        Line("No bajar de", detail = "Salvo que el juego ya no llegue solo, o en una emergencia de calor") { Choice(listOf(30, 40, 60).map { it to "$it FPS" }, s.floor, { v -> o.ai { it.copy(floor = v) } }) }
        Hairline(Modifier.padding(vertical = 6.dp))
        Say("Qué puede tocar", style = Type.title)
        val have = ui.allowed.have
        Lever.entries.forEach { l ->
            val missing = when (l) { Lever.LIMIT, Lever.SCALE -> if (Need.LINK in have) null else "Falta el enlace avanzado. "; else -> if (Need.OVERLAY in have) null else "Falta permiso para mostrarse sobre otras apps. " }
            Toggle(l.title, l in s.levers, { on -> o.ai { it.copy(levers = if (on) it.levers + l else it.levers - l) } }, detail = missing.orEmpty() + l.about)
        }
        if (pkg != null) Line("En ${name ?: "este juego"}", detail = "Por si con un juego preferís otra cosa") {
            Choice(listOf(null to "Como en todos", Autonomy.AUTO to "Auto", Autonomy.ADVISE to "Sugiere", Autonomy.OFF to "Apagado"), ui.configs[pkg]?.ai, { v -> o.game(pkg) { it.copy(ai = v) } })
        }
        Hairline(Modifier.padding(vertical = 6.dp))
        Say("Informe para revisar", style = Type.title)
        Say("Guarda en Descargas un archivo con lo que este teléfono deja medir, lo aprendido de cada juego y cada decisión con sus números. No lleva cuentas ni datos que te identifiquen. Sirve para revisarlo o dárselo a otra herramienta.", style = Type.small, color = Horizon.Titanium)
        Spacer(Modifier.height(8.dp))
        Act(if (ui.surveying) "Midiendo" else "Crear informe", o::aiReport, enabled = !ui.surveying)
        Spacer(Modifier.height(16.dp))
    }
}
