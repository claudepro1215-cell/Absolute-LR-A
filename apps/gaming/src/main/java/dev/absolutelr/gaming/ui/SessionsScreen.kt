package dev.absolutelr.gaming.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.absolutelr.design.LrIconButton
import dev.absolutelr.design.LrIcons
import dev.absolutelr.gaming.ai.Decision
import dev.absolutelr.gaming.overlay.HudText
import dev.absolutelr.gaming.perf.Compare
import dev.absolutelr.gaming.perf.Limit
import dev.absolutelr.gaming.perf.Metric
import dev.absolutelr.gaming.perf.Summary
import dev.absolutelr.gaming.perf.Track
import dev.absolutelr.gaming.session.SessionHead

/** What happened in each game: the numbers, where it fell and why, and what could be changed. */
@Composable
fun SessionsScreen(ui: Ui, o: Orders) {
    var pairing by remember { mutableStateOf(false) }
    LaunchedEffect(ui.heads.firstOrNull()?.id) { if (ui.opened == null) ui.heads.firstOrNull()?.let { o.open(it.id) } }
    Row(Modifier.fillMaxSize().padding(LocalEdges.current)) {
        Column(Modifier.width(224.dp).fillMaxHeight()) {
            Say(if (pairing) "Comparar con" else "Sesiones", style = Type.place)
            Spacer(Modifier.height(8.dp))
            if (ui.heads.isEmpty()) {
                Say("Todavía no hay sesiones", style = Type.title)
                Say("Iniciá un juego desde el Núcleo. Al terminar, vas a ver acá cómo rindió. Las de menos de 20 segundos no se guardan.", color = Horizon.Titanium, modifier = Modifier.padding(top = 4.dp))
            }
            LazyColumn(Modifier.weight(1f)) {
                items(ui.heads, key = { it.id }) { h ->
                    val on = if (pairing) h.id == ui.against?.data?.head?.id else h.id == ui.opened?.data?.head?.id
                    if (!pairing || h.id != ui.opened?.data?.head?.id) Entry(h.label, on, "${day(h.start)}, ${span(h.seconds.toLong())}", number(h.summary.avgFps)) { if (pairing) { o.compare(h.id); pairing = false } else { o.compare(null); o.open(h.id) } }
                }
            }
        }
        Spacer(Modifier.width(30.dp))
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
            val a = ui.opened
            val b = ui.against
            if (a != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Say(a.data.head.label, style = Type.title, lines = 1)
                        Say("${day(a.data.head.start)}, ${span(a.data.head.seconds.toLong())}, perfil ${a.data.head.profile}", style = Type.small, color = Horizon.Titanium, lines = 1)
                    }
                    if (b != null) Act("Dejar de comparar", { o.compare(null) }, weight = Weight.QUIET) else if (ui.heads.size > 1) Act(if (pairing) "Cancelar" else "Comparar", { pairing = !pairing }, icon = if (pairing) null else Glyphs.Compare)
                    LrIconButton(LrIcons.Trash, "Borrar esta sesión", { o.deleteSession(a.data.head.id) }, tint = Horizon.Dim)
                }
                if (b == null) One(a, ui.heads, o, decisionsOf(a.data.head, ui)) else Two(a, b)
            }
        }
    }
}

/** What LR AI did in that session: after it started and before the next one of the same game. */
private fun decisionsOf(h: SessionHead, ui: Ui): List<Decision> {
    val next = ui.heads.filter { it.pkg == h.pkg && it.start > h.start }.minOfOrNull { it.start } ?: Long.MAX_VALUE
    return ui.memories[h.pkg]?.decisions.orEmpty().filter { it.at >= h.start && it.at < next }.sortedBy { it.second }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Numbers(s: Summary) = FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    @Composable fun n(name: String, value: String, tone: Color = Horizon.Ice) = Column { Figure(value, style = Type.big.copy(fontSize = 28.sp, lineHeight = 32.sp), color = tone); Say(name, style = Type.small, color = Horizon.Titanium) }
    n("FPS promedio", number(s.avgFps))
    n("1 % más lento", number(s.lowFps))
    n("Mínimo y máximo", if (s.minFps == null) "—" else "${number(s.minFps)} a ${number(s.maxFps)}")
    n("Estabilidad", s.steadiness?.let { "${number(it * 100)} %" } ?: "—")
    n("Caídas", if (s.avgFps == null) "—" else "${s.drops}", if (s.drops > 0) Horizon.Red else Horizon.Ice)
}

