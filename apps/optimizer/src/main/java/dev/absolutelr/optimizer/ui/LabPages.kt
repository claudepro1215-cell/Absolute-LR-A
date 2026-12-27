package dev.absolutelr.optimizer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.adaptive.Finding
import dev.absolutelr.adaptive.Fix
import dev.absolutelr.adaptive.Grade
import dev.absolutelr.adaptive.Judge
import dev.absolutelr.adaptive.Judged
import dev.absolutelr.adaptive.Note
import dev.absolutelr.adaptive.Sample
import dev.absolutelr.adaptive.Sum
import dev.absolutelr.adaptive.Verdict
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.Slab
import dev.absolutelr.design.space.Space
import dev.absolutelr.link.LinkState
import dev.absolutelr.optimizer.BuildConfig
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---------------------------------------------------------------- diagnosis

/** What was found, with the proof, and what was looked at without finding anything. */
@Composable
fun DiagnosisPage() {
    val desk = LocalDesk.current; val deck = desk.deck
    val r by deck.report.collectAsStateWithLifecycle(); val busy by deck.busy.collectAsStateWithLifecycle()
    Sheaf(Page.DIAGNOSIS) { list ->
        val x = r
        part("sum", list, "LR System Diagnostics", depth = 0) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Pip(if (x == null) Space.Dim else x.worst.tint()); Spacer(Modifier.width(10.dp)); LrText(x?.headline ?: "Mirando…", style = Lr.type.title) }
                    LrText(if (x == null) busy?.step.orEmpty() else "${x.checks.count { it.missing == null }} revisiones, ${ago(x.at)}", Modifier.padding(start = 18.dp), style = Lr.type.caption, color = Space.Titanium)
                }
                WordButton("Repetir", Modifier.testTag("mirar"), enabled = busy == null) { desk.asks.diagnose() }
            }
        }
        if (x != null) {
            items(x.findings, key = { it.id }) { f -> Found(f, Modifier.lens(list, f.id)) }
            if (x.findings.isEmpty()) item("well") { Say("No encontré nada para corregir. Abajo está lo que miré.", Modifier.lens(list, "well"), tint = Space.Titanium) }
            part("checks", list, "Lo que miré", depth = 4) {
                val seen = x.checks.filter { it.missing == null }; val blind = x.checks.filter { it.missing != null }
                seen.forEachIndexed { i, c -> if (i > 0) Thin(); Line(c.title, if (c.found == 0) "Bien" else "${c.found}", if (c.found == 0) Space.Mint else Space.Amber) }
                if (blind.isNotEmpty()) { Thin(); Fold("No pude mirar", "Sin esto no digo nada: ni bien ni mal", "${blind.size}", tag = "ciego") { blind.forEach { c -> Line(c.title, c.missing.orEmpty(), Space.Dim) } } }
            }
        }
        item("why") { Say("Cada problema sale de algo que se midió en este teléfono, y está escrito al lado. No hay puntaje ni porcentaje de «optimización»: no existe una medida así.", Modifier.lens(list, "why")) }
    }
}

