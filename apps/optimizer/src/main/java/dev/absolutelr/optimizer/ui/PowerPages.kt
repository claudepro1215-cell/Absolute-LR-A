package dev.absolutelr.optimizer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.adaptive.Judge
import dev.absolutelr.adaptive.Motion
import dev.absolutelr.adaptive.Sum
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.HoleSwitch
import dev.absolutelr.design.space.Slab
import dev.absolutelr.design.space.Space
import dev.absolutelr.design.space.touchable
import dev.absolutelr.engine.Setting
import dev.absolutelr.optimizer.phone.Apps
import dev.absolutelr.optimizer.phone.Fluency
import dev.absolutelr.optimizer.phone.Frames
import dev.absolutelr.optimizer.phone.Left
import dev.absolutelr.optimizer.phone.Size as Taken
import dev.absolutelr.sysinfo.CpuCluster
import dev.absolutelr.sysinfo.ThermalLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private fun group(c: CpuCluster): String = when (c.cpus.size) { 0 -> "Grupo"; 1 -> "Núcleo ${c.cpus.first()}"; else -> "Núcleos ${c.cpus.first()} a ${c.cpus.last()}" }

// ---------------------------------------------------------------- CPU

@Composable
fun CpuPage() {
    val deck = LocalDesk.current.deck; val desk = LocalDesk.current
    val v by deck.vital.collectAsStateWithLifecycle(); val t by deck.trace.collectAsStateWithLifecycle(); val loads by deck.loads.collectAsStateWithLifecycle(); val speeds by deck.speeds.collectAsStateWithLifecycle(); val samples by deck.samples.collectAsStateWithLifecycle()
    val past = remember(samples) { val from = System.currentTimeMillis() - 7 * 86_400_000L; samples.filter { it.at > from && it.cpu != null }.map { Dot(it.at, it.cpu!!.toFloat()) } }
    Sheaf(Page.CPU) { list ->
        val cpu = v?.cpu; val groups = v?.clusters.orEmpty()
        part("load", list, depth = 1) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) { LrText(cpu?.let { "${it.total.roundToInt()} %" } ?: "—", style = Lr.type.display); LrText(cpu?.way?.title ?: "Este teléfono no deja medirla", style = Lr.type.caption, color = Space.Dim) }
            }
            if (cpu != null && cpu.cores.isNotEmpty()) Cores(cpu.cores, groups.mapNotNull { it.cpus.firstOrNull() }, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
        }
        part("minutes", list, depth = 2) { Column(Modifier.padding(16.dp)) { Graph("Carga, estos minutos", dots(t.cpu, v?.at ?: 0), "%", low = 0f, high = 100f, short = true) } }
        if (groups.isNotEmpty()) part("speed", list, "Velocidad", depth = 3) {
            groups.forEachIndexed { i, g ->
                if (i > 0) Thin()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 11.dp)) {
                    Row { LrText(group(g), Modifier.weight(1f), style = Lr.type.label); LrText("${g.curMhz ?: "—"} de ${g.maxMhz ?: "—"} MHz", style = Lr.type.numeric, color = Space.Titanium) }
                    Spacer(Modifier.height(7.dp)); Meter((g.curMhz ?: 0).toFloat() / (g.maxMhz ?: 1))
                    speeds.getOrNull(i)?.takeIf { it.total > 0 }?.thirds()?.let { x -> LrText("Desde que encendió: ${(x[0] * 100).roundToInt()} % lento · ${(x[1] * 100).roundToInt()} % medio · ${(x[2] * 100).roundToInt()} % rápido", Modifier.padding(top = 6.dp), style = Lr.type.caption, color = Space.Dim) }
                    g.governor?.let { LrText("La maneja «$it»", style = Lr.type.caption, color = Space.Dim) }
                }
            }
        }
        if (t.mhz.count { it.isFinite() } > 2) part("prime", list, depth = 3) { Column(Modifier.padding(16.dp)) { Graph("Velocidad del núcleo más rápido", dots(t.mhz, v?.at ?: 0), "MHz", low = 0f, high = groups.lastOrNull()?.maxMhz?.toFloat(), short = true) } }
        if (past.size >= 4) part("days", list, depth = 4) { Column(Modifier.padding(16.dp)) { Graph("Carga media, los últimos días", past, "%", low = 0f, high = 100f) } }
        val l = loads
        part("who", list, "Quién la usa ahora", depth = 4) {
            val busy = l?.takeIf { it.exact }?.apps?.filter { (it.cpu ?: 0f) >= 0.5f }?.sortedByDescending { it.cpu }?.take(8)
            if (busy == null) Need("Android no lo cuenta", "Con el acceso avanzado se ve cuánto usa cada app en este momento.", Permit.LINK)
            else if (busy.isEmpty()) Say("Nadie: el teléfono está quieto.") else { busy.forEachIndexed { i, a -> if (i > 0) Thin(66.dp); AppRow(a, true, cpu = true) }; Say("Porcentaje de un núcleo: con ${cpu?.cores?.size ?: 8}, todo el procesador son ${(cpu?.cores?.size ?: 8) * 100} %.") }
        }
        item("why") { Say("Acá no hay controles de frecuencia, voltaje ni gobernador porque sin root no existen: el núcleo de Android no se los da a ninguna app, tampoco a través de ADB. Lo que sí cambia el ritmo son el ahorro de batería y el modo rendimiento de HyperOS, que están en los perfiles y en Batería.", Modifier.lens(list, "why")) }
        item("go") { val s = remember { Spot() }; Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { WordButton("Ir a Batería y temperatura", Modifier.spot(s)) { desk.go(Page.BATTERY, s.rect(), "power.fast") } } }
    }
}

