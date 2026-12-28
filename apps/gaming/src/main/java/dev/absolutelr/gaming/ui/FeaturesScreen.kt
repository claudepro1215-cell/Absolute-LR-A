package dev.absolutelr.gaming.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.absolutelr.gaming.feature.Feature
import dev.absolutelr.gaming.feature.State

/** Every function with its state on this phone. What was asked for once says what the phone answered; nothing says that it works without having checked it. */
@Composable
fun FeaturesScreen(ui: Ui, o: Orders) {
    val on = ui.live?.outcomes?.filter { it.good }?.map { it.step.change }?.toSet().orEmpty()
    fun state(f: Feature): State = f.state(ui.allowed.have, ui.answers[f.change]?.first, when (f) { Feature.FPS -> ui.live?.vitals?.fps?.isAvailable == true; Feature.HUD -> ui.live != null && ui.allowed.overlay; Feature.LOAD -> ui.vitals.cpu.isAvailable; Feature.VIVID -> f.change in on || ui.trying; else -> f.change in on })
    val groups = Feature.entries.groupBy { it.group }.entries.toList()
    Row(Modifier.fillMaxSize().padding(LocalEdges.current)) {
        for (side in 0..1) {
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                groups.filterIndexed { i, _ -> if (side == 0) i < 2 else i >= 2 }.forEach { (g, l) ->
                    Head(g, Modifier.padding(top = 0.dp))
                    l.forEach { f ->
                        val s = state(f)
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                Say(f.title, lines = 1)
                                Say(ui.answers[f.change]?.second?.takeIf { it.isNotBlank() && (s == State.UNSUPPORTED || s == State.ERROR || s == State.ACTIVE) } ?: f.about, style = Type.small, color = Horizon.Titanium, lines = 2)
                            }
                            Tag(s.title, when (s) { State.ACTIVE -> Horizon.Flare; State.AVAILABLE -> Horizon.Ice; State.EXPERIMENTAL -> Horizon.Alarm; State.ERROR -> Horizon.Alarm; State.PERMISSION, State.SHIZUKU -> Horizon.Warm; State.UNSUPPORTED -> Horizon.Dim })
                        }
                    }
                    Hairline(Modifier.padding(vertical = 8.dp))
                }
                if (side == 1) {
                    Head("Con root o con un kernel propio", Modifier.padding(top = 0.dp))
                    Say("Frecuencias, voltajes, gobernadores y prioridad de procesos ajenos. LR Gaming no lo intenta ni lo simula: Android no se lo permite a una app, y mal hecho daña el teléfono.", style = Type.small, color = Horizon.Titanium)
                }
            }
            if (side == 0) Spacer(Modifier.width(34.dp))
        }
    }
}