@Composable
private fun Costs(s: Summary) {
    val said = listOfNotNull(
        s.maxTemp?.let { "Llegó a ${number(it, 1)} °C en la ${if (s.maxTempFrom == Metric.T_BATTERY) "batería" else "carcasa"}" }, s.batteryUsed?.let { "usó $it % de batería" }, s.avgPowerW?.let { "consumo medio de unos ${number(it, 1)} W" },
    )
    if (said.isNotEmpty()) Say(said.joinToString(", ").replaceFirstChar(Char::uppercase) + ".", style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(bottom = 6.dp))
}

private val Shown = listOf(Metric.FPS, Metric.T_SKIN, Metric.T_BATTERY, Metric.MARGIN, Metric.GPU, Metric.CPU, Metric.THREAD, Metric.GPU_MHZ, Metric.CPU_MHZ, Metric.RAM_USED, Metric.GAME_RAM, Metric.POWER)

@Composable
private fun One(a: Opened, heads: List<SessionHead>, o: Orders, made: List<Decision>) {
    val t = a.data.track
    val s = a.data.head.summary
    Numbers(s)
    Costs(s)
    if (s.avgFps == null) Say("Esta sesión se jugó sin el enlace avanzado: Android no dejó medir los cuadros del juego.", style = Type.small, color = Horizon.Titanium)
    val there = remember(a) { Shown.filter { t.has(it) } }
    var metric by remember(a) { mutableStateOf(there.firstOrNull() ?: Metric.FPS) }
    if (there.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).horizontalScroll(rememberScrollState())) { Choice(there.map { it to it.label }, metric, { metric = it }) }
        Chart(t, metric, a)
    }
    if (made.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        Say(if (made.size == 1) "Una decisión de LR AI" else "${made.size} decisiones de LR AI", style = Type.title)
        made.forEach { d ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Figure(HudText.clock(d.second), color = Horizon.Titanium, modifier = Modifier.width(62.dp))
                Column(Modifier.weight(1f)) { Say("${d.goal.title}: ${d.from.words} → ${d.to.words}. ${d.verdict.title}" + if (d.kept) "" else ", ya no está puesto"); Say(d.result.ifEmpty { d.why }, style = Type.small, color = Horizon.Titanium) }
            }
        }
        Act("Ver en LR AI", { o.aiTab(AiTab.LOG); o.go(Place.AI) }, weight = Weight.QUIET)
    }
    if (s.avgFps != null) {
        Spacer(Modifier.height(12.dp))
        val lim = a.report.bottleneck
        Say("Qué limitó el rendimiento", style = Type.small, color = Horizon.Titanium)
        Say(lim.limit.title, style = Type.title, color = if (lim.limit == Limit.HEAT) Horizon.Red else Horizon.Ice)
        Say(lim.detail, color = Horizon.Titanium)
        if (a.report.drops.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Say(if (a.report.drops.size == 1) "Una caída" else "${a.report.drops.size} caídas", style = Type.title)
            a.report.drops.take(8).forEach { d ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Figure(HudText.clock(d.start), color = Horizon.Titanium, modifier = Modifier.width(62.dp))
                    Column(Modifier.weight(1f)) {
                        Say("De ${number(d.usual)} a ${number(d.worst)} FPS durante ${d.end - d.start} s. ${d.cause.title}")
                        Say(d.evidence, style = Type.small, color = Horizon.Titanium)
                    }
                }
            }
            if (a.report.drops.size > 8) Say("Y ${a.report.drops.size - 8} más, marcadas en la gráfica.", style = Type.small, color = Horizon.Titanium)
        }
        a.report.advice.forEach { x ->
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Say(x.title, style = Type.title); Say(x.detail, color = Horizon.Titanium) }
                if (x.cap != null || x.scale != null) { Spacer(Modifier.width(12.dp)); Act("Crear perfil", { o.follow(x, a.data.head.pkg) }) }
            }
        }
    }
    val past = remember(heads, a) { heads.filter { it.pkg == a.data.head.pkg && it.summary.avgFps != null }.sortedBy { it.start }.takeLast(30) }
    if (past.size >= 3) {
        Spacer(Modifier.height(16.dp))
        Say("Promedio de tus últimas ${past.size} sesiones", style = Type.small, color = Horizon.Titanium)
        Trace(FloatArray(past.size) { past[it].summary.avgFps!! }, Modifier.fillMaxWidth().height(54.dp).padding(top = 6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Say(day(past.first().start), style = Type.small, color = Horizon.Dim); Say(day(past.last().start), style = Type.small, color = Horizon.Dim) }
    }
    Spacer(Modifier.height(18.dp))
}