// ---------------------------------------------------------------- GPU

@Composable
fun GpuPage(frames: Frames?) {
    val desk = LocalDesk.current; val deck = desk.deck
    val v by deck.vital.collectAsStateWithLifecycle(); val t by deck.trace.collectAsStateWithLifecycle(); val card by deck.card.collectAsStateWithLifecycle(); val sensors by deck.sensors.collectAsStateWithLifecycle()
    Sheaf(Page.GPU) { list ->
        val g = v?.gpu
        part("card", list, depth = 1) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp)) { LrText(card?.name ?: "Placa de video", style = Lr.type.title); LrText(listOfNotNull(card?.gles?.let { "OpenGL ES $it" }, card?.vulkan?.let { "Vulkan $it" }).joinToString(" · ").ifEmpty { "…" }, style = Lr.type.caption, color = Space.Titanium) }
            card?.driver?.let { Thin(); Line("Controlador", it, about = "Se actualiza con HyperOS") }
            Thin(); Line("Frecuencia", g?.mhz?.let { "$it MHz" + (g.top?.let { t -> " de $t" } ?: "") } ?: "Reservada", if (g?.mhz == null) Space.Dim else Space.Ice)
            Thin(); Line("Carga", g?.busy?.let { "$it %" } ?: "Reservada", if (g?.busy == null) Space.Dim else Space.Ice)
            sensors?.filter { it.type == 1 }?.maxByOrNull { it.celsius }?.let { Thin(); Line("Temperatura", "${num(it.celsius)} °C") }
            if (g == null) Say("El fabricante reserva la frecuencia y la carga para el sistema: en este teléfono no se dejan leer.")
        }
        if (t.gpu.count { it.isFinite() } > 2) part("minutes", list, depth = 2) { Column(Modifier.padding(16.dp)) { Graph(if (g?.busy != null) "Carga, estos minutos" else "Frecuencia, estos minutos", dots(t.gpu, v?.at ?: 0), if (g?.busy != null) "%" else "MHz", low = 0f, short = true) } }
        part("screen", list, "Lo que dibuja", depth = 2) { Items(listOf("screen.size", "screen.hdr")); Thin(); Line("La pantalla, ahora", v?.hz?.let { "$it Hz" } ?: "—") }
        part("frames", list, "Cuadros", depth = 3) { Session(frames); Thin(); Go("Medir otra app", "En la ficha de cada app: «Contar los cuadros»", Page.PROCESSES.icon, tag = "ir.processes") { desk.go(Page.PROCESSES, it.rect(), null) } }
        item("why") { Say("No hay overclock ni «forzar GPU»: lo primero no existe sin root, y lo segundo es una opción de desarrollador que ya casi no cambia nada, porque las apps de hoy dibujan con ella desde el principio. Los FPS de los juegos los mide y los maneja LR Gaming.", Modifier.lens(list, "why")) }
    }
}

