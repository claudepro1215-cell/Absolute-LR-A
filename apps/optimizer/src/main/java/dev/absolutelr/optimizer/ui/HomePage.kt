package dev.absolutelr.optimizer.ui

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.adaptive.Mood
import dev.absolutelr.adaptive.Profiles
import dev.absolutelr.capabilities.Handset
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.Seam
import dev.absolutelr.design.space.Slab
import dev.absolutelr.design.space.Space
import dev.absolutelr.design.space.SpaceIcons
import dev.absolutelr.design.space.touchable
import dev.absolutelr.engine.Place
import dev.absolutelr.optimizer.phone.Vital
import dev.absolutelr.sysinfo.ThermalLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToInt

/** The start: how the phone is, what LR is doing with it, and the way to everything else. Every number on it was read a moment ago. */
@Composable
fun HomePage(list: LazyListState, handset: Handset, onMove: (Float) -> Unit) {
    val desk = LocalDesk.current
    val h = LocalHorizon.current
    val range = with(LocalDensity.current) { h.run.toPx() }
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
            item("hole") { Spacer(Modifier.height(h.run)) }
            item("state") { State(Modifier.lens(list, "state")) }
            item("dials") { Dials(Modifier.lens(list, "dials")) }
            item("quick") { Quick(Modifier.lens(list, "quick")) }
            val change = last?.firstOrNull { it.ok && !it.undone && it.undoes == null }
            if (change != null) item("last") {
                Slab(Modifier.lens(list, "last"), depth = 2) {
                    val spot = remember { Spot() }
                    Row(Modifier.fillMaxWidth().spot(spot).touchable(said = "Ver el historial") { desk.go(Page.HISTORY, spot.rect(), null) }.heightIn(min = 64.dp).padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp).testTag("ultimo"), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            LrText("Último cambio" + change.by.takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty(), style = Lr.type.caption, color = Space.Dim, maxLines = 1)
                            LrText("${change.title}: ${change.was} → ${change.now}", style = Lr.type.label, maxLines = 2)
                        }
                        Spacer(Modifier.width(8.dp))
                        WordButton("Deshacer", Modifier.testTag("deshacer")) { desk.engine.undo(change)?.let(desk.ask) }
                    }
                }
            }
            section(list, "work", "Optimizar", listOf(Page.OPTIMIZE, Page.DIAGNOSIS, Page.AUTO, Page.COMPARE))
            section(list, "apps", "Apps", listOf(Page.PROCESSES, Page.SERVICES))
            section(list, "set", "Ajustes", listOf(Page.FLOW, Page.SCREEN, Page.SOUND, Page.ADVANCED))
            item("rest") {
                Column(Modifier.lens(list, "rest")) {
                    Heading("En ${desk.settings}"); Spacer(Modifier.height(6.dp))
                    Slab(depth = 5) { DOORS.forEachIndexed { i, (place, icon) -> if (i > 0) Seam(Modifier.padding(start = 66.dp, end = 16.dp)); Way(place, icon) } }
                }
            }
            section(list, "about", null, listOf(Page.HISTORY, Page.PHONE))
            item("all") { Box(Modifier.fillMaxWidth().lens(list, "all").padding(top = 4.dp), contentAlignment = Alignment.Center) { WordButton("Abrir ${desk.settings}", Modifier.testTag("originales")) { desk.engine.item("settings")?.let { desk.open(it.official) } } } }
        }
        Bar("LR Optimizer", null, solid = false) {
            val spot = remember { Spot() }
            IconSpot(SpaceIcons.Trail, "Historial", Modifier.spot(spot), "historial") { desk.go(Page.HISTORY, spot.rect(), null) }
        }
        SearchPill(Modifier.align(Alignment.BottomCenter))
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(list: LazyListState, key: String, title: String?, pages: List<Page>) = part(key, list, title, depth = 3) {
    val desk = LocalDesk.current
    pages.forEachIndexed { i, p -> if (i > 0) Seam(Modifier.padding(start = 66.dp, end = 16.dp)); Go(p.title, if (p == Page.AUTO) lit() else p.about, p.icon, tag = "ir.${p.name.lowercase()}") { desk.go(p, it.rect(), null) } }
}

