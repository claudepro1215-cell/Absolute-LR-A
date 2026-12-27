package dev.absolutelr.optimizer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.adaptive.AppLoad
import dev.absolutelr.adaptive.Reloads
import dev.absolutelr.adaptive.Room
import dev.absolutelr.adaptive.Spare
import dev.absolutelr.adaptive.Standby
import dev.absolutelr.adaptive.Weight
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.HoleSwitch
import dev.absolutelr.design.space.Slab
import dev.absolutelr.design.space.Space
import dev.absolutelr.design.space.SpaceIcons
import dev.absolutelr.design.space.touchable
import dev.absolutelr.engine.Setting
import dev.absolutelr.engine.phone.AppItems
import dev.absolutelr.optimizer.phone.AppInfo
import dev.absolutelr.optimizer.phone.Apps
import dev.absolutelr.optimizer.work.Clearing
import kotlin.math.roundToInt

@Composable private fun name(pkg: String): String { val all by LocalDesk.current.deck.apps.collectAsStateWithLifecycle(); return all[pkg]?.title ?: if (pkg == Apps.SYSTEM) "Android y servicios del sistema" else pkg }

// ---------------------------------------------------------------- RAM

/** Where the memory is, what can be recovered, and what it is worth. */
@Composable
fun RamPage() {
    val desk = LocalDesk.current; val deck = desk.deck
    val v by deck.vital.collectAsStateWithLifecycle(); val t by deck.trace.collectAsStateWithLifecycle(); val loads by deck.loads.collectAsStateWithLifecycle(); val access by deck.access.collectAsStateWithLifecycle()
    val samples by deck.samples.collectAsStateWithLifecycle(); val exits by deck.exits.collectAsStateWithLifecycle(); val c by deck.choices.collectAsStateWithLifecycle()
    Sheaf(Page.RAM) { list ->
        val m = v?.memory?.takeIf { it.known }
        part("map", list, depth = 1) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 14.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) { LrText(m?.let { mem(it.available) } ?: "—", style = Lr.type.display); LrText("disponibles de ${m?.let { mem(it.total) } ?: "—"}", style = Lr.type.caption, color = Space.Titanium) }
                v?.let { Tag(it.room.title, it.room.tint()) }
            }
            if (m != null) Whole(listOf(
                Part("Apps y servicios", m.apps, Tint.One, mem(m.apps)), Part("Sistema y gráficos", m.system, Tint.Two, mem(m.system)),
                Part("Recuperable", m.recoverable, Tint.Rest, mem(m.recoverable), "Copias de archivos. Android las entrega al instante cuando hacen falta"), Part("Vacía", m.free, Tint.Empty, mem(m.free)),
            ), Modifier.padding(horizontal = 16.dp))
            Say("Tener poca memoria vacía es normal: la que guarda copias también está disponible. Lo que cuenta es lo de arriba.")
        }
        part("room", list, "Hacer lugar", depth = 0) { Making(loads, access.linked, v?.room) }
        part("minutes", list, depth = 2) { Column(Modifier.padding(16.dp)) { Graph("Disponible, estos minutos", dots(t.room, v?.at ?: 0), "%", low = 0f, high = 100f, short = true, digits = 0) } }
        if (loads != null) part("top", list, if (loads!!.exact) "Quién la ocupa" else "Quién está en marcha", depth = 3) {
            if (!loads!!.exact) Say("Sin Shizuku en marcha, Android solo dice un promedio de las últimas horas.")
            loads!!.apps.take(7).forEachIndexed { i, a -> if (i > 0) Thin(66.dp); AppRow(a, loads!!.exact) }
            Thin(); Go("Ver todas", "${loads!!.apps.size} apps y servicios en marcha", tag = "ir.processes") { desk.go(Page.PROCESSES, it.rect(), null) }
        } else part("blind", list, "Quién la ocupa", depth = 3) { Need("Android no lo cuenta", "Desde Android 8 una app no puede ver la memoria de las demás. Con el acceso avanzado, sí.", Permit.LINK) }
        part("zram", list, "ZRAM", depth = 4) {
            if (m != null && m.swapTotal > 0) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp)) { Meter(m.swapUsed.toFloat() / m.swapTotal); Spacer(Modifier.height(8.dp)); LrText("${mem(m.swapUsed)} usados de ${mem(m.swapTotal)}", style = Lr.type.label) }
                loads?.packed?.takeIf { it.takes > 0 }?.let { p -> Thin(); Line("Compresión real", "${num(p.ratio)} a 1", about = "Guarda ${mem(p.holds)} en ${mem(p.takes)} de memoria") }
                Say("Es memoria comprimida dentro de la propia RAM: lo que una app no usa se guarda apretado en vez de cerrarla. Que esté en uso es bueno. Su tamaño lo fija Xiaomi, y sin root no se cambia.")
            } else Say("Este teléfono no informa que use ZRAM.")
        }
        val r = exits?.let { Reloads(it, System.currentTimeMillis() - 86_400_000L) }
        if (samples.count { it.at > System.currentTimeMillis() - 7 * 86_400_000L } >= 4) part("days", list, "Los últimos días", depth = 4) {
            val from = System.currentTimeMillis() - 7 * 86_400_000L
            Column(Modifier.padding(16.dp)) { Graph("Disponible", samples.filter { it.at > from && it.total > 0 }.map { Dot(it.at, it.available * 100f / it.total) }, "%", low = 0f, high = 100f, split = c.since.takeIf { it > from && c.profile != null }?.let { it to "perfil ${title(c.profile)}" }) }
        }
        if (r != null) part("lost", list, "Se cerraron sin que las cierres (24 h)", depth = 5) {
            Line("Por falta de memoria", "${r.memory.size}"); Thin(); Line("Por ser demasiadas en espera", "${r.quota.size}"); Thin(); Line("Por el limpiador de HyperOS", "${r.cleaner.size}"); Thin(); Line("Por HyperOS, consumo o calor", "${r.xiaomi.size}")
            if (r.most.isNotEmpty()) { Thin(); Say("Las que más, por falta de memoria: ${r.most.take(4).map { (p, n) -> "${name(p)} ($n)" }.joinToString()}.") }
        }
    }
}