/** How the frames of LR itself have gone since it was opened, in the words of Android. */
@Composable
internal fun Session(frames: Frames?) {
    val c = LocalContext.current; var f by remember { mutableStateOf<Fluency?>(null) }
    InSight(frames) { while (frames != null) { f = frames.read(c.display?.refreshRate?.roundToInt() ?: 60); delay(2_000) } }
    val x = f
    if (x == null) Say("Recorré un poco LR Optimizer y volvé: acá aparece cuántos de sus cuadros llegaron tarde.") else {
        Line("LR Optimizer, esta sesión", "${num(x.share)} % tarde", if (x.share < 5) Space.Mint else Space.Amber, about = "${x.frames} cuadros a ${x.hz} Hz"); Thin(); Line("Cuánto tardan", "${num(x.median)} ms", about = "95 de cada 100, en menos de ${num(x.high)} ms")
    }
}

// ---------------------------------------------------------------- fluency

@Composable
fun FlowPage(focus: String?, frames: Frames?) {
    val desk = LocalDesk.current
    val at = rememberLazyListState(when (focus) { "flow.hold" -> 2; "flow.rate", "flow.blur", "flow.blurred" -> 3; else -> 0 }, LocalPeek.current)
    Sheaf(Page.FLOW, focus, list = at) { list ->
        item("missing") { Missing(Permit.DEEP, "flow.window", Modifier.lens(list, "missing")) }
        part("moves", list, "Animaciones", depth = 1) { Feel(); Thin(); Items(listOf("flow.window", "flow.transition", "flow.animator"), focus); Thin(); Trial() }
        part("touch", list, "Toque", depth = 2) { Items(listOf("flow.hold"), focus) }
        part("screen", list, "Pantalla", depth = 3) { Items(listOf("flow.rate", "flow.blur", "flow.blurred"), focus) }
        part("frames", list, "Cómo va", depth = 4) { Session(frames) }
        part("doors", list, "En ${desk.settings}", depth = 5) { Items(listOf("screen.rate", "privacy.accessibility", "system.developer")) }
        item("why") { Say("Acortar una animación no hace más rápido al procesador: hace que esperes menos. A 0,5× todo tarda la mitad en mostrarse; en «Sin animación», algunas apps que esperan el final de un movimiento pueden comportarse raro.", Modifier.lens(list, "why")) }
    }
}

/** Faster, in between or whole: the three scales at once. They are the same three settings that are below, one by one. */
@Composable
private fun Feel() {
    val desk = LocalDesk.current
    @Composable fun now(id: String): Float? { val s = remember(id) { desk.engine.item(id) as? Setting<*> } ?: return null; val l by remember(s) { desk.engine.live(s) }.collectAsStateWithLifecycle(); return l.value as? Float }
    val m = Motion.of(now("flow.window"), now("flow.transition"), now("flow.animator"))
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp)) {
        Chips(Motion.entries.map { it.title }, m?.ordinal ?: -1, tag = "sensacion") { desk.asks.motion(Motion.entries[it]) }
        LrText(m?.about ?: "Una mezcla tuya.", Modifier.padding(start = 2.dp, top = 8.dp), style = Lr.type.caption, color = Space.Dim)
    }
}