@Composable
private fun Found(f: Finding, modifier: Modifier) {
    val desk = LocalDesk.current; val spot = remember { Spot() }
    Slab(modifier.spot(spot).testTag("hallazgo.${f.id}"), depth = when (f.grade) { Grade.URGENT -> 0; Grade.STRONG -> 1; Grade.MILD -> 2; Grade.INFO -> 4 }) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Tag(f.grade.title, f.grade.tint()); if (f.auto) { Spacer(Modifier.width(8.dp)); LrText("LR lo puede corregir", style = Lr.type.caption, color = Space.Dim) } }
            Spacer(Modifier.height(8.dp)); LrText(f.title, style = Lr.type.headline)
            Spacer(Modifier.height(4.dp)); LrText(f.evidence, style = Lr.type.label, color = Space.Titanium)
            Spacer(Modifier.height(8.dp)); LrText("Por qué", style = Lr.type.caption, color = Space.Sky); LrText(f.cause, style = Lr.type.caption, color = Space.Titanium)
            Spacer(Modifier.height(6.dp)); LrText("Qué hacer", style = Lr.type.caption, color = Space.Sky); LrText(f.advice, style = Lr.type.caption, color = Space.Titanium)
            f.fix?.let { x ->
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                    WordButton(x.label, Modifier.testTag("arreglar.${f.id}"), strong = f.auto) {
                        when (x) {
                            is Fix.Page -> Page.of(x.page)?.let { (p, what) -> desk.go(p, spot.rect(), what) }
                            is Fix.Door -> desk.engine.item(x.item)?.let { desk.open(it.official) }
                            is Fix.Ask -> Permit.entries.firstOrNull { it.id == x.permit }?.let(desk.ask)
                            is Fix.Limit -> desk.sure(Sure("¿Restringirla?", "Deja de trabajar en segundo plano hasta que la abras. Puede retrasar sus avisos. Se deshace desde el historial o desde su ficha.", "Restringir") { desk.asks.fix(f) })
                            is Fix.Set -> if (x.setting.startsWith("app:")) desk.sure(Sure("¿Que no arranque sola?", "No empieza con el teléfono ni vuelve por su cuenta hasta que la abras. Si te avisa de algo, puede dejar de hacerlo. Se deshace desde el historial o desde su ficha.", "Quitarle el inicio") { desk.asks.fix(f) }) else desk.asks.fix(f)
                            else -> desk.asks.fix(f)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- automations

/** Everything that LR may do without being asked, each thing with its switch, what it needs and what it costs. */
@Composable
fun AutoPage() {
    val desk = LocalDesk.current; val deck = desk.deck; val asks = desk.asks
    val c by deck.choices.collectAsStateWithLifecycle(); val a by deck.access.collectAsStateWithLifecycle(); val own by deck.own.collectAsStateWithLifecycle(); val live by deck.live.collectAsStateWithLifecycle(); val notes by desk.notes.collectAsStateWithLifecycle()
    Sheaf(Page.AUTO) { list ->
        part("engine", list, "LR Adaptive Optimization Engine", depth = 1) {
            Flip("LR Adaptativo", "Ajusta el perfil a la temperatura, la batería, la memoria y la carga", c.adaptive, "auto.adaptar") { on -> asks.choose { it.copy(adaptive = on) } }; Thin()
            Flip("Motor en vivo", "Mira seguido mientras la pantalla está encendida y responde enseguida al calor. Android pide mostrar un aviso. Con la pantalla apagada no hace nada", c.live, "auto.vivo") { on -> if (on && !a.notify) desk.ask(Permit.NOTIFY); asks.choose { it.copy(live = on, adaptive = it.adaptive || on && !it.games && !it.heat) } }
            if (c.live) Pace("Mira cada", listOf(15 to "15 s", 30 to "30 s", 60 to "1 min"), c.pace, "ritmo") { v -> asks.choose { it.copy(pace = v) } }; Thin()
            Flip("Hacer lugar", if (c.room && !a.linked) "Encendido, pero sin Shizuku en marcha no puede cerrar nada: espera a que lo inicies" else "Si falta memoria, cierra lo mínimo entre lo que no hace nada. Nunca en un juego ni mientras vas y venís entre apps. Si no sirvió, espera cada vez más para insistir", c.room, "auto.lugar") { on -> if (on && !a.linked) desk.ask(Permit.LINK); asks.choose { it.copy(room = on, adaptive = it.adaptive || on) } }; Thin()
            Flip("Gaming al jugar", if (c.games && !a.usage) "Encendido, pero sin el acceso a datos de uso no sabe qué hay en pantalla" else "Pone el perfil Gaming mientras haya un juego en pantalla y vuelve al salir. Necesita el motor en vivo para darse cuenta enseguida", c.games, "auto.juegos") { on -> if (on && !a.usage) desk.ask(Permit.USAGE); asks.choose { it.copy(games = on) } }; Thin()
            Flip("Revisar después de reiniciar", "Si hay un perfil puesto, comprueba que siga todo en su lugar", c.boot, "auto.reinicio") { on -> asks.choose { it.copy(boot = on) } }
        }
        part("look", list, "Mirar", depth = 2) {
            Flip("Registro", "Una línea con memoria, batería y temperatura. Es lo que permite comparar antes y después", c.watch, "auto.registro") { on -> asks.choose { it.copy(watch = on) } }
            if (c.watch) Pace("Una cada", listOf(15 to "15 min", 30 to "30 min", 60 to "1 h"), c.every, "cada") { v -> asks.choose { it.copy(every = v) } }; Thin()
            Flip("Diagnóstico diario", "Una vez por día, y solo avisa si encuentra algo importante", c.daily, "auto.diario") { on -> if (on && !a.notify) desk.ask(Permit.NOTIFY); asks.choose { it.copy(daily = on) } }; Thin()
            Flip("Aviso de temperatura", if (c.live) "Te avisa apenas el teléfono empieza a frenarse por el calor, y qué había en pantalla" else "Te avisa cuando el teléfono se frena por el calor. Sin el motor en vivo, puede tardar lo que tarda un registro", c.heat, "auto.calor") { on -> if (on && !a.notify) desk.ask(Permit.NOTIFY); asks.choose { it.copy(heat = on) } }
        }
        val o = own
        part("cost", list, "Lo que gasta LR", depth = 3) {
            Line("Memoria, ahora", o?.let { mem(it.kb.toLong()) } ?: "…", about = "Con esta pantalla abierta"); Thin()
            Line("Cada registro", o?.each?.let { "${num(it / 1000f, 2)} s de procesador" } ?: "Todavía ninguno", about = o?.let { "${it.runs} en las últimas 24 h" }); Thin()
            Line("Motor en vivo", if (o?.live != null && live) "${num(o.live, 2)} % de un núcleo" else if (live) "Midiendo…" else "Apagado", about = o?.takeIf { live && it.live != null }?.let { "En ${clock((it.liveHours * 3_600_000).toLong())}, contando esta pantalla" })
            o?.mah?.let { Thin(); Line("Batería, según Android", "${num(it)} mAh", about = "Desde la última carga completa") }
        }
        if (!a.rest || a.autostart == false) part("let", list, "Para que HyperOS lo deje trabajar", depth = 3) {
            if (a.autostart == false) { Go("Inicio automático", "Sin esto no vuelve después de reiniciar", out = true, tag = "inicio") { asks.openAutostart() } }
            if (!a.rest) { if (a.autostart == false) Thin(); Go("Batería sin restricciones", "Sin esto, Android atrasa los registros", tag = "libre") { desk.ask(Permit.REST) } }
        }
        val mine = notes.filter { it.kind == Note.Kind.ENGINE || it.kind == Note.Kind.MEMORY || it.kind == Note.Kind.FAULT }.take(6)
        if (mine.isNotEmpty()) part("did", list, "Lo último que hizo", depth = 4) { mine.forEachIndexed { i, n -> if (i > 0) Thin(); Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) { LrText("${ago(n.at).replaceFirstChar { it.titlecase(ES) }} · ${n.kind.title}", style = Lr.type.caption, color = if (n.kind == Note.Kind.FAULT) Space.Amber else Space.Dim); LrText(n.text, style = Lr.type.label, color = Space.Titanium) } } }
    }
}

@Composable
private fun Pace(title: String, all: List<Pair<Int, String>>, now: Int, tag: String, onChoose: (Int) -> Unit) = Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    LrText(title, style = Lr.type.caption, color = Space.Titanium); Spacer(Modifier.width(12.dp)); Chips(all.map { it.second }, all.indexOfFirst { it.first == now }, tag = tag) { onChoose(all[it].first) }
}

// ---------------------------------------------------------------- before and after

private val WHEN = DateTimeFormatter.ofPattern("d/M", ES)
/** The records of a time with the same profile. */
private class Stretch(val profile: String, val all: List<Sample>) { val title: String get() = title(profile.ifEmpty { null }) }

@Composable
fun ComparePage() {
    val desk = LocalDesk.current; val deck = desk.deck
    val samples by deck.samples.collectAsStateWithLifecycle(); val capacity by deck.capacity.collectAsStateWithLifecycle(); val c by deck.choices.collectAsStateWithLifecycle()
    val by = remember(samples) { samples.groupBy { it.profile }.map { (p, l) -> Stretch(p, l) }.filter { it.all.size >= 2 }.sortedByDescending { it.all.last().at } }
    var after by remember(by.size) { mutableIntStateOf(by.indexOfFirst { it.profile == c.profile.orEmpty() }.coerceAtLeast(0)) }
    var before by remember(by.size) { mutableIntStateOf(by.indices.firstOrNull { it != after && by[it].profile.isEmpty() } ?: by.indices.firstOrNull { it != after } ?: 0) }
    Sheaf(Page.COMPARE) { list ->
        if (by.size < 2) {
            part("few", list, depth = 1) {
                Column(Modifier.padding(16.dp)) {
                    LrText("Todavía no hay con qué comparar", style = Lr.type.headline); Spacer(Modifier.height(6.dp))
                    LrText("Hace falta un tiempo sin perfil y otro con uno puesto. Lo ideal son dos días parecidos de cada lado: usá el teléfono normal, elegí un perfil y volvé acá.", style = Lr.type.label, color = Space.Titanium)
                }
                Thin(); Line("Registros guardados", "${samples.size}", about = samples.firstOrNull()?.let { "Desde ${ago(it.at)}" } ?: if (c.watch) "El primero llega en unos minutos" else "El registro está apagado")
                if (!c.watch) { Thin(); Go("Encender el registro", "En Automatizaciones", Page.AUTO.icon) { desk.go(Page.AUTO, it.rect(), null) } }
            }
        } else {
            val a = by[before.coerceIn(by.indices)]; val b = by[after.coerceIn(by.indices)]
            item("pick") { Column(Modifier.lens(list, "pick")) {
                Heading("Antes"); Spacer(Modifier.height(6.dp)); Chips(by.map { it.title }, before, tag = "antes") { before = it }
                Heading("Después"); Spacer(Modifier.height(6.dp)); Chips(by.map { it.title }, after, tag = "despues") { after = it }
            } }
            val all = Judge.all(Sum(a.all, capacity), Sum(b.all, capacity))
            part("result", list, "${a.title} → ${b.title}", depth = 1) { all.forEachIndexed { i, j -> if (i > 0) Thin(); Result(j) } }
            item("how") { Say("Dice «mejor» o «peor» solo si la diferencia se nota y es muy difícil que sea casualidad (menos de 1 en 50). Dos semanas distintas no son iguales: calor, señal y uso también cambian estos números.", Modifier.lens(list, "how")) }
            part("which", list, "De dónde sale", depth = 3) {
                listOf(a, b).forEachIndexed { i, s -> if (i > 0) Thin(); val z = ZoneId.systemDefault(); Line(s.title, "${s.all.size} registros", about = "Del ${WHEN.format(Instant.ofEpochMilli(s.all.first().at).atZone(z))} al ${WHEN.format(Instant.ofEpochMilli(s.all.last().at).atZone(z))} · ${num(Sum(s.all, null).hours, 0)} h") }
            }
            val start = b.all.first().at; val near = samples.filter { it.total > 0 && it.at in start - 4 * 86_400_000L..start + 4 * 86_400_000L }
            if (near.size > 8 && a.all.first().at < start) part("line", list, depth = 3) { Column(Modifier.padding(16.dp)) { Graph("Memoria disponible", near.map { Dot(it.at, it.available * 100f / it.total) }, "%", low = 0f, high = 100f, split = start to b.title) } }
        }
    }
}

@Composable
private fun Result(j: Judged) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        LrText(j.title, style = Lr.type.label)
        val a = j.before; val b = j.after
        LrText(if (a == null || b == null) "Faltan registros" else "${num(a, if (j.id == "off") 2 else 1)} → ${num(b, if (j.id == "off") 2 else 1)} ${j.unit}", style = Lr.type.label, color = Space.Titanium)
        LrText(if (j.id == "lost") "${j.n.first} h y ${j.n.second} h de registro" else "${j.n.first} y ${j.n.second} mediciones", style = Lr.type.caption, color = Space.Dim)
    }
    Spacer(Modifier.width(10.dp)); Tag(j.verdict.title, when (j.verdict) { Verdict.BETTER -> Space.Mint; Verdict.WORSE -> Space.Red; Verdict.SAME -> Space.Sky; Verdict.SHORT -> Space.Dim })
}

