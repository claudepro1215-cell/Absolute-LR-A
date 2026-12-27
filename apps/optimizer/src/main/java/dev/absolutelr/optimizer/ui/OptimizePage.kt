package dev.absolutelr.optimizer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import dev.absolutelr.adaptive.Mood
import dev.absolutelr.adaptive.Profile
import dev.absolutelr.adaptive.Profiles
import dev.absolutelr.adaptive.Room
import dev.absolutelr.adaptive.Wish
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.Orbit
import dev.absolutelr.design.space.OrbitChoice
import dev.absolutelr.design.space.Space
import dev.absolutelr.design.space.SpaceIcons
import dev.absolutelr.design.space.touchable
import dev.absolutelr.engine.Control
import dev.absolutelr.engine.Setting
import dev.absolutelr.optimizer.work.Choices
import dev.absolutelr.optimizer.work.Moves

/** The profiles, with what each one would really move on this phone before it is put on, and the engine that adapts them. */
@Composable
fun OptimizePage() {
    val desk = LocalDesk.current
    val c by desk.deck.choices.collectAsStateWithLifecycle(); val moods by desk.deck.moods.collectAsStateWithLifecycle(); val live by desk.deck.live.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<String?>(null) }
    Sheaf(Page.OPTIMIZE) { list ->
        part("now", list, depth = 1) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    LrText(title(c.profile), style = Lr.type.title, maxLines = 1)
                    LrText(if (c.profile == null) "El teléfono está como vos lo tenés." else "Puesto ${ago(c.since)}. Lo que muevas a mano queda como lo dejes.", style = Lr.type.caption, color = Space.Titanium)
                }
                if (c.profile != null) { Spacer(Modifier.width(10.dp)); WordButton("Sacar", Modifier.testTag("perfil.sacar")) { desk.asks.profile(null) } }
            }
        }
        item("which") { Heading("Perfiles", Modifier.lens(list, "which")) }
        for (p in Profiles.made + Profiles.custom(emptyMap(), Room.LOW)) part("p.${p.id}", list, depth = if (c.profile == p.id) 0 else 3) {
            Card(p, icon(p.id), on = c.profile == p.id, open = open == p.id, c) { open = if (open == p.id) null else p.id }
        }
        part("engine", list, "LR Adaptativo", depth = 2) {
            Flip("Adaptar solo", "Mira temperatura, batería, memoria y carga, y ajusta el perfil mientras haga falta. Cuando pasa, todo vuelve.", c.adaptive, "adaptar") { on -> desk.asks.choose { it.copy(adaptive = on) } }
            if (c.adaptive) {
                Thin(); Say(if (live) "Mirando en vivo, solo con la pantalla encendida." else "Mira cada ${c.every} minutos, cuando Android lo despierta. Para que responda en segundos, activá el motor en vivo en Automatizaciones.")
                Mood.entries.forEach { m -> Thin(); State(m, m in moods) }
            }
            Thin(); Go("Automatizaciones", "Todo lo que LR puede hacer solo, y qué cuesta", Page.AUTO.icon, tag = "ir.auto") { desk.go(Page.AUTO, it.rect(), null) }
            Thin(); Go("Antes y después", "Qué cambió de verdad con cada perfil", Page.COMPARE.icon, tag = "ir.compare") { desk.go(Page.COMPARE, it.rect(), null) }
        }
        item("why") { Say("Ningún perfil cambia frecuencias, voltajes ni límites térmicos: Android no lo permite sin root. Lo que sí cambian está escrito en cada uno, y se comprueba leyéndolo de nuevo.", Modifier.lens(list, "why")) }
    }
}

internal fun title(id: String?): String = when (id) { null -> "Sin perfil"; Profiles.CUSTOM -> "Personalizado"; else -> Profiles.made.firstOrNull { it.id == id }?.title ?: id }
internal fun icon(id: String) = when (id) { "max" -> LrIcons.Bolt; "balanced" -> SpaceIcons.Scales; "saver" -> SpaceIcons.Cell; "gaming" -> LrIcons.Gamepad; else -> LrIcons.Sliders }

@Composable
private fun State(m: Mood, on: Boolean) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { LrText(m.title, style = Lr.type.label, color = if (on) Space.Ice else Space.Titanium); LrText(m.about, style = Lr.type.caption, color = Space.Dim) }
    if (on) { Spacer(Modifier.width(10.dp)); Tag("Ahora", if (m <= Mood.BATTERY) Space.Amber else Space.Beam) }
}

