package dev.absolutelr.optimizer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.Seam
import dev.absolutelr.design.space.Slab
import dev.absolutelr.design.space.Space
import dev.absolutelr.design.space.SpaceIcons
import dev.absolutelr.engine.Door
import dev.absolutelr.engine.Engine
import dev.absolutelr.engine.Place
import dev.absolutelr.engine.Setting

/** How the things of a page are put together. What is not named here goes at the end, so nothing of the catalogue can be forgotten. */
private class Group(val title: String?, vararg val ids: String)

private val SCREEN = listOf(
    Group(null, "screen.brightness", "screen.auto"),
    Group(null, "screen.timeout", "screen.font", "screen.rotation"),
    Group("puertas", "screen.dark", "screen.rate", "screen.night", "screen.saver", "screen.more"),
    Group("Esta pantalla", "screen.size", "screen.hdr"),
)
private val SOUND = listOf(
    Group(null, "sound.media", "sound.ring", "sound.notice", "sound.alarm", "sound.call"),
    Group(null, "sound.mode", "sound.quiet"),
    Group("Tonos", "sound.tone.ring", "sound.tone.notice", "sound.tone.alarm", "sound.touch"),
    Group("puertas", "sound.more"),
    Group("Ahora", "sound.output"),
)

/** Pantalla or Sonido: the catalogue, in order. */
@Composable
fun PlacePage(layer: Layer) {
    val desk = LocalDesk.current
    val screen = layer.page == Page.SCREEN
    val place = if (screen) Place.SCREEN else Place.SOUND
    val groups = if (screen) SCREEN else SOUND
    val routes by desk.engine.routes.collectAsStateWithLifecycle()
    val shown = remember(routes) {
        val named = groups.flatMap { it.ids.toList() }.toSet()
        // a door that this phone does not have is not drawn
        fun here(id: String) = desk.engine.item(id)?.takeIf { it !is Door || routes == null || routes!!.containsKey(id) }
        groups.map { g -> g.title to g.ids.mapNotNull(::here) } + (null to desk.engine.of(place).filter { it.id !in named })
    }.filter { it.second.isNotEmpty() }
    val list = rememberLazyListState()
    LaunchedEffect(layer.focus) {
        val at = shown.indexOfFirst { g -> g.second.any { it.id == layer.focus } }
        if (at > 0) list.scrollToItem(at)
    }

    Box(Modifier.fillMaxSize().testTag("pagina.${layer.page.name.lowercase()}")) {
        PageList(list) {
            shown.forEachIndexed { g, (title, items) ->
                item(g) {
                    Column(Modifier.lens(list, g)) {
                        if (g == 0) Missing(desk.engine, items.filterIsInstance<Setting<*>>().firstNotNullOfOrNull { it.always } ?: if (screen) Permit.WRITE else null)
                        if (title != null) { Heading(if (title == "puertas") "En ${desk.settings}" else title); Spacer(Modifier.height(6.dp)) }
                        Slab(depth = g + 1) {
                            items.forEachIndexed { i, item ->
                                if (i > 0) Seam(Modifier.padding(horizontal = 16.dp))
                                ItemRow(item, lit = item.id == layer.focus)
                            }
                        }
                    }
                }
            }
        }
        Bar(layer.page.title, desk.back, solid = true) {
            val spot = remember { Spot() }
            IconSpot(SpaceIcons.Look, "Buscar un ajuste", Modifier.spot(spot)) { desk.go(Page.SEARCH, spot.rect(), null) }
        }
    }
}

/** Said once, at the top, and not in each one of the controls that wait for it. */
@Composable
internal fun Missing(engine: Engine, p: Permit?) {
    if (p == null) return
    val desk = LocalDesk.current
    val one = remember(p) { engine.items.filterIsInstance<Setting<*>>().firstOrNull { it.always == p } } ?: return
    val live by remember(one) { engine.live(one) }.collectAsStateWithLifecycle()
    if (live.missing == null) return
    Slab(Modifier.padding(bottom = 12.dp), depth = 0) {
        Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp).testTag("falta"), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                LrText("Falta un permiso", style = Lr.type.body)
                LrText("Sin él, Android no deja cambiar esto desde acá.", style = Lr.type.caption, color = Space.Titanium)
            }
            Spacer(Modifier.width(10.dp))
            WordButton("Ver", strong = true) { desk.ask(p) }
        }
    }
}