/** The same movement, as the phone comes and as it is now. */
@Composable
private fun Trial() {
    val desk = LocalDesk.current; val scope = rememberCoroutineScope()
    val s = remember { desk.engine.item("flow.window") as? Setting<*> } ?: return
    val live by remember(s) { desk.engine.live(s) }.collectAsStateWithLifecycle()
    val scale = live.value as? Float ?: 1f
    val a = remember { Animatable(0f) }; val b = remember { Animatable(0f) }
    fun run() { scope.launch { a.snapTo(0f); a.animateTo(1f, tween(300)) }; scope.launch { b.snapTo(0f); if (scale == 0f) b.snapTo(1f) else b.animateTo(1f, tween((300 * scale).roundToInt())) } }
    Column(Modifier.fillMaxWidth().touchable(said = "Repetir") { run() }.testTag("muestra").padding(horizontal = 16.dp, vertical = 12.dp)) {
        listOf("De fábrica, 300 ms" to a, "Como está, ${(300 * scale).roundToInt()} ms" to b).forEach { (name, x) ->
            LrText(name, style = Lr.type.caption, color = Space.Dim); Spacer(Modifier.height(5.dp))
            Canvas(Modifier.fillMaxWidth().height(14.dp)) { val w = 44.dp.toPx(); drawRoundRect(Tint.Empty, cornerRadius = CornerRadius(size.height / 2), alpha = 0.5f); drawRoundRect(Space.Beam, Offset((size.width - w) * x.value, 0f), Size(w, size.height), CornerRadius(size.height / 2)) }
            Spacer(Modifier.height(9.dp))
        }
        LrText("Tocá para comparar", style = Lr.type.caption, color = Space.Titanium)
    }
}

/** Said once, at the top, if [id] waits for [p]. */
@Composable
internal fun Missing(p: Permit, id: String, modifier: Modifier = Modifier) {
    val desk = LocalDesk.current
    val s = remember(id) { desk.engine.item(id) as? Setting<*> } ?: return
    val live by remember(s) { desk.engine.live(s) }.collectAsStateWithLifecycle()
    if (live.missing != null) Slab(modifier, depth = 0) { Need("Se ven, y todavía no se cambian", "Android reserva estos ajustes. El permiso se da una sola vez y queda.", p) }
}

// ---------------------------------------------------------------- battery and heat

