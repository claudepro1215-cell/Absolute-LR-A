package dev.absolutelr.optimizer.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.capabilities.Handset
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.capabilities.PhoneGrants
import dev.absolutelr.capabilities.Proof
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.Seam
import dev.absolutelr.design.space.Slab
import dev.absolutelr.design.space.Space
import dev.absolutelr.engine.Door
import dev.absolutelr.engine.Engine
import dev.absolutelr.engine.Setting
import dev.absolutelr.optimizer.BuildConfig
import dev.absolutelr.optimizer.phone.Fluency
import dev.absolutelr.optimizer.phone.Frames
import dev.absolutelr.optimizer.phone.Power
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val WHEN = DateTimeFormatter.ofPattern("d/M HH:mm", Locale("es", "AR"))

/** What this phone lets be changed, and how it is known. Nothing is taken for good because of the model: it says what was tried here and when. */
@Composable
fun PhonePage(handset: Handset, grants: PhoneGrants?, frames: Frames?, power: Power?) {
    val desk = LocalDesk.current
    val c = LocalContext.current
    val engine = desk.engine
    val tested by engine.tested.collectAsStateWithLifecycle()
    val routes by engine.routes.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    var trying by remember { mutableStateOf(false) }
    val settings = remember { engine.items.filterIsInstance<Setting<*>>() }
    val missing = remember(routes) { routes?.let { r -> engine.items.filter { it is Door && !r.containsKey(it.id) } }.orEmpty() }
    var fluency by remember { mutableStateOf<Fluency?>(null) }
    // while this page is open; it is the only thing of the app that looks at a clock
    LaunchedEffect(frames) { while (frames != null) { fluency = frames.read(c.display?.refreshRate?.toInt() ?: 60); delay(2000) } }

    Box(Modifier.fillMaxSize().testTag("pagina.phone")) {
        PageList(list) {
            item("facts") {
                Slab(Modifier.lens(list, "facts"), 1) {
                    Line("Modelo", "${handset.name} (${handset.code})"); Thin()
                    Line("Android", handset.android); Thin()
                    if (handset.xiaomi) { Line("HyperOS", handset.hyper ?: "No lo informa"); Thin() }
                    Line("Parche de seguridad", handset.patch)
                    if (power != null) { Thin(); Line("Energía ahora", listOfNotNull(power.watts?.let { "≈ ${tenth(it)} W" }, power.celsius?.let { "${tenth(it)} °C" }, if (power.charging) "cargando" else null).joinToString(" · ").ifEmpty { "No lo informa" }) }
                }
            }
            item("permits") {
                Column(Modifier.lens(list, "permits")) {
                    Heading("Permisos"); Spacer(Modifier.height(6.dp))
                    Slab(depth = 2) {
                        Permit.entries.forEachIndexed { i, p ->
                            if (i > 0) Thin()
                            val has = remember(tested, routes, engine.live(settings.first { it.always == p }).collectAsStateWithLifecycle().value) { engine.has(p) }
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    LrText(p.title)
                                    LrText(p.gives, style = Lr.type.caption, color = Space.Dim)
                                }
                                Spacer(Modifier.width(12.dp))
                                if (has) LrText("Dado", style = Lr.type.label, color = Space.Mint) else WordButton("Dar", strong = true) { desk.ask(p) }
                            }
                        }
                    }
                }
            }
            item("settings") {
                Column(Modifier.lens(list, "settings")) {
                    Heading("Lo que LR cambia"); Spacer(Modifier.height(6.dp))
                    Slab(depth = 3) {
                        settings.forEachIndexed { i, s ->
                            if (i > 0) Thin()
                            val a = remember(tested) { engine.answer(s.id) }
                            Line(s.title, when (a.proof) { Proof.WORKS -> "Funciona · ${date(a.at)}"; Proof.REFUSED -> "No respondió · ${date(a.at)}"; Proof.UNTRIED -> "Sin probar acá" }, when (a.proof) { Proof.WORKS -> Space.Mint; Proof.REFUSED -> Space.Amber; Proof.UNTRIED -> Space.Dim })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    LrText("La prueba mueve cada ajuste un paso y lo deja como estaba. El modo de sonido, No molestar, el tamaño de letra y los tonos se notarían: esos se comprueban al usarlos.", Modifier.padding(horizontal = 6.dp), style = Lr.type.caption, color = Space.Dim)
                    Spacer(Modifier.height(10.dp))
                    WordButton(if (trying) "Probando…" else "Probar este teléfono", Modifier.testTag("probar"), strong = true, enabled = !trying) {
                        if (!engine.has(Permit.WRITE)) desk.ask(Permit.WRITE) else { trying = true; engine.tryAll { trying = false } }
                    }
                }
            }
            item("doors") {
                Column(Modifier.lens(list, "doors")) {
                    Heading("Accesos a ${desk.settings}"); Spacer(Modifier.height(6.dp))
                    Slab(depth = 4) {
                        Line("Encontrados", routes?.let { "${it.size}" } ?: "…")
                        if (missing.isNotEmpty()) { Thin(); Line("No están en este teléfono", missing.joinToString(", ") { it.title }) }
                    }
                }
            }
            item("frames") {
                Column(Modifier.lens(list, "frames")) {
                    Heading("Fluidez de esta sesión"); Spacer(Modifier.height(6.dp))
                    Slab(depth = 5) { LrText(fluency?.text() ?: "Todavía no hay suficientes cuadros. Recorré la app y volvé.", Modifier.padding(16.dp), style = Lr.type.label, color = Space.Titanium) }
                    Spacer(Modifier.height(12.dp))
                    WordButton("Copiar informe", Modifier.testTag("informe")) {
                        c.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("LR Settings", report(c, handset, engine, power, frames?.read(c.display?.refreshRate?.toInt() ?: 60))))
                    }
                }
            }
        }
        Bar("Este teléfono", desk.back, solid = true)
    }
}

