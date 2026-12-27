package dev.absolutelr.optimizer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.Slab
import dev.absolutelr.design.space.Space
import dev.absolutelr.engine.Phase
import dev.absolutelr.engine.Setting
import dev.absolutelr.settingsdata.Change
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ES = Locale("es", "AR")
private val HOUR = DateTimeFormatter.ofPattern("HH:mm", ES)
private val DAY = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES)

/** Everything that was changed from LR, with the value that there was, to go back to it. */
@Composable
fun HistoryPage() {
    val desk = LocalDesk.current
    val all by desk.engine.journal.all.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    var sure by remember { mutableStateOf(false) }
    val zone = remember { ZoneId.systemDefault() }
    val days = remember(all) { all.orEmpty().groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() } }

    Box(Modifier.fillMaxSize().testTag("pagina.history")) {
        PageList(list) {
            if (all?.isEmpty() == true) item("none") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    LrText("Todavía no cambiaste nada", style = Lr.type.headline)
                    Spacer(Modifier.height(6.dp))
                    LrText("Cada ajuste que cambies desde LR queda acá, con el valor anterior para volver.", color = Space.Titanium, textAlign = TextAlign.Center)
                }
            }
            for ((day, changes) in days) {
                item("day $day") { Heading(name(day)) }
                items(changes, key = { it.id }) { c -> Entry(c, Modifier.lens(list, c.id)) }
            }
            if (!all.isNullOrEmpty()) item("clear") {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    // twice, and not a window: what is lost is only the list, the settings stay as they are
                    WordButton(if (sure) "Sí, vaciar la lista" else "Vaciar el historial") { if (sure) desk.engine.journal.clear(); sure = !sure }
                }
            }
        }
        Bar("Historial", desk.back, solid = true)
    }
}

private fun name(d: LocalDate): String = when (d) {
    LocalDate.now() -> "Hoy"
    LocalDate.now().minusDays(1) -> "Ayer"
    else -> DAY.format(d).replaceFirstChar { it.titlecase(ES) }
}

@Composable
private fun Entry(c: Change, modifier: Modifier) {
    val desk = LocalDesk.current
    val setting = remember(c.setting) { desk.engine.item(c.setting) as? Setting<*> }
    Slab(modifier.testTag("cambio.${c.id}"), depth = if (c.undone || !c.ok) 5 else 2) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val quiet = c.undone || !c.ok
            Column(Modifier.weight(1f)) {
                LrText(c.title, style = Lr.type.body, color = if (quiet) Space.Titanium else Space.Ice)
                LrText("${c.was} → ${c.now}", style = Lr.type.label, color = if (quiet) Space.Dim else Space.Titanium)
                val time = remember(c.at) { HOUR.format(Instant.ofEpochMilli(c.at).atZone(ZoneId.systemDefault())) }
                LrText(
                    when { !c.ok -> "$time · ${c.why ?: "No se aplicó."}"; c.undone -> "$time · Deshecho"; c.undoes != null -> "$time · Vuelta atrás, confirmada"; else -> "$time · Confirmado" },
                    style = Lr.type.caption, color = if (!c.ok) Space.Amber else Space.Dim,
                )
            }
            if (setting != null && !quiet) Back(setting, c)
        }
    }
}

@Composable
private fun Back(s: Setting<*>, c: Change) {
    val desk = LocalDesk.current
    val live by remember(s) { desk.engine.live(s) }.collectAsStateWithLifecycle()
    val same = live.text == c.was
    WordButton(if (same) "Ya está así" else "Volver a ${c.was}", Modifier.padding(start = 10.dp).testTag("volver.${c.id}"), enabled = !same && live.phase == Phase.STILL) { desk.engine.undo(c)?.let(desk.ask) }
}