@Composable
fun BatteryPage(focus: String?) {
    val desk = LocalDesk.current; val deck = desk.deck
    val v by deck.vital.collectAsStateWithLifecycle(); val t by deck.trace.collectAsStateWithLifecycle(); val sensors by deck.sensors.collectAsStateWithLifecycle(); val spent by deck.spent.collectAsStateWithLifecycle(); val day by deck.day.collectAsStateWithLifecycle()
    val apps by deck.apps.collectAsStateWithLifecycle(); val samples by deck.samples.collectAsStateWithLifecycle(); val capacity by deck.capacity.collectAsStateWithLifecycle(); val traffic by deck.traffic.collectAsStateWithLifecycle(); val access by deck.access.collectAsStateWithLifecycle()
    val at = rememberLazyListState(when { focus == null -> 0; focus.startsWith("power.") -> 4; focus.startsWith("radio.") -> 5; else -> 6 }, LocalPeek.current)
    Sheaf(Page.BATTERY, focus, list = at) { list ->
        val b = v?.battery; val now = System.currentTimeMillis()
        part("now", list, depth = 1) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) { LrText(v?.level?.let { "$it %" } ?: "—", style = Lr.type.display); LrText(b?.status?.value.orEmpty() + (b?.source?.value?.takeIf { v?.plugged == true }?.let { " · ${it.lowercase()}" } ?: ""), style = Lr.type.caption, color = Space.Titanium) }
                Column(horizontalAlignment = Alignment.End) { LrText(v?.watts?.let { "≈ ${num(it)} W" } ?: "—", style = Lr.type.title); LrText(if (v?.plugged == true) "entrando" else "saliendo", style = Lr.type.caption, color = Space.Titanium) }
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) { Graph("Energía, estos minutos", dots(t.watts, v?.at ?: 0), "W", low = 0f, digits = 1, short = true) }
            Thin(); Line("Tensión y corriente", listOfNotNull(b?.voltageMv?.value?.let { "${num(it / 1000f, 2)} V" }, b?.currentMa?.value?.let { "${kotlin.math.abs(it)} mA" }).joinToString(" · ").ifEmpty { "No lo informa" }); Thin()
            Line("Carga que le queda", b?.chargeMah?.value?.let { "$it mAh" } ?: "No lo informa", about = capacity?.let { "Llena serían unos ${(it / 1000f / 50).roundToInt() * 50} mAh, por el contador del teléfono" }); Thin()
            Line("Salud", b?.health?.value ?: "No la informa", about = b?.cycleCount?.value?.takeIf { it > 0 }?.let { "$it ciclos de carga" })
        }
        part("heat", list, "Temperatura", depth = 2) {
            val level = v?.thermal?.level?.value
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) { LrText(v?.celsius?.let { "${num(it)} °C" } ?: "—", Modifier.weight(1f), style = Lr.type.title); if (level != null) Tag(level.label, when { level >= ThermalLevel.SEVERE -> Space.Red; level >= ThermalLevel.MODERATE -> Space.Amber; else -> Space.Mint }) }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) { Graph("Batería, estos minutos", dots(t.celsius, v?.at ?: 0), "°C", digits = 1, short = true) }
            v?.thermal?.headroom?.value?.let { h -> Thin(); Line("Qué tan cerca está del límite", "${(h * 100).roundToInt()} %", if (h >= 0.9f) Space.Amber else Space.Ice, about = "100 % es cuando el teléfono baja la velocidad con fuerza. Es el pronóstico de Android a 10 segundos") }
            if (t.margin.count { it.isFinite() } > 5) Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { Graph("Cercanía al límite, estos minutos", dots(t.margin.map { it * 100 }, v?.at ?: 0), "%", low = 0f, high = 100f, short = true) }
            sensors?.takeIf { it.isNotEmpty() }?.let { l -> Thin(); Fold("Sensores del fabricante", l.maxByOrNull { it.celsius }?.let { "El más alto: ${it.what}, ${num(it.celsius)} °C" }, "${l.size}", tag = "sensores") { l.forEach { s -> Line(s.what, "${num(s.celsius)} °C", about = s.name + (s.severe?.let { " · límite ${num(it, 0)} °C" } ?: "")) } } }
            v?.thermal?.zones?.value?.takeIf { sensors.isNullOrEmpty() && it.isNotEmpty() }?.let { l -> Thin(); Fold("Zonas térmicas", null, "${l.size}", tag = "zonas") { l.forEach { z -> Line(z.name, "${num(z.tempC)} °C") } } }
            Say("LR no toca los límites térmicos del teléfono ni intenta evitarlos: están para que no se dañe.")
        }
        part("life", list, "Cuánto dura", depth = 3) {
            val sum = remember(samples, capacity) { Sum(samples.filter { it.at > now - 7 * 86_400_000L }, capacity) }
            val on = Judge.median(sum.on); val off = Judge.median(sum.off)
            Line("Con la pantalla encendida", on?.let { "${num(it)} % por hora" } ?: "Faltan datos", if (on == null) Space.Dim else Space.Ice, about = on?.takeIf { it > 0.2f }?.let { "Unas ${num(100 / it)} h de pantalla con la carga completa" }); Thin()
            Line("Con la pantalla apagada", off?.let { "${num(it, 2)} % por hora" } ?: "Faltan datos", if (off == null) Space.Dim else Space.Ice, about = off?.let { "Una noche de 8 h se lleva ${num(it * 8)} %" })
            Say(if (on == null && off == null) "Se calcula con los registros de cada 15 minutos, sin cargar. En un día o dos aparece." else "De los registros de los últimos 7 días, sin contar cuando carga.")
        }
        part("who", list, "En qué se va", depth = 3) {
            val s = spent?.second?.filter { it.mah > 0.5f }.orEmpty(); val all = s.sumOf { it.mah.toDouble() }.toFloat()
            if (s.isNotEmpty() && all > 0) {
                s.take(8).forEachIndexed { i, x -> val p = apps.values.firstOrNull { it.uid == x.uid }?.pkg ?: Apps.SYSTEM; if (i > 0) Thin(66.dp); UseRow(p, "${num(x.mah, 0)} mAh" + (x.behind.takeIf { it > 0.5f }?.let { " · ${num(it, 0)} de fondo" } ?: ""), "${num(x.mah * 100 / all)} %") }
                Say("Desde la última carga completa. Es la estimación de Android, no una medición.")
            } else if (day != null) {
                val l = day!!.apps.values.filter { it.behind > 5 * 60_000 && apps.containsKey(it.pkg) }.sortedByDescending { it.behind }.take(8)
                if (l.isEmpty()) Say("Nada trabajó de fondo por mucho tiempo hoy.") else l.forEachIndexed { i, u -> if (i > 0) Thin(66.dp); UseRow(u.pkg, "de fondo hoy" + (apps[u.pkg]?.uid?.let { traffic?.get(it) }?.behind?.takeIf { it > 1_048_576 }?.let { " · ${bytes(it)} de datos" } ?: ""), clock(u.behind)) }
                Say(if (access.told) "Android todavía no calculó cuánto gastó cada app: aparece después de usarlo un rato sin cargar." else "Cuánto gastó cada app solo se lo dice Android a quien tiene el permiso de informes.")
            } else Need("Falta un permiso", "Con el acceso a datos de uso se ve qué trabaja mientras no mirás.", Permit.USAGE)
        }
        part("modes", list, "Modos", depth = 4) { Items(listOf("power.saver", "power.fast", "power.adaptive", "power.standby"), focus) }
        part("radio", list, "Antenas", depth = 4) { Items(listOf("radio.wifi", "radio.ble", "radio.data"), focus) }
        part("doors", list, "En ${desk.settings}", depth = 5) { Items(listOf("battery", "battery.saver", "battery.apps")) }
    }
}