/** What LR does by itself right now. */
@Composable
private fun lit(): String {
    val c by LocalDesk.current.deck.choices.collectAsStateWithLifecycle()
    val on = listOfNotNull("registro".takeIf { c.watch }, "motor en vivo".takeIf { c.live }, "adaptativo".takeIf { c.adaptive && !c.live }, "hacer lugar".takeIf { c.room }, "gaming al jugar".takeIf { c.games }, "diagnóstico diario".takeIf { c.daily }, "aviso de temperatura".takeIf { c.heat })
    return if (on.isEmpty()) "Todas apagadas" else "${if (on.size == 1) "Encendida" else "Encendidas"}: ${on.joinToString()}"
}

private val DOORS: List<Pair<Place, ImageVector>> = listOf(Place.NETWORK to SpaceIcons.Waves, Place.APPS to SpaceIcons.Squares, Place.PRIVACY to SpaceIcons.Shield, Place.SYSTEM to SpaceIcons.Handset)

/** What the phone is like, in a sentence, and what LR is doing about it. */
@Composable
private fun State(modifier: Modifier) {
    val desk = LocalDesk.current
    val v by desk.deck.vital.collectAsStateWithLifecycle(); val glance by desk.deck.glance.collectAsStateWithLifecycle(); val c by desk.deck.choices.collectAsStateWithLifecycle(); val moods by desk.deck.moods.collectAsStateWithLifecycle(); val live by desk.deck.live.collectAsStateWithLifecycle()
    val now = v
    // what is happening right now comes before what the last diagnosis said
    val (headline, tint, why) = when {
        now == null -> Triple("Leyendo el teléfono…", Space.Dim, null)
        (now.thermal.level.value ?: ThermalLevel.NONE) >= ThermalLevel.MODERATE || (now.celsius ?: 0f) >= 43f -> Triple("Está caliente", Space.Amber, "El teléfono se está frenando")
        now.room == dev.absolutelr.adaptive.Room.LOW -> Triple("Memoria casi agotada", Space.Amber, null)
        glance != null -> Triple(glance!!.headline, glance!!.worst.tint(), ago(glance!!.at).replaceFirstChar { it.titlecase(ES) } + if (glance!!.count > 0) " · ${glance!!.count} para ver" else " · nada para corregir")
        else -> Triple("Funcionando", Space.Mint, "Sin diagnóstico todavía")
    }
    val profile = c.profile?.let { id -> Profiles.made.firstOrNull { it.id == id }?.title ?: "Personalizado" }
    val engine = when { moods.isNotEmpty() && c.adaptive -> moods.minBy { it.ordinal }.title; live -> "LR Adaptive en vivo"; c.adaptive -> "LR Adaptive cada ${c.every} min"; else -> null }
    val spot = remember { Spot() }
    Slab(modifier.spot(spot).testTag("estado"), depth = 0) {
        Row(Modifier.fillMaxWidth().touchable(said = "Ver el diagnóstico") { desk.go(Page.DIAGNOSIS, spot.rect(), null) }.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Pip(tint); Spacer(Modifier.width(9.dp)); LrText(headline, style = Lr.type.headline, maxLines = 1) }
                if (why != null) LrText(why, Modifier.padding(start = 17.dp), style = Lr.type.caption, color = Space.Titanium, maxLines = 1)
            }
            Spacer(Modifier.width(10.dp))
            WordButton("Diagnosticar", Modifier.testTag("diagnosticar"), strong = true) { desk.go(Page.DIAGNOSIS, spot.rect(), null); desk.asks.diagnose() }
        }
        Thin()
        val at = remember { Spot() }
        Row(Modifier.fillMaxWidth().spot(at).testTag("perfil").touchable(said = "Ver los perfiles") { desk.go(Page.OPTIMIZE, at.rect(), null) }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            LrText(if (profile == null) "Sin perfil" else "Perfil $profile", Modifier.weight(1f), style = Lr.type.label, color = if (profile == null) Space.Titanium else Space.Ice, maxLines = 1)
            Tag(engine ?: "LR Adaptive apagado", if (engine == null) Space.Dim else if (moods.any { it <= Mood.BATTERY } && c.adaptive) Space.Amber else Space.Beam)
        }
    }
}

