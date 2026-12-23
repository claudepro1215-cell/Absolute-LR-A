package dev.absolutelr.gaming.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.gaming.lab.LabKind
import dev.absolutelr.gaming.lab.LabResult
import dev.absolutelr.gaming.overlay.HudText
import kotlin.math.roundToInt

/** How long the phone holds its best: the question that a game of one hour asks, answered in a few minutes. */
@Composable
fun LabScreen(ui: Ui, o: Orders) {
    val lab = ui.lab
    var kind by remember { mutableStateOf(LabKind.GPU) }
    var minutes by remember { mutableIntStateOf(3) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pose = Place.LAB.pose
        val r = maxHeight * pose.shadow
        val side = maxWidth * 0.34f
        // the result goes to the core
        Box(Modifier.offset(maxWidth * pose.cx - r, maxHeight * pose.cy - r).size(r * 2), contentAlignment = Alignment.Center) {
            Column(Modifier.offset(y = (-26).dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val res = lab.result
                when {
                    lab.running != null -> { Figure(lab.series.lastOrNull()?.let { score(it) } ?: "—", style = Type.big); Say(HudText.clock((lab.total - lab.series.size).coerceAtLeast(0)), style = Type.label, color = Horizon.Electric) }
                    res != null -> { Figure("${(res.kept * 100).roundToInt()} %", style = Type.huge.copy(fontSize = Type.huge.fontSize * 0.7f, lineHeight = Type.huge.lineHeight * 0.7f)); Say("se mantuvo", color = Horizon.Titanium) }
                }
            }
        }
        Row(Modifier.fillMaxSize().padding(LocalEdges.current)) {
            Column(Modifier.width(side).fillMaxHeight().verticalScroll(rememberScrollState())) {
                Say("Laboratorio", style = Type.place)
                Say("Exige el teléfono al máximo y mide cuánto rendimiento conserva cuando se calienta. Sirve para comparar tu teléfono con él mismo: con y sin funda, cargando o no, antes y después de una actualización.", color = Horizon.Titanium, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(12.dp))
                if (lab.running == null) {
                    Choice(LabKind.entries.map { it to it.title }, kind, { kind = it })
                    Spacer(Modifier.height(8.dp))
                    Choice(listOf(1 to "1 min", 3 to "3 min", 10 to "10 min"), minutes, { minutes = it })
                    Spacer(Modifier.height(12.dp))
                    Act("Empezar la prueba", { o.lab(kind, minutes) }, weight = Weight.MAIN, enabled = ui.live == null)
                    Say(if (ui.live != null) "Terminá la sesión de juego para poder medir." else "El teléfono se va a calentar. Si Android declara calor severo, la prueba se detiene sola.", style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(top = 8.dp))
                } else {
                    Say("Midiendo la ${lab.running.title}", style = Type.title)
                    Say("En ${lab.running.unit}.", color = Horizon.Titanium)
                    lab.temp?.let { Say("Batería a ${number(it, 1)} °C", color = Horizon.Titanium) }
                    Spacer(Modifier.height(10.dp))
                    Act("Detener", o::stopLab, icon = Glyphs.Stop)
                }
                lab.problem?.let { Say(it, color = Horizon.Warm, modifier = Modifier.padding(top = 8.dp)) }
                if (lab.history.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Say("Pruebas anteriores", style = Type.title)
                    lab.history.forEach { h -> Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) { Say("${h.kind.title}, ${span(h.seconds.toLong())}", modifier = Modifier.weight(1f), lines = 1); Say(day(h.at), style = Type.small, color = Horizon.Dim, lines = 1, modifier = Modifier.weight(1f)); Figure("${(h.kept * 100).roundToInt()} %") } }
                }
            }
            Spacer(Modifier.width(30.dp))
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
                val res = lab.result
                if (res != null && lab.running == null) { Say(verdict(res), style = Type.title); Say(detail(res), color = Horizon.Titanium) }
                if (lab.series.size > 2) {
                    Trace(lab.series, Modifier.fillMaxWidth().height(66.dp).padding(top = 8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Say("0:00", style = Type.small, color = Horizon.Dim); Say(HudText.clock(lab.series.size), style = Type.small, color = Horizon.Dim) }
                } else if (lab.running == null && res == null) Row(verticalAlignment = Alignment.CenterVertically) { LrIcon(LrIcons.Info, tint = Horizon.Dim, size = 18.dp); Spacer(Modifier.width(8.dp)); Say("La GPU traza la luz alrededor del agujero: la misma cuenta que lo dibuja, sin parar.", style = Type.small, color = Horizon.Titanium) }
            }
        }
    }
}

/** With a decimal when it is small: from 6 to 5 could be half a point or a point and a half. */
private fun score(v: Float) = number(v, if (v < 20f) 1 else 0)

private fun verdict(r: LabResult) = when {
    r.stopped -> "Se detuvo por calor a los ${span(r.seconds.toLong())}"
    r.kept >= 0.95f -> "Sostiene su rendimiento"
    r.kept >= 0.80f -> "Pierde algo al calentarse"
    else -> "Se frena bastante con el calor"
}

private fun detail(r: LabResult): String {
    val temp = if (r.fromC != null && r.toC != null) " La batería pasó de ${number(r.fromC, 1)} a ${number(r.toC, 1)} °C." else ""
    return "Empezó en ${score(r.first)} y terminó en ${score(r.last)} ${r.kind.unit}.$temp"
}