// ---------------------------------------------------------------- storage

@Composable
fun StoragePage() {
    val desk = LocalDesk.current; val deck = desk.deck
    val v by deck.vital.collectAsStateWithLifecycle(); val sizes by deck.sizes.collectAsStateWithLifecycle(); val grown by deck.grown.collectAsStateWithLifecycle(); val access by deck.access.collectAsStateWithLifecycle(); val apps by deck.apps.collectAsStateWithLifecycle(); val samples by deck.samples.collectAsStateWithLifecycle()
    var order by remember { mutableIntStateOf(0) }; var most by remember { mutableIntStateOf(15) }
    Sheaf(Page.STORAGE) { list ->
        part("all", list, depth = 1) {
            val n = v?.takeIf { it.size > 0 }
            Column(Modifier.padding(16.dp)) {
                LrText(n?.let { bytes(it.free) } ?: "—", style = Lr.type.display); LrText("libres de ${n?.let { bytes(it.size) } ?: "—"}", style = Lr.type.caption, color = Space.Titanium); Spacer(Modifier.height(14.dp))
                val s = sizes
                if (n != null && s != null) { val code = s.sumOf { it.code }; val cache = s.sumOf { it.cache }; val data = s.sumOf { it.data } - cache; val used = n.size - n.free; Whole(listOf(Part("Apps", code / 1024, Tint.One, bytes(code)), Part("Datos de las apps", data / 1024, Tint.Two, bytes(data)), Part("Cachés", cache / 1024, Tint.Three, bytes(cache)), Part("Archivos y sistema", (used - code - data - cache).coerceAtLeast(0) / 1024, Tint.Rest, bytes((used - code - data - cache).coerceAtLeast(0))), Part("Libre", n.free / 1024, Tint.Empty, bytes(n.free)))) }
                else if (n != null) Meter((n.size - n.free).toFloat() / n.size)
            }
        }
        val cache = sizes?.sumOf { it.cache }
        part("free", list, "Liberar", depth = 2) {
            Go("Cachés de las apps", if (cache == null) "Archivos que cada app puede volver a crear" else "${bytes(cache)} que las apps pueden volver a crear", tag = "caches") {
                sweep(desk, access.linked)
            }
            Thin(); Items(listOf("system.files", "system.storage"))
            Say("LR no toca fotos, videos ni documentos: eso se elige mirando, y el limpiador del teléfono ya los agrupa por tamaño.")
        }
        part("rest", list, "Lo que quedó de más", depth = 3) { Remains() }
        grown?.takeIf { it.second.isNotEmpty() }?.let { (since, g) -> part("grown", list, "Lo que más creció", depth = 2) { g.entries.sortedByDescending { it.value }.take(6).forEachIndexed { i, (p, mb) -> if (i > 0) Thin(66.dp); UseRow(p, "desde ${ago(since)}", "+${mem(mb * 1024)}") } } }
        if (samples.count { it.storage != null } >= 12) part("days", list, depth = 3) { Column(Modifier.padding(16.dp)) { Graph("Libre, los últimos días", samples.filter { it.storage != null }.map { Dot(it.at, it.storage!! / 1024f) }, "GB", digits = 1) } }
        val s = sizes
        if (!access.usage) part("need", list, "Por app", depth = 3) { Need("Falta un permiso", "Con el acceso a datos de uso se ve cuánto ocupa cada app.", Permit.USAGE) }
        else if (s == null) item("wait") { Say("Midiendo cada app…", Modifier.lens(list, "wait")) }
        else {
            item("order") { Column(Modifier.lens(list, "order")) { Heading("Por app"); Spacer(Modifier.height(6.dp)); Chips(listOf("Total", "Datos", "Caché"), order, tag = "orden") { order = it } } }
            val l = s.filter { apps.containsKey(it.pkg) }.let { a -> when (order) { 1 -> a.sortedByDescending { it.data - it.cache }; 2 -> a.sortedByDescending { it.cache }; else -> a } }
            itemsIndexed(l.take(most), key = { _, x -> x.pkg }) { i, x -> Slab(Modifier.lens(list, x.pkg), depth = (i / 3 + 3).coerceAtMost(6)) { UseRow(x.pkg, parts(x), bytes(when (order) { 1 -> x.data - x.cache; 2 -> x.cache; else -> x.all })) } }
            if (l.size > most) item("more") { Row(Modifier.fillMaxWidth().lens(list, "more"), horizontalArrangement = Arrangement.Center) { WordButton("Ver más") { most += 30 } } }
        }
    }
}
/** What the app itself takes is the rest: with three figures the last one did not fit. */
/** The caches, saying before what goes away, what does not, and what it is good for. */
internal fun sweep(desk: Desk, linked: Boolean) {
    if (!linked) desk.ask(Permit.LINK) else desk.sure(Sure("¿Liberar las cachés?", "Android borra los archivos temporales de todas las apps. No se pierden cuentas, chats, fotos ni partidas. Las apps van a tardar un poco más la próxima vez que abras cada una, y parte de ese lugar se vuelve a ocupar: sirve cuando falta espacio, no para que el teléfono ande más rápido.", "Liberar") { desk.asks.trim() })
}

