package dev.absolutelr.optimizer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.adaptive.Note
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

private val HOUR = DateTimeFormatter.ofPattern("HH:mm", ES)
private val DAY = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES)

/** One line of the history: something that was changed, several things that were changed together, or something that LR did. */
private class Entry(val at: Long, val key: String, val changes: List<Change> = emptyList(), val note: Note? = null)

/** Everything that was changed from LR, with the value that there was, to go back to it; and what LR did by itself. */
@Composable
fun HistoryPage() {
    val desk = LocalDesk.current
    val all by desk.engine.journal.all.collectAsStateWithLifecycle(); val notes by desk.notes.collectAsStateWithLifecycle()
    var sure by remember { mutableStateOf(false) }; var kind by remember { mutableIntStateOf(0) }
    val zone = remember { ZoneId.systemDefault() }
    val days = remember(all, notes, kind) {
        val changes = if (kind == 2) emptyList() else all.orEmpty().groupBy { if (it.group > 0) "g${it.group}" else "c${it.id}" }.map { (k, l) -> Entry(l.first().at, k, l) }
        val said = if (kind == 1) emptyList() else notes.mapIndexed { i, n -> Entry(n.at, "n${n.at}.$i", note = n) }
        (changes + said).sortedByDescending { it.at }.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
    }
    Sheaf(Page.HISTORY) { list ->
        item("filter") { Chips(listOf("Todo", "Cambios", "Lo que hizo LR"), kind, Modifier.lens(list, "filter"), "tipo") { kind = it } }
        if (all != null && days.isEmpty()) item("none") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                LrText("Todavía no hay nada", style = Lr.type.headline)
                Spacer(Modifier.height(6.dp))
                LrText("Cada ajuste que cambies desde LR queda acá, con el valor anterior para volver. También lo que el motor haga solo.", color = Space.Titanium, textAlign = TextAlign.Center)
            }
        }
        for ((day, entries) in days) {
            item("day $day") { Heading(name(day)) }
            items(entries, key = { it.key }) { e -> if (e.note != null) Did(e.note, Modifier.lens(list, e.key)) else if (e.changes.size == 1) One(e.changes[0], Modifier.lens(list, e.key)) else Together(e.changes, Modifier.lens(list, e.key)) }
        }
        if (days.isNotEmpty()) item("clear") {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                // twice, and not a window: what is lost is only the list. How each thing was before LR is kept apart
                WordButton(if (sure) "Sí, vaciar la lista" else "Vaciar el historial") { if (sure) { desk.engine.journal.clear(); desk.asks.forgetNotes() }; sure = !sure }
            }
        }
    }
}

private fun name(d: LocalDate): String = when (d) {
    LocalDate.now() -> "Hoy"
    LocalDate.now().minusDays(1) -> "Ayer"
    else -> DAY.format(d).replaceFirstChar { it.titlecase(ES) }
}
@Composable private fun time(at: Long): String = remember(at) { HOUR.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())) }

@Composable
private fun Did(n: Note, modifier: Modifier) = Slab(modifier, depth = 5) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
        LrText("${time(n.at)} · ${n.kind.title}", style = Lr.type.caption, color = if (n.kind == Note.Kind.FAULT) Space.Amber else Space.Dim); LrText(n.text, style = Lr.type.label, color = Space.Titanium)
    }
}

/** What a profile, or the engine, moved at once. It goes back at once too. */
@Composable
private fun Together(l: List<Change>, modifier: Modifier) {
    val desk = LocalDesk.current
    val alive = l.count { it.ok && !it.undone && it.undoes == null }; val first = l.first()
    Slab(modifier.testTag("grupo.${first.group}"), depth = if (alive == 0) 5 else 2) {
        Fold(first.by.ifEmpty { "${l.size} cambios" }, "${time(first.at)} · ${l.size} cambios" + if (alive == 0) " · deshecho" else "", tag = "abrir.${first.group}") {
            l.forEach { c -> Line(c.title, if (c.ok) "${c.was} → ${c.now}" else c.why ?: "No se aplicó", if (!c.ok) Space.Amber else if (c.undone) Space.Dim else Space.Ice) }
            if (alive > 0) Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) { WordButton("Deshacer todo", Modifier.testTag("deshacer.${first.group}")) { desk.asks.undo(first.group) } }
        }
    }
}

@Composable
private fun One(c: Change, modifier: Modifier) {
    val desk = LocalDesk.current
    val setting = remember(c.setting) { desk.engine.item(c.setting) as? Setting<*> }
    Slab(modifier.testTag("cambio.${c.id}"), depth = if (c.undone || !c.ok) 5 else 2) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val quiet = c.undone || !c.ok
            Column(Modifier.weight(1f)) {
                LrText(c.title, style = Lr.type.body, color = if (quiet) Space.Titanium else Space.Ice)
                LrText("${c.was} → ${c.now}", style = Lr.type.label, color = if (quiet) Space.Dim else Space.Titanium)
                val at = time(c.at) + c.by.takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty()
                LrText(
                    when { !c.ok -> "$at · ${c.why ?: "No se aplicó."}"; c.undone -> "$at · Deshecho"; c.undoes != null -> "$at · Vuelta atrás, confirmada"; else -> "$at · Confirmado" },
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