private fun tenth(v: Float) = String.format(Locale("es", "AR"), "%.1f", v)
private fun date(at: Long): String = WHEN.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

@Composable private fun Thin() = Seam(Modifier.padding(horizontal = 16.dp))

@Composable
private fun Line(name: String, value: String, tint: Color = Space.Ice) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.heightIn(min = 46.dp).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        LrText(name, Modifier.weight(0.9f), style = Lr.type.label, color = Space.Titanium)
        Spacer(Modifier.width(12.dp))
        LrText(value, Modifier.weight(1.1f), style = Lr.type.label, color = tint, textAlign = TextAlign.End)
    }
}

/** What is needed to know how it went on this phone. Nothing personal, and it only leaves if the person pastes it somewhere. */
internal fun report(c: Context, h: Handset, engine: Engine, power: Power?, fluency: Fluency?): String = buildString {
    appendLine("LR Settings ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    appendLine("${h.name} (${h.code}) · Android ${h.android} · HyperOS ${h.hyper ?: "—"} · parche ${h.patch}")
    appendLine("Permisos: " + Permit.entries.joinToString { "${it.title}: ${if (engine.has(it)) "sí" else "no"}" })
    if (power != null) appendLine("Batería ${power.level} %" + (power.watts?.let { " · ≈ ${tenth(it)} W" } ?: "") + (power.celsius?.let { " · ${tenth(it)} °C" } ?: ""))
    appendLine("Fluidez: ${fluency?.text() ?: "sin datos"}")
    appendLine(); appendLine("Ajustes")
    for (s in engine.items.filterIsInstance<Setting<*>>()) { val a = engine.answer(s.id); appendLine("- ${s.title}: ${engine.live(s).value.text ?: "sin leer"} · ${when (a.proof) { Proof.WORKS -> "funciona"; Proof.REFUSED -> "no respondió"; Proof.UNTRIED -> "sin probar" }}") }
    val r = engine.routes.value.orEmpty()
    appendLine(); appendLine("Pantallas que no están: " + engine.items.filter { it is Door && !r.containsKey(it.id) }.joinToString { it.title }.ifEmpty { "ninguna" })
    engine.journal.all.value?.filter { !it.ok }?.take(8)?.takeIf { it.isNotEmpty() }?.let { l -> appendLine(); appendLine("Cambios que no se aplicaron"); l.forEach { appendLine("- ${it.title}: ${it.was} → ${it.now}. ${it.why}") } }
}
