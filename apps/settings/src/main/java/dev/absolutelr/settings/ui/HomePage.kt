package dev.absolutelr.settings.ui

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.capabilities.Handset
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.Orbit
import dev.absolutelr.design.space.Seam
import dev.absolutelr.design.space.Slab
import dev.absolutelr.design.space.Space
import dev.absolutelr.design.space.SpaceIcons
import dev.absolutelr.design.space.touchable
import dev.absolutelr.engine.Place
import dev.absolutelr.engine.Setting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private val RANGE = 204.dp

/** The start: the hole, what LR changes by itself, the last thing that was changed, and the doors to the rest of the phone. */
@Composable
fun HomePage(list: LazyListState, handset: Handset, onMove: (Float) -> Unit) {
    val desk = LocalDesk.current
    val h = LocalHorizon.current
    val range = with(LocalDensity.current) { RANGE.toPx() }
    // half open is not a place to stay: it ends whole or in a line
    LaunchedEffect(list, range) {
        snapshotFlow { list.isScrollInProgress }.collect { moving ->
            val at = list.firstVisibleItemScrollOffset.toFloat()
            if (!moving && list.firstVisibleItemIndex == 0 && at > 1f && at < range - 1f) try {
                list.animateScrollBy(if (at > range * 0.45f) range - at else -at)
            } catch (_: CancellationException) { currentCoroutineContext().ensureActive() } // the finger came back
        }
    }
    val drag = remember(onMove) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (consumed.y != 0f) onMove((-consumed.y / 900f).coerceIn(-0.25f, 0.25f)); return Offset.Zero }
        }
    }
    val last by desk.engine.journal.all.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize().nestedScroll(drag).testTag("inicio")) {
        PageList(list, more = 104.dp) {
            item("hole") { Spacer(Modifier.height(h.hole - 30.dp)) }
            item("screen") { Big("screen", SpaceIcons.Sun, Page.SCREEN, Modifier.lens(list, "screen"), 0, listOf("screen.brightness", "screen.timeout", "screen.rotation"), listOf(null, null, "Gira" to "Fija")) }
            item("sound") { Big("sound", SpaceIcons.Speaker, Page.SOUND, Modifier.lens(list, "sound"), 1, listOf("sound.media", "sound.mode", "sound.quiet"), listOf("Multimedia", null, "No molestar" to null)) }
            val change = last?.firstOrNull { it.ok && !it.undone && it.undoes == null }
            if (change != null) item("last") {
                Slab(Modifier.lens(list, "last"), depth = 2) {
                    val spot = remember { Spot() }
                    Row(Modifier.fillMaxWidth().spot(spot).touchable(said = "Ver el historial") { desk.go(Page.HISTORY, spot.rect(), null) }.heightIn(min = 64.dp).padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp).testTag("ultimo"), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            LrText("Último cambio", style = Lr.type.caption, color = Space.Dim)
                            LrText("${change.title}: ${change.was} → ${change.now}", style = Lr.type.label, maxLines = 2)
                        }
                        Spacer(Modifier.width(8.dp))
                        WordButton("Deshacer", Modifier.testTag("deshacer")) { desk.engine.undo(change)?.let(desk.ask) }
                    }
                }
            }
            item("rest") {
                Column(Modifier.lens(list, "rest")) {
                    Heading("En ${desk.settings}")
                    Spacer(Modifier.height(6.dp))
                    Slab(depth = 4) {
                        DOORS.forEachIndexed { i, (place, icon) ->
                            if (i > 0) Seam(Modifier.padding(start = 66.dp))
                            Way(place, icon)
                        }
                    }
                }
            }
            item("phone") {
                Slab(Modifier.lens(list, "phone"), depth = 5) {
                    val spot = remember { Spot() }
                    Row(Modifier.fillMaxWidth().spot(spot).touchable { desk.go(Page.PHONE, spot.rect(), null) }.heightIn(min = 66.dp).padding(horizontal = 14.dp, vertical = 10.dp).testTag("telefono"), verticalAlignment = Alignment.CenterVertically) {
                        Orbit(SpaceIcons.Map, size = 40.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            LrText("Este teléfono", style = Lr.type.body)
                            LrText("Qué se puede cambiar, permisos y pruebas", style = Lr.type.caption, color = Space.Dim)
                        }
                    }
                }
            }
            item("all") {
                Box(Modifier.fillMaxWidth().lens(list, "all").padding(top = 4.dp), contentAlignment = Alignment.Center) {
                    WordButton("Abrir ${desk.settings}", Modifier.testTag("originales")) { desk.engine.item("settings")?.let { desk.open(it.official) } }
                }
            }
        }
        Bar("LR Settings", null, solid = false) {
            val spot = remember { Spot() }
            IconSpot(SpaceIcons.Trail, "Historial de cambios", Modifier.spot(spot), "historial") { desk.go(Page.HISTORY, spot.rect(), null) }
        }
        SearchPill(Modifier.align(Alignment.BottomCenter))
    }
}