/** What could be closed without anybody missing it, one by one, and why the rest is left alone. */
@Composable
private fun Making(loads: Loads?, linked: Boolean, room: Room?) {
    val desk = LocalDesk.current
    if (loads == null || !linked) {
        Need("Cerrar apps necesita el acceso avanzado", "Desde Android 14 una app no puede cerrar a otra. Sin él, podés entrar a la ficha de cada app y detenerla ahí.", Permit.LINK)
        return
    }
    val can = loads.choices.filter { it.spare == null }.map { it.app }
    val short = room == Room.TIGHT || room == Room.LOW
    // with room to spare nothing is chosen beforehand: closing them would only make them open again from nothing
    var flipped by remember(short) { mutableStateOf(setOf<String>()) }
    fun chosen(p: String) = short != (p in flipped)
    val go = can.filter { chosen(it.pkg) }
    Say(if (!short) "Hay lugar de sobra: no hace falta cerrar nada. Una app en espera no gasta procesador, y volver a ella es más rápido que abrirla de nuevo. Si igual querés, elegí cuáles." else "Estas no están haciendo nada, ocupan bastante y no las usaste en las últimas horas.", tint = Space.Titanium)
    if (can.isEmpty()) Say("No hay ninguna que convenga cerrar ahora.")
    can.take(12).forEach { a ->
        Row(Modifier.fillMaxWidth().testTag("cerrar.${a.pkg}").touchable(role = Role.Switch) { flipped = if (a.pkg in flipped) flipped - a.pkg else flipped + a.pkg }.semantics(mergeDescendants = true) { toggleableState = ToggleableState(chosen(a.pkg)) }.heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(a.pkg, 32.dp); Spacer(Modifier.width(12.dp)); LrText(name(a.pkg), Modifier.weight(1f), style = Lr.type.label, maxLines = 1); LrText(mem(a.own), style = Lr.type.numeric, color = Space.Titanium); Spacer(Modifier.width(12.dp)); HoleSwitch(chosen(a.pkg))
        }
    }
    if (can.isNotEmpty()) {
        val loose = go.sumOf { it.loose }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            WordButton("Compactar", Modifier.weight(1f).testTag("compactar"), enabled = loose >= Clearing.LOOSE) { desk.asks.pack(go.map { it.pkg }) }
            WordButton(if (go.isEmpty()) "Cerrar" else "Cerrar ${go.size}", Modifier.weight(1f).testTag("cerrar"), strong = true, enabled = go.isNotEmpty()) { desk.asks.close(go.map { it.pkg }) }
        }
        Say(
            "Cerrar las termina. Compactar las deja abiertas y comprime lo que tienen suelto" + (if (go.isEmpty()) "." else if (loose < Clearing.LOOSE) ": en estas queda poco (${mem(loose)}), porque Android ya lo hizo solo. No ganarías nada." else ": en estas son ${mem(loose)}, y comprimido también ocupa algo.") +
                " En los dos casos mido la memoria antes y después, y te digo cuánto cambió.",
        )
    }
    val kept = loads.choices.filter { it.spare != null && it.spare != Spare.VITAL && it.spare != Spare.SMALL }.groupBy { it.spare!! }
    if (kept.isNotEmpty()) Fold("Las que dejo en paz", kept.entries.joinToString(" · ") { many(it.key, it.value.size) }, tag = "dejo") { kept.forEach { (s, l) -> Say("${s.title}: ${l.map { name(it.app.pkg) }.joinToString()}.") } }
}