@Composable
private fun Chart(t: Track, m: Metric, a: Opened) {
    val v = remember(t, m) { t.column(m) }
    val top = v.filter { it.isFinite() }.maxOrNull() ?: return
    val hot = m.name.startsWith("T_")
    val floor = if (hot) 20f else 0f
    Row(Modifier.fillMaxWidth().height(132.dp)) {
        Column(Modifier.fillMaxHeight().width(46.dp), verticalArrangement = Arrangement.SpaceBetween) { Figure(number(top, if (m == Metric.POWER) 1 else 0), style = Type.small, color = Horizon.Titanium); Figure(number(floor), style = Type.small, color = Horizon.Dim) }
        Box(Modifier.weight(1f)) { Trace(v, Modifier.fillMaxSize().semantics { contentDescription = "${m.label} durante la sesión, máximo ${number(top)}" }, top = if (m.unit == "%") 100f else null, falls = a.report.drops.map { it.start..it.end }, floor = floor, color = if (hot) Horizon.Warm else Horizon.Electric) }
    }
    Row(Modifier.fillMaxWidth().padding(start = 46.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Say("0:00", style = Type.small, color = Horizon.Dim)
        if (a.report.drops.isNotEmpty()) Say("Franjas rojas: caídas", style = Type.small, color = Horizon.Titanium)
        Say(HudText.clock(t.size), style = Type.small, color = Horizon.Dim)
    }
}

@Composable
private fun Two(a: Opened, b: Opened) {
    val rows = remember(a, b) { Compare.rows(b.data.head.summary, a.data.head.summary) }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Legend(Horizon.Electric, a.data.head, Modifier.weight(1f)); Legend(Horizon.UltramarineSoft, b.data.head, Modifier.weight(1f))
    }
    if (a.data.track.has(Metric.FPS) && b.data.track.has(Metric.FPS)) Trace(a.data.track.column(Metric.FPS), Modifier.fillMaxWidth().height(110.dp).padding(vertical = 6.dp), second = b.data.track.column(Metric.FPS), fill = false)
    if (a.data.head.pkg != b.data.head.pkg) Say("Son juegos distintos: la comparación no dice cuál perfil es mejor.", style = Type.small, color = Horizon.Warm)
    rows.forEach { r ->
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Say(r.label, color = Horizon.Titanium, modifier = Modifier.weight(1.3f), lines = 1)
            fun show(v: Float?) = if (v == null) "—" else number(v, r.decimals) + if (r.unit.isEmpty()) "" else " ${r.unit}"
            Figure(show(r.b), modifier = Modifier.weight(0.7f)); Figure(show(r.a), color = Horizon.Titanium, modifier = Modifier.weight(0.7f))
            Say(when (r.verdict) { Compare.Verdict.BETTER -> "Mejor"; Compare.Verdict.WORSE -> "Peor"; Compare.Verdict.EVEN -> "Sin diferencia clara"; Compare.Verdict.NO_DATA -> "Sin datos" }, style = Type.label, color = when (r.verdict) { Compare.Verdict.BETTER -> Horizon.Electric; Compare.Verdict.WORSE -> Horizon.Red; else -> Horizon.Dim }, modifier = Modifier.weight(1f), lines = 1)
        }
        Hairline()
    }
    Say("Menos de 3 % de diferencia se toma como variación normal entre partidas.", style = Type.small, color = Horizon.Dim, modifier = Modifier.padding(vertical = 10.dp))
}

@Composable
private fun Legend(c: Color, h: SessionHead, modifier: Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Canvas(Modifier.width(18.dp).height(3.dp)) { drawRect(c) }
    Spacer(Modifier.width(8.dp))
    Column { Say(h.profile, style = Type.label, lines = 1); Say(day(h.start), style = Type.small, color = Horizon.Titanium, lines = 1) }
}