// ---------------------------------------------------------------- advanced

/** What Android lets each kind of access do, how each one is given, and how to undo everything. */
@Composable
fun AdvancedPage() {
    val desk = LocalDesk.current; val deck = desk.deck; val asks = desk.asks
    val a by deck.access.collectAsStateWithLifecycle(); val apps by deck.apps.collectAsStateWithLifecycle(); val changes by desk.engine.journal.all.collectAsStateWithLifecycle()
    val pkg = BuildConfig.APPLICATION_ID
    val n = remember(changes) { desk.engine.moved().size }; val restricted = remember(changes) { desk.engine.moved().keys.count { it.startsWith("app:") } }
    Sheaf(Page.ADVANCED) { list ->
        part("have", list, "Qué tiene LR ahora", depth = 1) {
            Step("Lo básico", "Lo que Android le da a cualquier app, y los permisos que das en sus pantallas", true); Thin(); Step("Permisos fijos", "Animaciones, desenfoque, batería adaptable, búsquedas de redes e informes. Se dan una vez y siguen después de reiniciar", a.secure && a.dump); Thin()
            Step("Shizuku en marcha", "Memoria de cada app, cerrar, compactar, restringir, preparar, frecuencia de pantalla y modos de HyperOS", a.linked); Thin(); Step("Root", "No se usa. Frecuencias, gobernadores, voltajes, tamaño de la ZRAM y servicios sueltos quedan afuera", null)
        }
        part("fixed", list, "Permisos fijos", depth = 2) {
            if (a.secure && a.dump) Say("Ya están dados. No hace falta Shizuku para lo que cambian los perfiles, salvo la frecuencia de pantalla y los modos de HyperOS.", tint = Space.Titanium)
            else {
                if (a.linked) { Say("Shizuku está en marcha: LR se los puede dar solo, ahora.", tint = Space.Titanium); Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.End) { WordButton("Darlos", Modifier.testTag("fijar"), strong = true) { asks.settle() } } }
                val lines = listOf("WRITE_SECURE_SETTINGS", "DUMP", "PACKAGE_USAGE_STATS").map { "adb shell pm grant $pkg android.permission.$it" }
                Fold("Con una computadora", "Tres líneas, una sola vez, por cable", tag = "computadora", start = !a.linked) {
                    lines.forEach { Say(it, tint = Space.Ice) }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) { WordButton("Copiar", Modifier.testTag("copiar.adb")) { asks.copy(lines.joinToString("\n")) } }
                    Say("En Xiaomi hay que activar antes «Depuración USB (ajustes de seguridad)», en Opciones de desarrollador.")
                }
            }
        }
        part("link", list, "Shizuku", depth = 3) {
            Line("Estado", a.link.title, if (a.linked) Space.Mint else Space.Titanium); Thin(); Say(a.link.about)
            when (a.link) {
                LinkState.READY -> if (!(a.secure && a.dump)) Say("Aprovechalo para darle a LR los permisos fijos, acá arriba.")
                LinkState.DENIED -> Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.End) { WordButton("Pedir permiso", Modifier.testTag("shizuku.permiso"), strong = true) { asks.connect() } }
                LinkState.STOPPED -> { Say("Para iniciarlo sin computadora: conectate a una red Wi‑Fi, activá «Depuración inalámbrica» en Opciones de desarrollador, y en Shizuku tocá «Iniciar». La red puede no tener internet."); Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) { WordButton("Opciones de desarrollador") { desk.engine.item("system.developer")?.let { desk.open(it.official) } }; WordButton("Abrir Shizuku", strong = true) { asks.openShizuku() } } }
                LinkState.ABSENT -> Say("Es una app libre y gratuita (github.com/RikkaApps/Shizuku). Es opcional: sin ella funciona todo lo de «Lo básico», y lo fijo se puede dar con una computadora.")
            }
        }
        part("kinds", list, "Qué se puede y qué no", depth = 4) {
            Fold("Sin nada especial", "Diagnóstico, registros, brillo, sonido, uso y almacenamiento", tag = "nivel.a") { Say("Brillo, giro, letra, apagado, volúmenes, tonos y No molestar. Memoria total, carga de los núcleos, temperatura, batería y almacenamiento. Uso de cada app, datos y tamaño, con el acceso a datos de uso. Instaladores viejos y archivos que quedaron, con el acceso a todos los archivos.") }; Thin()
            Fold("Con permisos fijos", "Una vez, con Shizuku o una computadora", tag = "nivel.b") { Say("Escalas de animación, toque largo, desenfoque, batería adaptable, espera de apps, búsqueda por Bluetooth y datos móviles siempre listos. Servicios en marcha, por qué se cerró cada app, sensores de temperatura, gasto por app y qué apps están preparadas.") }; Thin()
            Fold("Con Shizuku en marcha", "Hay que iniciarlo después de cada reinicio", tag = "nivel.c") { Say("Memoria y procesador de cada app, cerrar, compactar, detener, restringir, inicio automático, desactivar, preparar, medir aperturas, liberar cachés, frecuencia máxima de pantalla, ahorro y modo rendimiento de HyperOS.") }; Thin()
            Fold("No sin root", "Ninguna app honesta te lo puede ofrecer", tag = "nivel.d") { Say("Frecuencias, gobernadores y voltajes de CPU y GPU; límites térmicos; tamaño y algoritmo de la ZRAM; apagar un servicio suelto; saltarse las reglas de batería de HyperOS; borrar componentes del sistema.") }
        }
        part("back", list, "Dejar todo como antes de LR", depth = 2) {
            Say(if (n == 0) "LR no tiene nada cambiado." else "Hay $n ${if (n == 1) "ajuste distinto" else "ajustes distintos"} de como ${if (n == 1) "estaba" else "estaban"} antes de LR" + (if (restricted > 0) ", $restricted de ${if (restricted == 1) "una app" else "apps"}" else "") + ". El valor original de cada uno está guardado.", tint = Space.Titanium)
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp), horizontalArrangement = Arrangement.End) {
                WordButton("Restaurar todo", Modifier.testTag("restaurar"), enabled = n > 0) { desk.sure(Sure("¿Restaurar todo?", "Cada ajuste que LR movió vuelve al valor que tenía antes, y se apagan el perfil, el motor y lo automático. El historial queda.", "Restaurar") { asks.restore() }) }
            }
        }
    }
}

@Composable
private fun Step(title: String, about: String, on: Boolean?) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { LrText(title, style = Lr.type.body, color = if (on == true) Space.Ice else Space.Titanium); LrText(about, style = Lr.type.caption, color = Space.Dim) }
    Spacer(Modifier.width(10.dp)); Tag(when (on) { true -> "Sí"; false -> "Todavía no"; null -> "Nunca" }, when (on) { true -> Space.Mint; false -> Space.Amber; null -> Space.Dim })
}