private val DOORS: List<Pair<Place, ImageVector>> = listOf(Place.NETWORK to SpaceIcons.Waves, Place.BATTERY to SpaceIcons.Cell, Place.APPS to SpaceIcons.Squares, Place.PRIVACY to SpaceIcons.Shield, Place.SYSTEM to SpaceIcons.Handset)

/** One of the pages of LR, with how it is right now. [names]: a word before the value, or what to say when it is on and off. */
@Composable
private fun Big(id: String, icon: ImageVector, page: Page, modifier: Modifier, depth: Int, shown: List<String>, names: List<Any?>) {
    val desk = LocalDesk.current
    val spot = remember { Spot() }
    Slab(modifier.spot(spot), depth) {
        Row(Modifier.fillMaxWidth().touchable { desk.go(page, spot.rect(), null) }.heightIn(min = 92.dp).padding(horizontal = 16.dp, vertical = 14.dp).testTag("ir.$id"), verticalAlignment = Alignment.CenterVertically) {
            Orbit(icon, size = 50.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                LrText(page.title, style = Lr.type.headline)
                val said = shown.mapIndexedNotNull { i, n -> now(n, names[i]) }
                LrText(said.joinToString("  ·  ").ifEmpty { " " }, style = Lr.type.caption, color = Space.Titanium, maxLines = 2)
            }
        }
    }
}

@Composable
private fun now(id: String, name: Any?): String? {
    val desk = LocalDesk.current
    val s = remember(id) { desk.engine.item(id) as? Setting<*> } ?: return null
    val live by remember(s) { desk.engine.live(s) }.collectAsStateWithLifecycle()
    val text = live.text ?: return null
    return when (name) {
        is Pair<*, *> -> (if (live.value == true) name.first else name.second) as String?
        is String -> "$name $text"
        else -> text
    }
}

@Composable
private fun Way(place: Place, icon: ImageVector) {
    val desk = LocalDesk.current
    val door = remember(place) { desk.engine.item(place.name.lowercase()) } ?: return
    Row(Modifier.fillMaxWidth().touchable(said = "Abrir en ${desk.settings}") { desk.open(door.official) }.heightIn(min = 58.dp).padding(start = 14.dp, end = 12.dp).testTag("puerta.${door.id}"), verticalAlignment = Alignment.CenterVertically) {
        Orbit(icon, lit = false, size = 38.dp)
        Spacer(Modifier.width(14.dp))
        LrText(place.title, Modifier.weight(1f), style = Lr.type.body, color = Space.Titanium, maxLines = 1)
        LrIcon(SpaceIcons.Out, tint = Space.Dim, size = 22.dp)
    }
}

/** The search, where the thumb is. */
@Composable
private fun SearchPill(modifier: Modifier) {
    val desk = LocalDesk.current
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val spot = remember { Spot() }
    Box(modifier.fillMaxWidth().drawBehind { drawRect(Brush.verticalGradient(0f to Space.Abyss.copy(alpha = 0f), 0.45f to Space.Abyss.copy(alpha = 0.92f), 1f to Space.Abyss)) }.padding(top = 30.dp, bottom = bottom + 12.dp, start = 14.dp, end = 14.dp)) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).spot(spot).clip(RoundedCornerShape(27.dp)).drawBehind {
                drawRect(Space.Marine)
                val w = 1.dp.toPx()
                drawRoundRect(Brush.horizontalGradient(listOf(Space.Line, Space.Beam.copy(alpha = 0.55f), Space.Line)), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(size.height / 2), style = Stroke(w))
            }.touchable(said = "Buscar un ajuste") { desk.go(Page.SEARCH, spot.rect(), null) }.padding(horizontal = 18.dp).testTag("buscar"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LrIcon(SpaceIcons.Look, tint = Space.Sky, size = 21.dp)
            Spacer(Modifier.width(12.dp))
            LrText("Buscar un ajuste", style = Lr.type.body, color = Space.Titanium, maxLines = 1)
        }
    }
}