@Composable
private fun Card(p: Profile, icon: androidx.compose.ui.graphics.vector.ImageVector, on: Boolean, open: Boolean, c: Choices, onOpen: () -> Unit) {
    val desk = LocalDesk.current
    Row(Modifier.fillMaxWidth().testTag("perfil.${p.id}").touchable(said = if (open) "Cerrar" else "Ver qué cambia", onClick = onOpen).heightIn(min = 76.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Orbit(icon, lit = on || open, size = 44.dp); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { LrText(p.title, style = Lr.type.headline); LrText(p.about, style = Lr.type.caption, color = Space.Titanium) }
        if (on) { Spacer(Modifier.width(10.dp)); Tag("Puesto", Space.Beam) }
    }
    if (!open) return
    if (p.id == Profiles.CUSTOM) { Thin(); Editor(c) }
    val moves by produce(p.id, c)
    val m = moves
    Thin()
    if (m == null) { Say("Mirando cómo está el teléfono…"); return }
    if (m.lines.isEmpty()) Say(if (p.id == Profiles.CUSTOM && c.custom.isEmpty()) "Elegí arriba qué querés que cambie." else "Todo lo que pide ya está en su lugar.")
    m.done.forEach { Move(it) }
    if (m.waiting.isNotEmpty()) {
        val need = m.waiting.first().permit!!
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { LrText("Con «${need.title}» también cambiaría", Modifier.weight(1f), style = Lr.type.label, color = Space.Titanium); WordButton("Ver") { desk.ask(need) } }
        m.waiting.forEach { Move(it, dim = true) }
    }
    if (m.same > 0 && m.lines.isNotEmpty()) Say("${m.same} ${if (m.same == 1) "cosa ya está" else "cosas ya están"} como ${if (m.same == 1) "la" else "las"} pide.")
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 14.dp), horizontalArrangement = Arrangement.End) {
        WordButton(if (on) "Volver a aplicar" else "Aplicar", Modifier.testTag("aplicar.${p.id}"), strong = true, enabled = m.done.isNotEmpty() || !on) { desk.asks.profile(p.id) }
    }
}

/** What it would do now. It is asked again when something of the choice, or of the phone, changes. */
@Composable
private fun produce(id: String, c: Choices): androidx.compose.runtime.State<Moves?> {
    val desk = LocalDesk.current
    val out = remember(id) { mutableStateOf<Moves?>(null) }
    val outcome by desk.deck.outcome.collectAsStateWithLifecycle(); val access by desk.deck.access.collectAsStateWithLifecycle()
    LaunchedEffect(id, c.profile, c.custom, outcome, access) { out.value = desk.asks.preview(id) }
    return out
}

@Composable
private fun Move(l: dev.absolutelr.optimizer.work.Line, dim: Boolean = false) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { LrText(l.title, style = Lr.type.label, color = if (dim) Space.Titanium else Space.Ice); LrText(l.why, style = Lr.type.caption, color = Space.Dim) }
    Spacer(Modifier.width(12.dp))
    LrText(listOfNotNull(l.was, l.now).joinToString(" → "), Modifier.width(132.dp), style = Lr.type.label, color = Space.Titanium, textAlign = TextAlign.End)
}

/** Each thing that a profile can move: left alone, or in the way that the person says. Only what this phone has. */
@Composable
private fun Editor(c: Choices) {
    val desk = LocalDesk.current
    val all = remember { Profiles.levers.mapNotNull { desk.engine.item(it) as? Setting<*> } }
    Say("Tocá cada una para elegir. Lo que dejes en «No tocar» queda como lo tenés.")
    all.forEachIndexed { i, s ->
        val live by remember(s) { desk.engine.live(s) }.collectAsStateWithLifecycle()
        if (!live.here) return@forEachIndexed
        if (i > 0) Thin()
        val now = c.custom[s.id]
        Fold(s.title, s.note, value = when (now) { null -> "No tocar"; Wish.TOP -> "Al máximo"; else -> desk.engine.words(s.id, now) ?: now }, tag = "pieza.${s.id}") {
            val options = remember(s) { options(s) }
            val at = options.indexOfFirst { (v, _) -> if (v == null || now == null) v == now else v == now || desk.engine.same(s.id, v, now) }
            Box(Modifier.padding(horizontal = 12.dp)) { Chips(options.map { it.second }, at, tag = "opcion.${s.id}") { n -> val v = options[n].first; desk.asks.choose { it.copy(custom = if (v == null) it.custom - s.id else it.custom + (s.id to v)) } } }
        }
    }
    Spacer(Modifier.height(6.dp)); LrText("Si falta memoria, con «Hacer lugar» activado", Modifier.padding(horizontal = 16.dp), style = Lr.type.caption, color = Space.Dim); Spacer(Modifier.height(6.dp))
    OrbitChoice(listOf("Solo si es baja", "Si es justa"), if (c.customRoom == Room.TIGHT) 1 else 0, { n -> desk.asks.choose { it.copy(customRoom = if (n == 1) Room.TIGHT else Room.LOW) } }, Modifier.padding(horizontal = 12.dp))
    Spacer(Modifier.height(10.dp))
}

/** Its values as the history keeps them, each one with its words. The first one is not to touch it. */
@Suppress("UNCHECKED_CAST")
private fun <T : Any> options(s: Setting<T>): List<Pair<String?, String>> {
    val none = listOf<Pair<String?, String>>(null to "No tocar")
    return when (val k = s.control) {
        is Control.Switch -> none + listOf("1" to "Activado", "0" to "Desactivado")
        is Control.Pick<*> -> none + k.options().map { s.code.pack(it.value as T) to it.title }
        else -> none
    }
}
