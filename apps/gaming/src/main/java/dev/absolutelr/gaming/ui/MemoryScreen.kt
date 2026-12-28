package dev.absolutelr.gaming.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.lrPressable
import dev.absolutelr.gaming.memory.AppCard
import dev.absolutelr.gaming.memory.AppLoad
import dev.absolutelr.gaming.memory.Kind
import dev.absolutelr.gaming.profile.Need
import java.text.Normalizer

/** The apps that LR Gaming never closes, holds back nor counts when it makes room. It is the same in every mode, Extreme included. */
@Composable
fun MemoryScreen(ui: Ui, o: Orders) {
    val linked = Need.LINK in ui.allowed.have
    Row(Modifier.fillMaxSize().padding(LocalEdges.current)) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Say("Memory Exceptions", style = Type.place, lines = 1)
            Spacer(Modifier.height(8.dp))
            Exceptions(ui, o, ui.keep, null, o::keep)
        }
        Spacer(Modifier.width(30.dp))
        Column(Modifier.width(276.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
            val v = ui.vitals
            Head("Memoria ahora", Modifier.padding(top = 0.dp))
            Datum("Libre", v.ramFree, v.ramFree.value?.let { gb(it) }, share = v.ramTotal.value?.let { t -> v.ramFree.value?.toFloat()?.div(t) }, suffix = v.ramTotal.value?.let { "de ${gb(it)}" })
            Spacer(Modifier.height(6.dp))
            Act(if (ui.clearing) "Liberando" else "Liberar memoria ahora", o::clear, enabled = linked && !ui.clearing, weight = Weight.MAIN)
            Say(if (linked) "Cierra las apps en espera que no protegiste y dice cuánto se ganó de verdad. Si sobra memoria, no cambia nada en el juego." else "Android no deja que una app cierre a otra: hace falta Shizuku.", style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(top = 6.dp))
            Head("Qué quiere decir proteger")
            Say("LR Gaming no la cierra, no la frena y no la incluye en ninguna limpieza, en ningún modo. Tampoco al pasar de un modo a otro.", style = Type.small, color = Horizon.Titanium)
            Say("Lo que LR no puede impedir es que la cierre Android: con muy poca memoria, el sistema elige solo. Para eso, bloqueala también en Recientes de HyperOS y dale batería sin restricciones.", style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(top = 6.dp))
            val locked = ui.locked.filter { k -> ui.apps?.any { it.pkg == k } == true }
            if (locked.isNotEmpty()) {
                Head("Bloqueadas en HyperOS")
                Say(locked.joinToString(", ") { k -> ui.apps?.firstOrNull { it.pkg == k }?.label ?: k }, style = Type.small, color = Horizon.Titanium)
                val rest = locked.filter { it !in ui.keep }
                if (rest.isNotEmpty()) Act("Protegerlas también acá", { o.keep(rest, true) }, weight = Weight.QUIET) else Say("Ya están todas protegidas acá.", style = Type.small, color = Horizon.Dim)
            }
        }
    }
}

private enum class Sift(val title: String) { ALL("Todas"), KEPT("Protegidas"), LOOSE("Optimizables"), RUNNING("Abiertas ahora") }

private fun plain(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}"), "")