private fun parts(s: Taken) = "datos ${bytes(s.data - s.cache)} · caché ${bytes(s.cache)}"

/** Files that nobody needs any more, by kind. Nothing comes chosen, and what goes to the bin can come back. */
@Composable
private fun Remains() {
    val desk = LocalDesk.current; val deck = desk.deck
    val access by deck.access.collectAsStateWithLifecycle(); val left by deck.left.collectAsStateWithLifecycle(); val bin by deck.bin.collectAsStateWithLifecycle(); val busy by deck.busy.collectAsStateWithLifecycle()
    if (!access.files) { Need("Falta un permiso", "Con el acceso a todos los archivos se ven los instaladores que ya usaste, las descargas a medias y las carpetas de apps que ya no están.", Permit.FILES); return }
    val l = left
    if (l == null) { Say("Buscando…"); return }
    var chosen by remember(l.size) { mutableStateOf(emptySet<Long>()) }
    fun id(x: Left) = x.scrap.papers.first().id
    if (l.isEmpty()) Say("No encontré instaladores, descargas a medias, informes de errores ni carpetas de apps que ya no estén.", tint = Space.Titanium)
    l.groupBy { it.scrap.kind }.entries.forEachIndexed { i, (kind, all) ->
        if (i > 0) Thin()
        Fold(kind.title, "${all.size} · ${kind.about}", bytes(all.sumOf { it.scrap.size }), tag = "resto.${kind.name.lowercase()}") {
            all.take(40).forEach { x ->
                val on = id(x) in chosen
                Row(Modifier.fillMaxWidth().testTag("resto.${x.scrap.name}").touchable(role = Role.Switch) { chosen = if (on) chosen - id(x) else chosen + id(x) }.semantics(mergeDescendants = true) { toggleableState = ToggleableState(on) }.heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { LrText(x.scrap.name, style = Lr.type.label, maxLines = 2); LrText(listOfNotNull(x.note, x.scrap.where, ago(x.scrap.at)).joinToString(" · "), style = Lr.type.caption, color = Space.Dim) }
                    Spacer(Modifier.width(10.dp)); LrText(bytes(x.scrap.size), style = Lr.type.numeric, color = Space.Titanium); Spacer(Modifier.width(12.dp)); HoleSwitch(on)
                }
            }
            if (all.size > 40) Say("Y ${all.size - 40} más chicos.")
        }
    }
    val go = l.map { it.scrap }.filter { it.papers.first().id in chosen }
    if (l.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.End) {
        WordButton(if (go.isEmpty()) "A la papelera" else "A la papelera · ${bytes(go.sumOf { it.size })}", Modifier.testTag("papelera.mandar"), strong = true, enabled = go.isNotEmpty() && busy == null) {
            desk.sure(Sure("¿Mandarlos a la papelera?", go.joinToString(limit = 6, truncated = "y ${go.size - 6} más") { it.name } + ". Van a la papelera de Android: durante 30 días los podés recuperar desde acá.", "Mandar") { desk.asks.toss(go) })
        }
    }
    if (bin.isNotEmpty()) {
        Thin()
        Fold("En la papelera", "${bin.size} · Android los borra solo a los 30 días", bytes(bin.sumOf { it.size }), tag = "papelera") {
            bin.sortedByDescending { it.at }.take(40).forEach { b ->
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { LrText(b.name, style = Lr.type.label, maxLines = 2); LrText("${bytes(b.size)} · ${ago(b.at)}", style = Lr.type.caption, color = Space.Dim) }
                    Spacer(Modifier.width(10.dp)); WordButton("Recuperar", Modifier.testTag("recuperar.${b.name}"), enabled = busy == null) { desk.asks.fetch(listOf(b)) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.End) {
                WordButton("Vaciar ahora", Modifier.testTag("papelera.vaciar"), enabled = busy == null) { desk.sure(Sure("¿Vaciar la papelera?", "${if (bin.size == 1) "Se borra 1 archivo" else "Se borran ${bin.size} archivos"} (${bytes(bin.sumOf { it.size })}) y no se pueden recuperar más.", "Borrar para siempre") { desk.asks.empty(bin) }) }
            }
        }
    }
}