@Composable internal fun Pip(tint: Color) = Box(Modifier.width(8.dp).height(8.dp).drawBehind { drawCircle(tint.copy(alpha = 0.25f), size.width * 0.95f); drawCircle(tint) })

// ---------------------------------------------------------------- dials

/** The numbers, two by two. Each one is the door to its page. */
@Composable
private fun Dials(modifier: Modifier) {
    val desk = LocalDesk.current
    val v by desk.deck.vital.collectAsStateWithLifecycle(); val t by desk.deck.trace.collectAsStateWithLifecycle()
    val n: Vital? = v
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Pair2({
            val m = n?.memory?.takeIf { it.known }
            Dial(Page.RAM, LrIcons.Memory, "RAM", m?.let { "${(it.available * 100f / it.total).roundToInt()} %" }, n?.let { "disponible · ${it.room.title.lowercase()}" }, t.room, it, low = 0f, high = 100f)
        }, {
            Dial(Page.CPU, LrIcons.Chip, "CPU", n?.cpu?.let { "${it.total.roundToInt()} %" }, n?.let { it.clusters.mapNotNull { c -> c.curMhz }.maxOrNull()?.let { m -> "hasta ${num(m / 1000f)} GHz" } ?: it.cpu?.let { l -> if (l.cores.isEmpty()) "estimada" else "${l.cores.size} núcleos" } ?: "No se deja leer" }, t.cpu, it, low = 0f, high = 100f)
        })
        Pair2({
            val g = n?.gpu
            Dial(Page.GPU, SpaceIcons.Prism, "GPU", g?.busy?.let { "$it %" } ?: g?.mhz?.let { "$it MHz" } ?: n?.let { "${it.hz} Hz" }, if (g?.busy != null && g.mhz != null) "${g.mhz} MHz" else if (g != null) "carga reservada" else "pantalla · carga reservada", t.gpu, it)
        }, {
            Dial(Page.BATTERY, LrIcons.Thermometer, "Temperatura", n?.celsius?.let { "${num(it)} °C" }, n?.thermal?.level?.value?.let { "estado ${it.label.lowercase()}" }, t.celsius, it)
        })
        Pair2({
            Dial(Page.BATTERY, SpaceIcons.Cell, "Batería", n?.level?.let { "$it %" }, n?.watts?.let { w -> "${if (n.plugged) "entran" else "gasta"} ≈ ${num(w)} W" } ?: n?.battery?.status?.value?.lowercase(), t.watts, it, tag = "battery.level")
        }, {
            Dial(Page.STORAGE, SpaceIcons.Disk, "Almacenamiento", n?.takeIf { it.size > 0 }?.let { "${((it.size - it.free) * 100f / it.size).roundToInt()} %" }, n?.takeIf { it.size > 0 }?.let { "${bytes(it.free)} libres" }, emptyList(), it, share = n?.takeIf { it.size > 0 }?.let { (it.size - it.free).toFloat() / it.size })
        })
    }
}

/** [even]: both as tall as the tallest. */
@Composable
private fun Pair2(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit, even: Boolean = false) = Row(if (even) Modifier.fillMaxWidth().height(IntrinsicSize.Max) else Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    val m = if (even) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f)
    a(m); b(m)
}