/** The list with its search. The same for the exceptions of all the phone and for the ones of a single game. */
@Composable
fun Exceptions(ui: Ui, o: Orders, kept: Set<String>, title: String?, onKeep: (Collection<String>, Boolean) -> Unit, onBack: (() -> Unit)? = null) {
    var word by remember { mutableStateOf("") }
    var sift by remember { mutableStateOf(Sift.ALL) }
    var picking by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    val all = ui.apps
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) { Act("Volver", onBack, icon = LrIcons.ChevronLeft); Spacer(Modifier.width(8.dp)) }
            Field(word, { word = it }, "Buscar una app", Modifier.weight(1f), LrIcons.Search)
            Spacer(Modifier.width(8.dp))
            Act(if (picking) "Cancelar" else "Elegir varias", { picking = !picking; picked = emptySet() })
        }
        if (title != null) Say(title, style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            Choice(Sift.entries.map { s -> s to when (s) { Sift.KEPT -> "${s.title} ${kept.size}"; else -> s.title } }, sift, { sift = it })
            if (picking) { Spacer(Modifier.width(8.dp)); Act("Proteger ${picked.size}", { onKeep(picked, true); picking = false }, enabled = picked.isNotEmpty(), weight = Weight.MAIN); Spacer(Modifier.width(6.dp)); Act("Quitar ${picked.size}", { onKeep(picked, false); picking = false }, enabled = picked.isNotEmpty()) }
        }
        if (all == null) { Say("Leyendo las apps instaladas", color = Horizon.Titanium); return@Column }
        val key = plain(word.trim())
        val shown = all.filter { a -> !a.vital && (key.isEmpty() || plain(a.label).contains(key) || a.pkg.contains(key)) && when (sift) { Sift.ALL -> true; Sift.KEPT -> a.pkg in kept; Sift.LOOSE -> a.pkg !in kept; Sift.RUNNING -> a.pkg in ui.loads } }
            .let { l -> if (sift == Sift.RUNNING) l.sortedByDescending { ui.loads[it.pkg]?.own ?: 0 } else l }
        val hint = if (key.isEmpty() && sift == Sift.ALL && !picking) all.filter { !it.vital && it.pkg !in kept && (it.kind == Kind.CHAT || it.kind == Kind.MUSIC) } else emptyList()
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
            if (hint.isNotEmpty()) item("hint") {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(LrShapes.medium).background(Horizon.Coal.copy(alpha = 0.9f)).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Say("Mensajería y música sin proteger", style = Type.label); Say(hint.joinToString(", ") { it.label }, style = Type.small, color = Horizon.Titanium, lines = 2) }
                    Act(if (hint.size == 1) "Protegerla" else "Proteger las ${hint.size}", { onKeep(hint.map { it.pkg }, true) }, weight = Weight.QUIET)
                }
            }
            if (shown.isEmpty()) item("none") { Say(when { key.isNotEmpty() -> "Ninguna app se llama así"; sift == Sift.KEPT -> "Todavía no protegiste ninguna"; sift == Sift.RUNNING -> if (Need.LINK in ui.allowed.have) "Nada abierto además del sistema" else "Para ver qué está abierto hace falta Shizuku"; else -> "No hay apps" }, color = Horizon.Titanium, modifier = Modifier.padding(vertical = 14.dp)) }
            items(shown, key = { it.pkg }) { a -> AppRow(a, a.pkg in kept, ui.loads[a.pkg], if (picking) a.pkg in picked else null, a.pkg in ui.locked) { if (picking) picked = if (a.pkg in picked) picked - a.pkg else picked + a.pkg else onKeep(listOf(a.pkg), a.pkg !in kept) } }
            if (sift == Sift.ALL && key.isEmpty()) item("vital") { Say("No se listan ${all.count { it.vital }} que LR nunca toca: el teclado, el inicio, el teléfono, los mensajes, los servicios de Google y de Xiaomi, y las apps de LR.", style = Type.small, color = Horizon.Dim, modifier = Modifier.padding(top = 10.dp)) }
        }
    }
}

@Composable
private fun AppRow(a: AppCard, on: Boolean, load: AppLoad?, picked: Boolean?, locked: Boolean, onTouch: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { toggleableState = ToggleableState(picked ?: on) }.lrPressable(role = if (picked != null) Role.Checkbox else Role.Switch, onClick = onTouch).padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picked != null) { Box(Modifier.size(22.dp).clip(LrShapes.small).background(if (picked) Horizon.Crimson else Horizon.CoalHigh), contentAlignment = Alignment.Center) { if (picked) LrIcon(LrIcons.Check, tint = Horizon.Ice, size = 15.dp) }; Spacer(Modifier.width(12.dp)) }
        GameIcon(a.pkg, a.label, 38.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Say(a.label, lines = 1)
            Say(listOfNotNull(if (on) "Protegida" else "Optimizable", a.kind.title.ifEmpty { null }, load?.let { "${it.mb} MB, ${if (it.idle) "en espera" else if (it.behind) "trabajando atrás" else "en uso"}" }, if (locked) "bloqueada en HyperOS" else null).joinToString(", "), style = Type.small, color = if (on) Horizon.Flare else Horizon.Titanium, lines = 1)
        }
        if (picked == null) Box(Modifier.padding(start = 10.dp)) { SwitchFace(on) }
    }
}
