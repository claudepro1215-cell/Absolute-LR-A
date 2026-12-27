package dev.absolutelr.optimizer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.capabilities.Handset
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.capabilities.Proof
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.Space
import dev.absolutelr.engine.Door
import dev.absolutelr.engine.Engine
import dev.absolutelr.engine.Setting
import dev.absolutelr.optimizer.BuildConfig
import dev.absolutelr.optimizer.phone.Fluency
import dev.absolutelr.optimizer.phone.Frames
import dev.absolutelr.sysinfo.DeviceInfo
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val WHEN = DateTimeFormatter.ofPattern("d/M HH:mm", ES)

/** What this phone lets be changed, and how it is known. Nothing is taken for good because of the model: it says what was tried here and when. */
@Composable
fun PhonePage(handset: Handset, frames: Frames?) {
    val desk = LocalDesk.current; val c = LocalContext.current; val engine = desk.engine
    val tested by engine.tested.collectAsStateWithLifecycle(); val routes by engine.routes.collectAsStateWithLifecycle(); val access by desk.deck.access.collectAsStateWithLifecycle()
    var trying by remember { mutableStateOf(false) }
    val settings = here(remember { engine.items.filterIsInstance<Setting<*>>() }).filterIsInstance<Setting<*>>()
    val missing = remember(routes) { routes?.let { r -> engine.items.filter { it is Door && !r.containsKey(it.id) } }.orEmpty() }
    val device = remember { try { DeviceInfo.read() } catch (_: Exception) { null } }

    Sheaf(Page.PHONE) { list ->
        part("facts", list, depth = 1) {
            Line("Modelo", "${handset.name} (${handset.code})"); Thin(); device?.let { Line("Procesador", it.soc); Thin() }
            Line("Android", handset.android); Thin()
            if (handset.xiaomi) { Line("HyperOS", handset.hyper ?: "No lo informa"); Thin() }
            Line("Parche de seguridad", handset.patch); device?.let { Thin(); Line("Núcleo", it.kernel.take(40)) }
        }
        part("permits", list, "Permisos", depth = 2) {
            Permit.entries.forEachIndexed { i, p ->
                if (i > 0) Thin()
                val has = remember(tested, access) { engine.has(p) }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { LrText(p.title); LrText(p.gives, style = Lr.type.caption, color = Space.Dim) }
                    Spacer(Modifier.width(12.dp))
                    if (has) LrText("Dado", style = Lr.type.label, color = Space.Mint) else WordButton("Dar", Modifier.testTag("dar.${p.id}"), strong = true) { desk.ask(p) }
                }
            }
        }
        part("settings", list, "Lo que LR cambia", depth = 3) {
            settings.forEachIndexed { i, s ->
                if (i > 0) Thin()
                val a = remember(tested) { engine.answer(s.id) }
                Line(s.title, when (a.proof) { Proof.WORKS -> "Funciona · ${date(a.at)}"; Proof.REFUSED -> "No respondió · ${date(a.at)}"; Proof.UNTRIED -> "Sin probar acá" }, when (a.proof) { Proof.WORKS -> Space.Mint; Proof.REFUSED -> Space.Amber; Proof.UNTRIED -> Space.Dim })
            }
        }
        item("try") {
            Column(Modifier.lens(list, "try")) {
                LrText("La prueba mueve un paso los ajustes que no se notan y los deja como estaban. Los demás se comprueban cada vez que los usás.", Modifier.padding(horizontal = 6.dp), style = Lr.type.caption, color = Space.Dim)
                Spacer(Modifier.height(10.dp))
                WordButton(if (trying) "Probando…" else "Probar este teléfono", Modifier.testTag("probar"), strong = true, enabled = !trying) { if (!engine.has(Permit.WRITE)) desk.ask(Permit.WRITE) else { trying = true; engine.tryAll { trying = false } } }
            }
        }
        part("doors", list, "Accesos a ${desk.settings}", depth = 4) { Line("Encontrados", routes?.let { "${it.size}" } ?: "…"); if (missing.isNotEmpty()) { Thin(); Line("No están en este teléfono", missing.joinToString { it.title }) } }
        part("frames", list, "Fluidez de esta sesión", depth = 5) { Session(frames) }
        item("report") {
            Column(Modifier.lens(list, "report")) {
                WordButton("Copiar informe", Modifier.testTag("informe")) { desk.asks.copy(report(handset, engine, desk.asks, frames?.read(c.display?.refreshRate?.roundToInt() ?: 60))) }
                LrText("Nada sale del teléfono si no lo pegás en algún lado.", Modifier.padding(horizontal = 6.dp, vertical = 8.dp), style = Lr.type.caption, color = Space.Dim)
            }
        }
    }
}

private fun date(at: Long): String = WHEN.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

/** What is needed to know how it went on this phone. Nothing personal, and it only leaves if the person pastes it somewhere. */
internal fun report(h: Handset, engine: Engine, asks: Asks, fluency: Fluency?): String = buildString {
    appendLine("LR Optimizer ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    appendLine("${h.name} (${h.code}) · Android ${h.android} · HyperOS ${h.hyper ?: "—"} · parche ${h.patch}")
    appendLine("Permisos: " + Permit.entries.joinToString { "${it.title}: ${if (engine.has(it)) "sí" else "no"}" })
    append(asks.report())
    appendLine("Fluidez: ${fluency?.text() ?: "sin datos"}")
    appendLine(); appendLine("Ajustes")
    for (s in engine.items.filterIsInstance<Setting<*>>()) { val a = engine.answer(s.id); val l = engine.live(s).value; appendLine("- ${s.title}: ${if (!l.here) "no está" else l.text ?: "sin leer"} · ${when (a.proof) { Proof.WORKS -> "funciona"; Proof.REFUSED -> "no respondió"; Proof.UNTRIED -> "sin probar" }}") }
    val r = engine.routes.value.orEmpty()
    appendLine(); appendLine("Pantallas que no están: " + engine.items.filter { it is Door && !r.containsKey(it.id) }.joinToString { it.title }.ifEmpty { "ninguna" })
    engine.journal.all.value?.filter { !it.ok }?.take(8)?.takeIf { it.isNotEmpty() }?.let { l -> appendLine(); appendLine("Cambios que no se aplicaron"); l.forEach { appendLine("- ${it.title}: ${it.was} → ${it.now}. ${it.why}") } }
}
