package dev.absolutelr.gaming.ui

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrIconButton
import dev.absolutelr.gaming.bench.Bench
import dev.absolutelr.gaming.bench.Mark
import dev.absolutelr.gaming.bench.Row as Turn
import dev.absolutelr.gaming.profile.Need
import kotlin.math.roundToInt

/** The four modes against nothing, in the game that the person chooses. The only proof that counts: the same minutes of the same thing, measured. */
@Composable
fun BenchScreen(ui: Ui, o: Orders) {
    val g = ui.chosen
    val linked = Need.LINK in ui.allowed.have
    val b = g?.let { ui.benches[it.pkg] ?: Bench(it.pkg) }
    Row(Modifier.fillMaxSize().padding(LocalEdges.current)) {
        Column(Modifier.width(276.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            if (g == null || b == null) { Say("Elegí un juego en Game Profiles", style = Type.title); return@Column }
            Row(verticalAlignment = Alignment.CenterVertically) { GameIcon(g.pkg, g.label, 38.dp); Spacer(Modifier.width(12.dp)); Column { Say(g.label, style = Type.title, lines = 1); Say("${b.runs.size} de ${Bench.TURNS.size} pasadas", style = Type.small, color = Horizon.Titanium) } }
            Spacer(Modifier.height(10.dp))
            if (!linked) Say("Sin Shizuku, Android no deja medir los FPS de un juego: no hay nada que comparar.", color = Horizon.Warm)
            val next = b.next
            val t = ui.now.tBattery.value ?: Float.NaN
            val hot = b.cooling(t)
            if (b.runs.isEmpty()) Group("Cuánto dura cada pasada", "Con 5 minutos se ve la velocidad; para ver el calor, 10 o más.") { Choice(listOf(3, 5, 10, 15).map { it to "$it min" }, b.minutes, { m -> o.again(g.pkg, "min:$m") }) }
            if (next != null) {
                Say("Sigue: ${next.name}", style = Type.title)
                Say(if (next.id == "none") "Primero, el teléfono como está: LR Gaming solo mide." else next.summary.substringBefore('.') + ".", style = Type.small, color = Horizon.Titanium)
                Spacer(Modifier.height(8.dp))
                if (hot > 0f) Say("Dejalo enfriar ${number(hot, 1)} °C más: así arranca igual que la primera.", style = Type.small, color = Horizon.Warm, modifier = Modifier.padding(bottom = 6.dp))
                Act(if (hot > 0f) "Empezar igual" else "Empezar la pasada", { o.turn(g.pkg, b.minutes) }, enabled = linked && ui.live == null, weight = if (hot > 0f) Weight.PLAIN else Weight.MAIN)
            } else Say("Las cinco pasadas están hechas.", style = Type.title)
            Head("Para que valga")
            Say("El mismo mapa o nivel, los mismos gráficos y el mismo recorrido. Sin cargador, con el mismo brillo y en la misma habitación. Cada pasada cierra el juego, lo abre de nuevo y termina sola: guardá antes tu partida.", style = Type.small, color = Horizon.Titanium)
            if (b.runs.isNotEmpty()) Act("Empezar de cero", { o.again(g.pkg, null) }, weight = Weight.QUIET, tone = Horizon.Titanium)
        }
        Spacer(Modifier.width(30.dp))
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ui.ranking.isEmpty()) {
                Say("Todavía no hay resultados", style = Type.name)
                Say("LR Gaming no dice cuánto mejora un modo hasta medirlo en tu teléfono y en tu juego. Hacé primero la pasada sin LR Gaming, y después una con cada modo: acá van a quedar los FPS, el 1 % más lento, el tiempo por cuadro, la temperatura, el consumo y la memoria, uno al lado del otro.", color = Horizon.Titanium)
            }
            val best = ui.ranking.mapNotNull { it.summary.avgFps }.maxOrNull() ?: 1f
            ui.ranking.forEach { TurnRow(it, best) { g?.let { x -> o.again(x.pkg, it.mode.id) } } }
            if (ui.ranking.any { it.verdict == Mark.BETTER || it.verdict == Mark.WORSE || it.verdict == Mark.SAME }) Say("«Mejor» o «Peor» solo si la diferencia pasa el 3 % y no parece casualidad (se comparan bloques de 5 segundos). Stable FPS se juzga por el 1 % más lento, que es lo que busca, y tiene que pasar el 8 %. «Al final» es cuánto quedó del ritmo del principio. Una pasada por modo es una muestra chica: si un resultado te sorprende, repetila.", style = Type.small, color = Horizon.Dim)
        }
    }
}

@Composable
private fun TurnRow(r: Turn, best: Float, onAgain: () -> Unit) {
    val s = r.summary
    Column(Modifier.fillMaxWidth().clip(LrShapes.medium).background(Horizon.Coal.copy(alpha = 0.82f)).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Say(r.mode.name, style = Type.title, lines = 1); Spacer(Modifier.width(12.dp))
            Tag(r.verdict.title + (r.judged?.takeIf { r.verdict == Mark.BETTER || r.verdict == Mark.WORSE }?.let { " ${if (it > 0) "+" else ""}${it.roundToInt()} %" + if (r.byLow) " en el 1 % lento" else "" } ?: ""), when (r.verdict) { Mark.BETTER -> Horizon.Flare; Mark.WORSE -> Horizon.Alarm; else -> Horizon.Titanium })
            Spacer(Modifier.weight(1f))
            LrIconButton(LrIcons.Trash, "Repetir la pasada de ${r.mode.name}", onAgain, tint = Horizon.Dim)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            @Composable fun n(l: String, v: String) = Column { Figure(v, style = Type.figure); Say(l, style = Type.small, color = Horizon.Titanium, lines = 1) }
            n("FPS", number(s.avgFps)); n("1 % lento", number(s.lowFps)); n("ms por cuadro", number(s.frameMedianMs, 1)); n("Parejo", s.steadiness?.let { "${(it * 100).roundToInt()} %" } ?: "—"); n("Máxima", s.maxTemp?.let { "${number(it, 1)} °C" } ?: "—"); n("Al final", r.held?.let { "${it.roundToInt()} %" } ?: "—"); n("Consumo", s.avgPowerW?.let { "≈ ${number(it, 1)} W" } ?: "—"); n("RAM libre", r.ramFree?.let { "${number(it / 1024f, 1)} GB" } ?: "—"); Spacer(Modifier.width(2.dp))
        }
        Bar((s.avgFps ?: 0f) / best, (s.lowFps ?: 0f) / best)
        if (r.doubts.isNotEmpty()) Say("Ojo: ${r.doubts.joinToString(", ")}.", style = Type.small, color = Horizon.Warm)
    }
}

/** The mean, and inside it the slowest 1 %. */
@Composable
private fun Bar(a: Float, low: Float) = androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp, end = 8.dp).height(5.dp)) {
    val y = size.height / 2
    drawLine(Horizon.Line, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), size.height)
    drawLine(Horizon.Crimson, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width * a.coerceIn(0f, 1f), y), size.height)
    drawLine(Horizon.Rose, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width * low.coerceIn(0f, 1f), y), size.height * 0.4f)
}
