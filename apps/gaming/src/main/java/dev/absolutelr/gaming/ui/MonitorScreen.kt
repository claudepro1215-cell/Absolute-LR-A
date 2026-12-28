package dev.absolutelr.gaming.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.lrPressable
import dev.absolutelr.gaming.check.Issue
import dev.absolutelr.gaming.memory.AppLoad
import dev.absolutelr.gaming.overlay.HudText
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.session.temperature
import dev.absolutelr.sysinfo.Quality
import dev.absolutelr.sysinfo.Reading
import kotlin.math.roundToInt

/** The phone, second by second; what is hurting it, and what can be done. Each number says whether it was measured, worked out, or cannot be had. */
@Composable
fun MonitorScreen(ui: Ui, o: Orders) {
    val live = ui.live
    val v = ui.now
    val p = ui.past
    Row(Modifier.fillMaxSize().padding(LocalEdges.current)) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Cell("FPS", v.fps, number(v.fps.value), Modifier.weight(1.45f), live?.trend ?: p.fps, tone = if (live?.falling == true) Horizon.Alarm else Horizon.Ice, more = if (live == null) null else "promedio ${number(live.avg)}   1 % bajo ${number(live.low)}   ${number(live.pace, 1)} ms", empty = if (live == null) "Se miden con un juego abierto" else if (!live.inGame) "En pausa. Promedio ${number(live.avg)}, 1 % bajo ${number(live.low)}" else null)
                Cell("CPU", v.cpu, v.cpu.value?.let { "${it.roundToInt()} %" }, Modifier.weight(1f), p.cpu, 100f, more = v.cpuMhz.value?.let { "$it MHz el más rápido" })
                Cell("GPU", v.gpu, v.gpu.value?.let { "${it.roundToInt()} %" }, Modifier.weight(1f), p.gpu, 100f, more = v.gpuMhz.value?.let { "$it MHz" })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val total = v.ramTotal.value
                Cell("RAM", v.ramUsed, v.ramUsed.value?.let { gb(it) }, Modifier.weight(1f), p.ram, total?.let { it / 1_073_741_824f }, more = v.ramFree.value?.let { "quedan ${gb(it)}" })
                val (t, where) = live?.temperature ?: v.temperature
                Cell("Temperatura", t, t.value?.let { "${number(it, 1)} °C" }, Modifier.weight(1f), p.temp, floor = 20f, more = where + (v.tCpu.value?.let { ", CPU ${it.roundToInt()}°" } ?: "") + (v.tGpu.value?.let { ", GPU ${it.roundToInt()}°" } ?: ""), tone = when (v.thermal.value?.ordinal ?: 0) { 0 -> Horizon.Ice; 1 -> Horizon.Warm; else -> Horizon.Alarm })
                Cell("Consumo", v.power, v.power.value?.let { "${number(it, 1)} W" }, Modifier.weight(1f), null, more = v.level.value?.let { "batería $it %" + if (v.charging) ", cargando" else "" })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Cell("Estado térmico", v.thermal, v.thermal.value?.let { listOf("Normal", "Leve", "Moderado", "Severo", "Crítico", "Emergencia", "Apagado").getOrNull(it.ordinal) }, Modifier.weight(1f), null, more = v.margin.value?.let { "margen ${number(it, 2)} de 1" })
                Cell("Pantalla", v.hz, v.hz.value?.let { "${it.roundToInt()} Hz" }, Modifier.weight(1f), null, more = "la que hay de verdad")
                Cell("Sesión", if (live != null) Reading.measured(live.seconds) else Reading.unavailable("Empieza al iniciar un juego"), live?.let { HudText.clock(it.seconds) }, Modifier.weight(1f), null, more = live?.let { "${it.label}, ${it.profile.name}" })
            }
            Head("Quién usa el teléfono", Modifier.padding(top = 0.dp))
            if (Need.LINK !in ui.allowed.have) Say("Android no muestra los procesos de otras apps sin Shizuku.", color = Horizon.Titanium)
            else if (ui.loads.isEmpty()) Say("Mirando", color = Horizon.Titanium)
            else {
                Say("Memoria propia de cada app y porcentaje de un núcleo, medidos en los procesos.", style = Type.small, color = Horizon.Dim)
                ui.loads.values.sortedByDescending { (it.cpu ?: 0f) * 8 + it.mb / 40f }.take(8).forEach { User(it, ui) }
            }
        }
        Spacer(Modifier.width(28.dp))
        Column(Modifier.side(292.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
            Head("Qué lo perjudica", Modifier.padding(top = 0.dp))
            if (ui.issues.isEmpty()) { Say("Nada a la vista", color = Horizon.Ice); Say("Se mira el calor, la memoria, el ahorro de batería, la pantalla y lo que trabaja atrás.", style = Type.small, color = Horizon.Titanium) }
            ui.issues.forEach { Trouble(it, o) }
            live?.pilot?.diagnosis?.let { d ->
                Head("Qué frena al juego")
                Say(d.limit.title, color = Horizon.Ice); Say(d.evidence, style = Type.small, color = Horizon.Titanium)
            }
            live?.room?.let { Head("Memoria durante la partida"); Say(it, style = Type.small, color = Horizon.Titanium) }
        }
    }
}