@Composable
private fun Dial(page: Page, icon: ImageVector, name: String, value: String?, about: String?, points: List<Float>, modifier: Modifier, low: Float? = null, high: Float? = null, share: Float? = null, tag: String = page.name.lowercase()) {
    val desk = LocalDesk.current; val spot = remember { Spot() }
    Slab(modifier.spot(spot), depth = 1) {
        Column(Modifier.fillMaxWidth().touchable { desk.go(page, spot.rect(), null) }.semantics(mergeDescendants = true) { }.testTag("dial.$tag").padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { LrIcon(icon, tint = Space.Sky, size = 17.dp); Spacer(Modifier.width(7.dp)); LrText(name, style = Lr.type.caption, color = Space.Titanium, maxLines = 1) }
            Spacer(Modifier.height(4.dp))
            LrText(value ?: "—", style = Lr.type.title, maxLines = 1)
            LrText(about ?: " ", style = Lr.type.caption, color = Space.Dim, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            if (share != null) Box(Modifier.height(26.dp), contentAlignment = Alignment.Center) { Meter(share, tint = if (share > 0.95f) Space.Red else if (share > 0.9f) Space.Amber else Space.Beam) }
            else Spark(points, Modifier.fillMaxWidth().height(26.dp), low, high)
        }
    }
}

/** What is done the most, done from here. Whatever each one did is said afterwards with what there was before and after, or why it was not worth it. */
@Composable
private fun Quick(modifier: Modifier) {
    val desk = LocalDesk.current; val ram = remember { Spot() }
    val c by desk.deck.choices.collectAsStateWithLifecycle(); val a by desk.deck.access.collectAsStateWithLifecycle()
    val max = c.profile == "max"
    Column(modifier.fillMaxWidth()) {
        Heading("Acciones rápidas"); Spacer(Modifier.height(6.dp))
        Pair2({ Act(if (max) "Sacar MAX" else "Poner MAX", if (max) "Todo como estaba" else "Respuesta rápida", LrIcons.Bolt, "max", it, lit = max) { desk.asks.profile(if (max) null else "max") } },
            { Act("Hacer lugar", "Elegís qué cerrar", LrIcons.Memory, "ram", it.spot(ram)) { desk.go(Page.RAM, ram.rect(), null) } }, even = true)
        Spacer(Modifier.height(12.dp))
        Pair2({ Act("Compactar", if (a.linked) "RAM, sin cerrar nada" else "Necesita Shizuku", SpaceIcons.Press, "compactar", it) { if (a.linked) desk.asks.packAll() else desk.ask(Permit.LINK) } },
            { Act("Liberar cachés", if (a.linked) "De todas las apps" else "Necesita Shizuku", SpaceIcons.Disk, "caches", it) { sweep(desk, a.linked) } }, even = true)
    }
}

@Composable
private fun Act(title: String, about: String, icon: ImageVector, tag: String, modifier: Modifier, lit: Boolean = false, onClick: () -> Unit) = Slab(modifier, depth = 2) {
    Row(Modifier.weight(1f).fillMaxWidth().touchable(onClick = onClick).semantics(mergeDescendants = true) { }.testTag("rapido.$tag").heightIn(min = 64.dp).padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        LrIcon(icon, tint = if (lit) Space.Beam else Space.Sky, size = 21.dp); Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) { LrText(title, style = Lr.type.label, maxLines = 1); LrText(about, style = Lr.type.caption, color = Space.Dim, maxLines = 2) }
    }
}

@Composable
private fun Way(place: Place, icon: ImageVector) {
    val desk = LocalDesk.current
    val door = remember(place) { desk.engine.item(place.name.lowercase()) } ?: return
    Go(place.title, null, icon, out = true, tag = "puerta.${door.id}") { desk.open(door.official) }
}

/** The search, where the thumb is. */
@Composable
private fun SearchPill(modifier: Modifier) {
    val desk = LocalDesk.current
    val bottom = LocalHorizon.current.foot
    val spot = remember { Spot() }
    Box(modifier.fillMaxWidth().drawBehind { drawRect(Brush.verticalGradient(0f to Space.Abyss.copy(alpha = 0f), 0.45f to Space.Abyss.copy(alpha = 0.92f), 1f to Space.Abyss)) }.padding(top = 30.dp, bottom = bottom + 12.dp, start = 14.dp, end = 14.dp)) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).spot(spot).clip(RoundedCornerShape(27.dp)).drawBehind {
                drawRect(Space.Marine)
                val w = 1.dp.toPx()
                drawRoundRect(Brush.horizontalGradient(listOf(Space.Line, Space.Beam.copy(alpha = 0.55f), Space.Line)), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(size.height / 2), style = Stroke(w))
            }.touchable(said = "Buscar") { desk.go(Page.SEARCH, spot.rect(), null) }.padding(horizontal = 18.dp).testTag("buscar"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LrIcon(SpaceIcons.Look, tint = Space.Sky, size = 21.dp)
            Spacer(Modifier.width(12.dp))
            LrText("Buscar una app, una sección o un ajuste", style = Lr.type.body, color = Space.Titanium, maxLines = 1)
        }
    }
}
