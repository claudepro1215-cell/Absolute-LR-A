package dev.absolutelr.optimizer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.Orbit
import dev.absolutelr.design.space.Slab
import dev.absolutelr.design.space.Space
import dev.absolutelr.design.space.SpaceIcons
import dev.absolutelr.design.space.touchable
import dev.absolutelr.engine.Door
import dev.absolutelr.engine.Place
import dev.absolutelr.engine.Setting

/** What is changed the most, without opening anything else. */
private val HAND = listOf("screen.brightness", "sound.media", "sound.mode")

/** The places of the phone that Android does not let any app change: LR opens the exact screen. All of what the catalogue has of each one is in it. */
private val PLACES: List<Pair<Place, ImageVector>> = listOf(Place.NETWORK to SpaceIcons.Waves, Place.BATTERY to SpaceIcons.Cell, Place.APPS to SpaceIcons.Squares, Place.PRIVACY to SpaceIcons.Shield, Place.SYSTEM to SpaceIcons.Handset)

/** The app that LR Settings was. Everything that it did is on this page. */
val PAST = listOf("dev.absolutelr.settings", "dev.absolutelr.settings.prueba")

/** LR Settings, inside of LR Optimizer: the settings with their controls, and the way to each screen of the phone, by its name. */
@Composable
fun SettingsPage() {
    val desk = LocalDesk.current
    val routes by desk.engine.routes.collectAsStateWithLifecycle(); val apps by desk.deck.apps.collectAsStateWithLifecycle()
    Sheaf(Page.SETTINGS, end = {
        val spot = remember { Spot() }
        IconSpot(SpaceIcons.Look, "Buscar un ajuste", Modifier.spot(spot)) { desk.go(Page.SEARCH, spot.rect(), null) }
    }) { list ->
        item("hand") { Column(Modifier.lens(list, "hand")) { Missing(desk.engine, Permit.WRITE); Slab(Modifier.testTag("parte.hand"), 0) { Items(HAND) } } }
        part("pages", list, depth = 1) {
            Way(Page.SCREEN, listOf(now("screen.timeout")?.let { if (it == "Nunca") "No se apaga sola" else "Se apaga en $it" }, now("screen.rotation", "gira sola" to "no gira"), now("screen.font")?.let { "letra ${it.lowercase()}" })); Thin(66.dp)
            Way(Page.SOUND, listOf(now("sound.ring")?.let { "Llamadas $it" }, now("sound.quiet", "No molestar" to null), "tonos")); Thin(66.dp)
            Way(Page.FLOW); Thin(66.dp); Way(Page.BATTERY); Thin(66.dp); Way(Page.ADVANCED)
        }
        part("places", list, "En ${desk.settings}", depth = 2) {
            PLACES.forEachIndexed { i, (place, icon) ->
                val doors = remember(routes) { desk.engine.of(place).filter { it is Door && (routes == null || routes!!.containsKey(it.id)) } }
                if (i > 0) Thin(66.dp)
                // the first one is the whole of the place: it goes at the end, with a name that says so
                val own = doors.filter { it.id != place.name.lowercase() && it.id != "settings" }
                Fold(place.title, own.take(if (own.size == 4) 4 else 3).joinToString { it.title } + if (own.size > 4) " y ${own.size - 3} más" else "", icon = icon, tag = "lugar.${place.name.lowercase()}") {
                    (own + doors.filter { it.id == place.name.lowercase() }).forEach { ItemRow(it, name = if (it.id == place.name.lowercase()) "Todo ${place.title}" else null) }
                }
            }
            Say("Estos los cambia solo el teléfono: Android no deja que otra app lo haga. LR abre la pantalla exacta.")
        }
        part("lr", list, depth = 3) {
            Way(Page.PHONE); Thin(66.dp); Way(Page.HISTORY); Thin(66.dp)
            Go("LR Settings en el panel de Android", "Un botón al lado de los de Wi‑Fi y Bluetooth, para entrar desde cualquier lado", SpaceIcons.Press, tag = "panel") { desk.asks.addTile() }
            PAST.mapNotNull { apps[it] }.forEach { a ->
                Thin()
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp).testTag("anterior"), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { LrText("${a.title}, la app de antes", style = Lr.type.body); LrText("Todo lo que hacía está en esta página. Su historial se va con ella: si querés deshacer algo que cambiaste ahí, hacelo antes.", style = Lr.type.caption, color = Space.Dim) }
                    Spacer(Modifier.padding(start = 10.dp)); WordButton("Quitar", Modifier.testTag("anterior.quitar")) { desk.asks.remove(a.pkg) }
                }
            }
        }
        item("all") { Box(Modifier.fillMaxWidth().lens(list, "all").padding(top = 4.dp), contentAlignment = Alignment.Center) { WordButton("Abrir ${desk.settings}", Modifier.testTag("originales")) { desk.engine.item("settings")?.let { desk.open(it.official) } } } }
    }
}

@Composable
private fun Way(page: Page, said: List<String?> = emptyList()) {
    val desk = LocalDesk.current
    Go(page.title, said.filterNotNull().joinToString(" · ").replaceFirstChar { it.titlecase(ES) }.ifEmpty { page.about }, page.icon, tag = "ir.${page.name.lowercase()}") { desk.go(page, it.rect(), null) }
}

/** How a setting is right now, in words. [name]: what to say when it is on, and when it is off. */
@Composable
internal fun now(id: String, name: Pair<String?, String?>? = null): String? {
    val desk = LocalDesk.current
    val s = remember(id) { desk.engine.item(id) as? Setting<*> } ?: return null
    val live by remember(s) { desk.engine.live(s) }.collectAsStateWithLifecycle()
    val text = live.text ?: return null
    return if (name != null) (if (live.value == true) name.first else name.second) else text
}

/** The way into LR Settings that is always there, at the end of the bar of every page that is not already inside of it. */
@Composable
internal fun Cog() {
    val desk = LocalDesk.current; val spot = remember { Spot() }
    IconSpot(SpaceIcons.Gear, "LR Settings", Modifier.spot(spot), "a.settings") { desk.go(Page.SETTINGS, spot.rect(), null) }
}

/** LR Settings on the start: how the phone is set, and a touch away from each part. */
@Composable
internal fun SettingsCard(modifier: Modifier) {
    val desk = LocalDesk.current
    val said = listOfNotNull(now("screen.brightness")?.let { "Brillo $it" }, now("sound.media")?.let { "Multimedia $it" }, now("sound.mode")).joinToString(" · ")
    Slab(modifier.testTag("lr.settings"), depth = 1) {
        Go(Page.SETTINGS.title, said.ifEmpty { Page.SETTINGS.about }, Page.SETTINGS.icon, tag = "ir.settings") { desk.go(Page.SETTINGS, it.rect(), null) }
        Thin()
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp)) {
            for ((page, name) in listOf(Page.SCREEN to "Pantalla", Page.SOUND to "Sonido", Page.FLOW to "Fluidez", Page.BATTERY to "Batería")) {
                val spot = remember { Spot() }
                Column(Modifier.weight(1f).spot(spot).touchable { desk.go(page, spot.rect(), null) }.padding(vertical = 6.dp).testTag("atajo.${page.name.lowercase()}"), horizontalAlignment = Alignment.CenterHorizontally) {
                    Orbit(page.icon, size = 40.dp); Spacer(Modifier.height(6.dp)); LrText(name, style = Lr.type.caption, color = Space.Titanium, maxLines = 1)
                }
            }
        }
    }
}