private fun many(s: Spare, n: Int): String { val p = if (n == 1) "" else "s"; return "$n " + when (s) { Spare.VITAL -> "del teléfono"; Spare.PROTECTED -> "protegida$p"; Spare.BUSY -> "haciendo algo"; Spare.RECENT -> "usada$p hace poco"; Spare.SMALL -> "muy chica$p"; Spare.STUBBORN -> if (n == 1) "que vuelve sola" else "que vuelven solas" } }

@Composable
internal fun AppRow(a: AppLoad, exact: Boolean, cpu: Boolean = false) {
    val desk = LocalDesk.current; val spot = remember { Spot() }
    Row(Modifier.fillMaxWidth().spot(spot).testTag("app.${a.pkg}").touchable(enabled = a.pkg != Apps.SYSTEM) { desk.go(Page.APP, spot.rect(), a.pkg) }.heightIn(min = 58.dp).padding(start = 14.dp, end = 16.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(a.pkg); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            LrText(name(a.pkg), style = Lr.type.body, maxLines = 1)
            LrText(listOfNotNull(a.weight.title, "${a.procs.size} procesos".takeIf { a.procs.size > 1 }, a.cpu?.takeIf { it >= 1f && !cpu }?.let { "CPU ${it.roundToInt()} %" }).joinToString(" · "), style = Lr.type.caption, color = Space.Dim, maxLines = 1)
        }
        Spacer(Modifier.width(10.dp))
        if (cpu) LrText(a.cpu?.let { "${num(it)} %" } ?: "—", style = Lr.type.numeric, color = Space.Titanium)
        else Column(horizontalAlignment = Alignment.End) { LrText(if (a.own > 0) (if (exact) "" else "≈ ") + mem(a.own) else "—", style = Lr.type.numeric, color = Space.Titanium); if (exact && a.swap > 20_000) LrText("${mem(a.swap)} en zram", style = Lr.type.caption, color = Space.Dim) }
    }
}

// ---------------------------------------------------------------- processes

private val KINDS = listOf("Todas", "En espera", "Trabajando", "Tuyas", "Del sistema", "Instaladas")