/** One measurement with its last two minutes. A dash where there is no data, and the reason when it is touched. */
@Composable
private fun Cell(label: String, r: Reading<*>, value: String?, modifier: Modifier, past: FloatArray?, top: Float? = null, floor: Float = 0f, more: String? = null, tone: androidx.compose.ui.graphics.Color = Horizon.Ice, empty: String? = null) {
    var open by remember { mutableStateOf(false) }
    val there = r.isAvailable && value != null
    val how = when { !there -> "sin dato"; r.quality == Quality.ESTIMATED -> "estimado"; else -> "medido" }
    BoxWithConstraints(modifier) {
    // where there is little room the name goes whole, and how it was obtained is told by the dash, by the ≈, and on touching it
    val narrow = maxWidth < 118.dp
    Column(Modifier.fillMaxWidth().height(112.dp).clip(LrShapes.medium).lrPressable { open = !open }.background(Horizon.Coal.copy(alpha = 0.80f)).padding(horizontal = if (narrow) 10.dp else 14.dp, vertical = 9.dp).semantics(mergeDescendants = true) { }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Say(label, style = Type.small, color = Horizon.Titanium, lines = 1, modifier = Modifier.weight(1f))
            if (!narrow) Say(how, style = Type.small.copy(fontSize = 11.sp), color = Horizon.Dim, lines = 1)
        }
        if (open) { Say((if (narrow) how.replaceFirstChar(Char::uppercase) + ". " else "") + (r.note ?: "Sin más datos"), style = Type.small, color = Horizon.Titanium, lines = 4, modifier = Modifier.padding(top = 2.dp)); return@Column }
        Figure(if (there) (if (r.quality == Quality.ESTIMATED) "≈ $value" else value!!) else "—", style = Type.big.copy(fontSize = if (narrow) 20.sp else 25.sp, lineHeight = 29.sp), color = if (there) tone else Horizon.Dim)
        if (past != null && past.count { it.isFinite() } > 2) Trace(past, Modifier.weight(1f).fillMaxWidth().padding(vertical = 2.dp).semantics { contentDescription = "$label, últimos dos minutos" }, top = top, floor = floor) else Spacer(Modifier.weight(1f))
        Say((if (there) more else empty ?: more).orEmpty(), style = Type.small, color = Horizon.Titanium, lines = 1)
    }
    }
}

@Composable
private fun User(a: AppLoad, ui: Ui) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
    val name = ui.apps?.firstOrNull { it.pkg == a.pkg }?.label ?: a.pkg
    GameIcon(a.pkg, name, 26.dp)
    Spacer(Modifier.width(10.dp))
    Say(name, lines = 1, modifier = Modifier.weight(1f))
    Say(when { a.pkg == ui.live?.pkg -> "el juego"; a.pkg in ui.keep -> "protegida"; a.idle -> "en espera"; a.behind -> "trabaja atrás"; else -> "en uso" }, style = Type.small, color = Horizon.Dim, lines = 1, modifier = Modifier.width(92.dp))
    Figure("${a.mb} MB", color = Horizon.Titanium, modifier = Modifier.width(78.dp))
    Figure(a.cpu?.let { "${it.roundToInt()} %" } ?: "—", modifier = Modifier.width(52.dp), color = if ((a.cpu ?: 0f) >= 40f && a.pkg != ui.live?.pkg) Horizon.Alarm else Horizon.Ice)
}

@Composable
private fun Trouble(i: Issue, o: Orders) = Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
    Say(i.title, color = when (i.weight) { dev.absolutelr.gaming.check.Weight.BAD -> Horizon.Alarm; dev.absolutelr.gaming.check.Weight.MILD -> Horizon.Warm; else -> Horizon.Ice })
    Say(i.detail, style = Type.small, color = Horizon.Titanium)
    i.fix?.let { f -> Act(f.word, { o.fix(f) }, weight = Weight.QUIET) }
}