/** Every app that there is, running or not: first the ones of the person. */
private fun LazyListScope.installed(list: LazyListState, apps: Map<String, AppInfo>, loads: Loads?, kept: Set<String>) {
    val running = loads?.apps?.associateBy { it.pkg }.orEmpty(); val (system, own) = apps.values.partition { it.system }
    item("sum") { Say("${own.size} ${if (own.size == 1) "la instalaste" else "las instalaste"} vos y ${system.size} vinieron con el teléfono.", Modifier.lens(list, "sum")) }
    itemsIndexed(own + system, key = { _, a -> "i." + a.pkg }) { i, a -> Slab(Modifier.lens(list, "i." + a.pkg), depth = (i / 3 + 1).coerceAtMost(6)) {
        val r = running[a.pkg]
        UseRow(a.pkg, listOfNotNull(if (a.system) "Vino con el teléfono" else "La instalaste vos", "desactivada".takeIf { !a.enabled }, "protegida".takeIf { a.pkg in kept }, r?.weight?.title?.lowercase()).joinToString(" · "), r?.own?.takeIf { it > 0 }?.let(::mem))
    } }
}

/** Everything that is running, by app, with what each one is doing for the person. */
@Composable
fun ProcessesPage() {
    val desk = LocalDesk.current; val deck = desk.deck
    val loads by deck.loads.collectAsStateWithLifecycle(); val apps by deck.apps.collectAsStateWithLifecycle(); val day by deck.day.collectAsStateWithLifecycle(); val access by deck.access.collectAsStateWithLifecycle()
    val c by deck.choices.collectAsStateWithLifecycle()
    var kind by remember { mutableIntStateOf(0) }; var order by remember { mutableIntStateOf(0) }; var whole by remember { mutableIntStateOf(0) }
    Sheaf(Page.PROCESSES) { list ->
        val l = loads
        if (l != null && kind == KINDS.lastIndex) {
            item("filter") { Chips(KINDS, kind, Modifier.lens(list, "filter"), tag = "tipo") { kind = it } }
            installed(list, apps, l, c.protected)
        } else if (l != null) {
            val shown = l.apps.filter { a -> val system = a.pkg == Apps.SYSTEM || apps[a.pkg]?.system == true; when (kind) { 1 -> a.idle; 2 -> a.weight == Weight.WORKING || a.weight == Weight.FELT; 3 -> !system; 4 -> system; else -> true } }.let { if (order == 1) it.sortedByDescending { a -> a.cpu ?: 0f } else it }
            item("filter") { Column(Modifier.lens(list, "filter")) {
                Chips(KINDS, kind, tag = "tipo") { kind = it }
                if (l.exact) { Spacer(Modifier.height(8.dp)); Chips(listOf("Por memoria", "Por procesador"), order, tag = "orden") { order = it } }
            } }
            item("sum") { Say("${shown.size} ${if (shown.size == 1) "app" else "apps"} · ${shown.sumOf { it.procs.size }} procesos" + shown.sumOf { it.own }.let { all -> if (l.exact) " · ${mem(all)}, contando lo que está comprimido en la zram." else if (all > 0) " · ${mem(all)}. Promedio de las últimas horas: sin Shizuku en marcha, Android no dice lo de ahora." else ". Sin Shizuku en marcha, la memoria de cada una es un promedio que Android arma con las horas: todavía no está." }, Modifier.lens(list, "sum")) }
            itemsIndexed(shown, key = { _, a -> a.pkg }) { i, a -> Slab(Modifier.lens(list, a.pkg), depth = (i / 3 + 1).coerceAtMost(6)) { AppRow(a, l.exact, cpu = order == 1) } }
            item("what") { Say("«En espera» no gasta procesador: Android las congela y las cierra solo cuando necesita el lugar, empezando por la más vieja.", Modifier.lens(list, "what")) }
        } else if (whole == 1) {
            item("whole") { Chips(listOf("En marcha", "Instaladas"), whole, Modifier.lens(list, "whole"), tag = "cuales") { whole = it } }
            installed(list, apps, null, c.protected)
        } else {
            item("whole") { Chips(listOf("En marcha", "Instaladas"), whole, Modifier.lens(list, "whole"), tag = "cuales") { whole = it } }
            part("need", list, depth = 1) { Need("Los procesos están ocultos", "Android no deja que una app vea los de las demás. Con el acceso avanzado se ven todos, con su memoria y su procesador.", Permit.LINK) }
            val d = day
            if (d == null) part("usage", list, depth = 2) { Need("Mientras tanto, por uso", "Con el acceso a datos de uso puedo mostrarte cuánto usaste cada app hoy y cuánto trabajó de fondo.", Permit.USAGE) }
            else {
                item("title") { Heading("Uso de las últimas 24 h", Modifier.lens(list, "title")) }
                val shown = d.apps.values.filter { it.front + it.behind > 60_000 && apps.containsKey(it.pkg) }.sortedByDescending { it.behind * 2 + it.front }
                itemsIndexed(shown, key = { _, u -> u.pkg }) { i, u -> Slab(Modifier.lens(list, u.pkg), depth = (i / 3 + 2).coerceAtMost(6)) { UseRow(u.pkg, "${clock(u.front)} a la vista", if (u.behind > 60_000) "${clock(u.behind)} de fondo" else null) } }
            }
        }
    }
}

@Composable
internal fun UseRow(pkg: String, about: String, value: String?) {
    val desk = LocalDesk.current; val spot = remember { Spot() }
    Row(Modifier.fillMaxWidth().spot(spot).testTag("app.$pkg").touchable { desk.go(Page.APP, spot.rect(), pkg) }.heightIn(min = 58.dp).padding(start = 14.dp, end = 16.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(pkg); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { LrText(name(pkg), style = Lr.type.body, maxLines = 1); LrText(about, style = Lr.type.caption, color = Space.Dim, maxLines = 1) }
        if (value != null) { Spacer(Modifier.width(10.dp)); LrText(value, style = Lr.type.label, color = Space.Titanium) }
    }
}

// ---------------------------------------------------------------- services

/** What works out of sight, and what starts with the phone. */
@Composable
fun ServicesPage() {
    val desk = LocalDesk.current; val deck = desk.deck
    val all by deck.working.collectAsStateWithLifecycle(); val boots by deck.boots.collectAsStateWithLifecycle(); val apps by deck.apps.collectAsStateWithLifecycle(); val day by deck.day.collectAsStateWithLifecycle(); val access by deck.access.collectAsStateWithLifecycle()
    var system by remember { mutableIntStateOf(0) }
    Sheaf(Page.SERVICES) { list ->
        val l = all
        if (l == null) {
            part("need", list, depth = 1) { Need("Los servicios están ocultos", "Android solo se los cuenta a quien tiene el permiso de informes. Se da una vez y queda.", if (access.linked) Permit.LINK else Permit.DEEP) }
            day?.apps?.values?.filter { it.behind > 10 * 60_000 && apps.containsKey(it.pkg) }?.sortedByDescending { it.behind }?.takeIf { it.isNotEmpty() }?.let { u -> part("behind", list, "Trabajaron de fondo hoy", depth = 2) { u.take(12).forEachIndexed { i, x -> if (i > 0) Thin(66.dp); UseRow(x.pkg, "${clock(x.front)} a la vista", clock(x.behind)) } } }
        } else {
            val by = l.groupBy { it.pkg }.toList().filter { (p, _) -> (apps[p]?.system != false) == (system == 1) }.sortedWith(compareByDescending<Pair<String, List<dev.absolutelr.adaptive.Working>>> { (_, s) -> s.count { it.front } }.thenByDescending { it.second.size })
            item("filter") { Column(Modifier.lens(list, "filter")) { Chips(listOf("De tus apps", "Del sistema"), system, tag = "tipo") { system = it } } }
            item("sum") { Say("${by.sumOf { it.second.size }} servicios en marcha, de ${by.size} apps.", Modifier.lens(list, "sum")) }
            itemsIndexed(by, key = { _, x -> x.first }) { i, (p, s) -> Slab(Modifier.lens(list, p), depth = (i / 3 + 1).coerceAtMost(6)) {
                Row(Modifier.padding(start = 14.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) { AppIcon(p, 30.dp); Spacer(Modifier.width(12.dp)); LrText(name(p), Modifier.weight(1f), style = Lr.type.body, maxLines = 1); if (s.any { it.front }) { Tag("Con aviso fijo", Space.Beam); Spacer(Modifier.width(12.dp)) } }
                Fold(if (s.size == 1) "1 servicio" else "${s.size} servicios", s.mapNotNull { it.age }.maxOrNull()?.let { "El más viejo, hace ${clock(it * 1000)}" }, tag = "servicios.$p") {
                    s.forEach { w -> Line(w.name.substringAfterLast('.'), listOfNotNull(if (w.front) "con aviso" else if (w.asked) "iniciado" else "conectado", w.age?.let { clock(it * 1000) }).joinToString(" · "), about = if (w.process != p) w.process.removePrefix(p) else null) }
                    val spot = remember { Spot() }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.End) { WordButton("Ver la app", Modifier.spot(spot)) { desk.go(Page.APP, spot.rect(), p) } }
                }
            } }
        }
        item("why") { Say("Un servicio suelto no se puede apagar sin root: Android 15 se lo niega también a ADB, y apagarlo a la fuerza rompe la app. Lo que sí funciona es restringir la app entera, desde su ficha.", Modifier.lens(list, "why")) }
        val mine = boots?.filter { apps[it]?.system == false }.orEmpty().sortedBy { apps[it]?.title?.lowercase() }
        if (mine.isNotEmpty()) part("boots", list, "Pueden arrancar con el teléfono", depth = 4) {
            Say(if (access.autostart != null) "HyperOS decide cuáles lo hacen: «Inicio automático» se cambia en la ficha de cada una." else "Lo pidieron al instalarse. En un Xiaomi, HyperOS decide además cuáles lo hacen de verdad.")
            mine.forEachIndexed { i, p -> if (i > 0) Thin(66.dp); Auto(p) }
        }
    }
}

@Composable
private fun Auto(pkg: String) {
    val desk = LocalDesk.current
    val s = remember(pkg) { desk.engine.item(AppItems.id(pkg, AppItems.AUTO)) as? Setting<*> }
    val live = s?.let { x -> remember(x) { desk.engine.refresh(x); desk.engine.live(x) }.collectAsStateWithLifecycle().value }
    UseRow(pkg, pkg, if (live?.here == true) live.text else null)
}

// ---------------------------------------------------------------- one app

/** Everything that is known about an app, and what can be decided about it. */
@Composable
fun AppPage(pkg: String) {
    val desk = LocalDesk.current; val deck = desk.deck
    val apps by deck.apps.collectAsStateWithLifecycle(); val loads by deck.loads.collectAsStateWithLifecycle(); val p0 by deck.portrait.collectAsStateWithLifecycle(); val day by deck.day.collectAsStateWithLifecycle(); val traffic by deck.traffic.collectAsStateWithLifecycle()
    val c by deck.choices.collectAsStateWithLifecycle(); val access by deck.access.collectAsStateWithLifecycle(); val counting by deck.counting.collectAsStateWithLifecycle()
    val i: AppInfo? = apps[pkg]; val p = p0?.takeIf { it.pkg == pkg }; val load = loads?.apps?.firstOrNull { it.pkg == pkg }; val use = day?.apps?.get(pkg); val net = i?.let { traffic?.get(it.uid) }
    val settings = remember(pkg) { listOf(AppItems.BACK, AppItems.AUTO, AppItems.DOZE, AppItems.LIVE).mapNotNull { desk.engine.item(AppItems.id(pkg, it)) as? Setting<*> } }
    Sheaf(Page.APP, pkg, title = i?.title ?: pkg) { list ->
        part("head", list, depth = 0) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(pkg, 52.dp); Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) { LrText(pkg, style = Lr.type.caption, color = Space.Titanium, maxLines = 2); LrText(listOfNotNull(p?.version?.let { "versión $it" }, if (i?.system == true) "vino con el teléfono" else "la instalaste vos", "no se toca".takeIf { i?.vital == true }).joinToString(" · "), style = Lr.type.caption, color = Space.Dim) }
            }
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (i?.opens == true && i.enabled) WordButton("Abrir", Modifier.weight(1f)) { desk.asks.launch(pkg) }
                WordButton("Ficha del teléfono", Modifier.weight(1f).testTag("ficha")) { desk.asks.openApp(pkg) }
            }
            if (i?.vital == true) { Thin(); Say("El teléfono la necesita para funcionar. LR no la cierra, no la restringe ni la desactiva.", tint = Space.Titanium) }
        }
        part("now", list, "Ahora", depth = 1) {
            if (load != null) {
                Line("Estado", load.weight.title, about = load.weight.about); Thin()
                Line("Memoria propia", (if (loads!!.exact) "" else "≈ ") + (if (load.own > 0) mem(load.own) else "sin datos"), about = if (load.swap > 0) "${mem(load.swap)} de eso, comprimidos en la zram" else null); Thin()
                Line("Procesador", load.cpu?.let { "${num(it)} % de un núcleo" } ?: "sin datos"); Thin(); Line("Procesos", "${load.procs.size}")
            } else if (i?.enabled == false) Line("Estado", "Desactivada", about = "No funciona ni aparece entre tus apps hasta que la actives") else if (loads != null) Line("Estado", "No está en marcha") else Need("No se puede ver", "Android no deja ver los procesos de otra app sin el acceso avanzado.", Permit.LINK)
        }
        part("rules", list, "Qué puede hacer", depth = 2) {
            if (i?.vital != true) Flip("Protegida", "LR no la cierra ni la restringe, pase lo que pase", pkg in c.protected, "proteger") { desk.asks.protect(pkg, it) }
            settings.forEach { s -> Decision(s) }
        }
        // counting frames touches nothing: that much is offered of any app that opens, also of the ones that the phone needs
        val may = i?.vital != true && i?.enabled != false
        if (may || i?.opens == true) part("acts", list, "Hacer ahora", depth = 3) {
            if (may) {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WordButton("Cerrar", Modifier.weight(1f).testTag("app.cerrar"), enabled = load?.idle == true && pkg !in c.protected) { desk.asks.close(listOf(pkg)) }
                    WordButton("Compactar", Modifier.weight(1f).testTag("app.compactar"), enabled = load?.idle == true && load.loose >= Clearing.LOOSE / 3) { desk.asks.pack(listOf(pkg)) }
                }
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WordButton("Detener", Modifier.weight(1f).testTag("app.detener"), enabled = pkg !in c.protected) { desk.sure(Sure("¿Detener ${i?.title ?: pkg}?", "Se cierra aunque esté haciendo algo, y no recibe avisos hasta que la abras. No se borra nada.", "Detener") { desk.asks.stop(pkg) }) }
                    WordButton("Preparar", Modifier.weight(1f).testTag("app.preparar"), enabled = access.linked) { desk.asks.prepare(listOf(pkg)) }
                }
                Say("Cerrar y compactar solo se ofrecen si está en espera, y compactar si todavía tiene bastante sin comprimir: Android lo hace solo un rato después de que la dejás. Preparar traduce la app entera de antemano y ocupa algo más de lugar: en algunas se nota al abrir y en otras no. Medila antes y después.")
            }
            if (i?.opens == true) {
                if (may) { Thin(); Go("Medir cuánto tarda en abrir", "La cierra y la abre desde cero tres veces", tag = "app.medir") { desk.sure(Sure("¿Medir la apertura?", "${i.title} se va a cerrar y abrir tres veces seguidas. Si tenías algo sin guardar ahí, guardalo antes.", "Medir") { desk.asks.time(pkg) }) }; Thin() }
                Go(if (counting == pkg) "Ver cómo fueron los cuadros" else "Contar los cuadros", if (counting == pkg) "Está contando. Volvé acá después de usarla" else "La abre, la usás un rato y volvés: dice cuántos llegaron tarde", tag = "app.cuadros") { desk.asks.frames(pkg) }
            }
        }
        part("use", list, "Últimas 24 horas", depth = 3) {
            if (day == null) Need("Falta un permiso", "Con el acceso a datos de uso se ve cuánto la usaste y cuánto trabajó sola.", Permit.USAGE) else {
                Line("A la vista", use?.front?.let(::clock) ?: "nada"); Thin(); Line("De fondo, con un servicio", use?.behind?.takeIf { it > 0 }?.let(::clock) ?: "nada"); Thin()
                Line("Datos a la vista", net?.front?.let(::bytes) ?: "0 kB"); Thin(); Line("Datos de fondo", net?.behind?.let(::bytes) ?: "0 kB")
                use?.last?.takeIf { it > 0 }?.let { Thin(); Line("La última vez", ago(it)) }
            }
        }
        part("inside", list, "Por dentro", depth = 4) {
            p?.size?.let { s -> Column(Modifier.padding(16.dp)) { Whole(listOf(Part("La app", s.code, Tint.One, bytes(s.code)), Part("Sus datos", s.data - s.cache, Tint.Two, bytes(s.data - s.cache)), Part("Caché", s.cache, Tint.Three, bytes(s.cache)))) }; Thin() }
            p?.prepared?.let { Line("Preparación", if (it.raw) "Sin preparar (${it.status})" else "Preparada (${it.status})", about = "Cuánto está traducido de antemano para el procesador"); Thin() }
            p?.bucket?.let { Line("Grupo de uso", Standby.name(it), about = "Cuánto la deja trabajar Android según lo que la usás"); Thin() }
            Line("Arranca con el teléfono", if (p == null) "…" else if (p.boots) "Lo pide" else "No"); Thin(); Line("Instalada", p?.installed?.takeIf { it > 0 }?.let { ago(it) } ?: "…"); Thin(); Line("Actualizada", p?.updated?.takeIf { it > 0 }?.let { ago(it) } ?: "…")
            p?.permits?.takeIf { it.isNotEmpty() }?.let { l -> Thin(); Fold("Permisos", "${l.count { it.second }} dados de ${l.size} que pidió", tag = "permisos") { l.forEach { (t, on) -> Line(t, if (on) "Dado" else "No", if (on) Space.Ice else Space.Dim) } } }
            p?.services?.takeIf { it.isNotEmpty() }?.let { l -> Thin(); Fold("Servicios en marcha", null, "${l.size}", tag = "servicios") { l.forEach { w -> Line(w.name.substringAfterLast('.'), if (w.front) "con aviso" else if (w.asked) "iniciado" else "conectado") } } }
            p?.exits?.takeIf { it.isNotEmpty() }?.let { l -> Thin(); Fold("Las últimas veces que terminó", null, "${l.size}", tag = "cierres") { l.take(10).forEach { e -> Line(ago(e.at), e.by.title, about = if (e.process != pkg) e.process.removePrefix(pkg) else null) } } }
        }
    }
}

/** One of the decisions about an app, if this phone has it. */
@Composable
private fun Decision(s: Setting<*>) {
    val desk = LocalDesk.current
    val live by remember(s) { desk.engine.live(s) }.collectAsStateWithLifecycle()
    if (!live.here || live.value == null) return
    Thin(); ItemRow(s, name = s.title.substringAfter(" · ").replaceFirstChar { it.titlecase(ES) }, sure = if (s.id.endsWith(":" + AppItems.LIVE) && live.value == true) "Desaparece de la lista de apps y deja de funcionar hasta que la vuelvas a activar desde acá. No se borran sus datos." else null)
}
