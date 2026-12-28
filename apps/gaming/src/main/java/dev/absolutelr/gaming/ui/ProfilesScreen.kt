package dev.absolutelr.gaming.ui

import androidx.compose.foundation.horizontalScroll
import dev.absolutelr.design.LrIcon
import dev.absolutelr.gaming.auto.Command
import dev.absolutelr.gaming.profile.Stance
import dev.absolutelr.gaming.profile.Sweep
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.lrPressable
import dev.absolutelr.gaming.profile.ModeWish
import dev.absolutelr.gaming.profile.Plan
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Quiet
import dev.absolutelr.gaming.profile.Refresh
import kotlin.math.roundToInt

/** What each profile does, item by item, and whether it can be done on this phone right now. */
@Composable
fun ProfilesScreen(ui: Ui, o: Orders) {
    var picked by remember { mutableStateOf(ui.profile.id) }
    var editing by remember { mutableStateOf(false) }
    val p = ui.profiles.firstOrNull { it.id == picked } ?: ui.profiles.first()
    Row(Modifier.fillMaxSize().padding(LocalEdges.current)) {
        Column(Modifier.width(210.dp).fillMaxHeight()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { ui.profiles.forEach { Entry(it.name, it.id == p.id, detail = if (it.experimental) "Experimental" else if (it.id == ui.settings.general && ui.settings.command == Command.MANUAL) "El general" else null) { picked = it.id; editing = false } } }
            Act("Crear a partir de este", {
                val copy = p.copy(id = "own-${System.currentTimeMillis()}", name = "Personalizado", summary = "", builtIn = false)
                o.save(copy); picked = copy.id; editing = true
            }, icon = LrIcons.Plus, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.width(34.dp))
        Column(Modifier.weight(1f).widthIn(max = 520.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 10.dp)) {
            if (editing && !p.builtIn) Editor(p, o) { editing = false } else {
                Row(verticalAlignment = Alignment.CenterVertically) { LrIcon(Glyphs.of(p), tint = Horizon.Flare, size = 26.dp); Spacer(Modifier.width(12.dp)); Say(p.name, style = Type.name); if (p.experimental) { Spacer(Modifier.width(12.dp)); Tag("Experimental", Horizon.Alarm) } }
                if (p.summary.isNotBlank()) Say(p.summary, color = Horizon.Titanium, modifier = Modifier.padding(top = 4.dp).widthIn(max = 500.dp))
                Spacer(Modifier.height(12.dp))
                val steps = Plan.of(p)
                if (steps.isEmpty()) Say("Todavía no cambia nada. Tocá Editar.", color = Horizon.Titanium)
                steps.forEach { StepLine(it, it.need in ui.allowed.have, full = true) }
                Row(Modifier.padding(vertical = 6.dp)) { LrIcon(LrIcons.Thermometer, tint = Horizon.Titanium, size = 13.dp); Spacer(Modifier.width(9.dp)); Column { Say(p.stance.title); Say(p.stance.about + ". Las protecciones de Android siguen siempre.", style = Type.small, color = Horizon.Titanium) } }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ui.chosen?.let { g ->
                        if (ui.profileOf(g.pkg).id == p.id) Say("Es el modo de ${g.label}", style = Type.label, color = Horizon.Flare, lines = 1) else Act("Usar en ${g.label}", { o.mode(p) }, weight = Weight.MAIN)
                    }
                    if (ui.settings.command == Command.MANUAL && p.id != ui.settings.general) Act("Que sea el general", { o.settings { it.copy(general = p.id) } })
                    if (!p.builtIn) { Act("Editar", { editing = true }, icon = Glyphs.Pencil); Act("Borrar", { o.delete(p); picked = Profile.BALANCED.id }, weight = Weight.QUIET, tone = Horizon.Titanium) }
                }
                Spacer(Modifier.height(14.dp))
                Say("Al terminar la sesión todo vuelve a como estaba. Ningún modo cambia frecuencias ni gobernadores: Android no se lo permite a una app.", style = Type.small, color = Horizon.Dim)
            }
        }
        Spacer(Modifier.weight(0.42f))
    }
}

/** An item of a list: the chosen one has light behind, coming from the edge. */
@Composable
fun Entry(title: String, on: Boolean, detail: String? = null, end: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { selected = on }.lrPressable(role = Role.Tab, onClick = onClick)
            .drawBehind {
                if (!on) return@drawBehind
                drawRect(Brush.horizontalGradient(listOf(Horizon.Crimson.copy(alpha = 0.55f), Color.Transparent)))
                drawLine(Horizon.Flare, Offset(1.dp.toPx(), 0f), Offset(1.dp.toPx(), size.height), 2.dp.toPx())
            }.padding(horizontal = 14.dp, vertical = if (detail == null) 11.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Say(title, style = Type.label, color = if (on) Horizon.Ice else Horizon.Titanium, lines = 1)
            if (detail != null) Say(detail, style = Type.small, color = if (on) Horizon.Titanium else Horizon.Dim, lines = 1)
        }
        if (end != null) Figure(end, color = if (on) Horizon.Ice else Horizon.Titanium)
    }
}

@Composable
private fun Editor(p: Profile, o: Orders, onDone: () -> Unit) {
    var name by remember(p.id) { mutableStateOf(p.name) }
    fun set(q: Profile) = o.save(q.copy(name = name.trim().ifEmpty { "Personalizado" }))
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(name, { name = it.take(24); o.save(p.copy(name = name.trim().ifEmpty { "Personalizado" })) }, Modifier.weight(1f), textStyle = Type.name.copy(color = Horizon.Ice), singleLine = true, cursorBrush = SolidColor(Horizon.Flare))
        Act("Listo", onDone, weight = Weight.MAIN)
    }
    Hairline(Modifier.padding(top = 4.dp, bottom = 6.dp))
    Group("Tope de FPS", "Android frena al juego en ese ritmo.") { Choice(Profile.CAPS.map { it to if (it == 0) "Sin" else "$it" }, p.cap, { set(p.copy(cap = it)) }) }
    Group("Resolución del juego", "Al ${(p.scale * 100).roundToInt()} %. Se ve al abrir el juego.") { Slide(p.scale, { set(p.copy(scale = (it * 20).roundToInt() / 20f)) }, "Resolución", Modifier.widthIn(max = 420.dp), 0.5f..1f) }
    Group("Modo de juego de Android", if (p.cap > 0 || p.scale < 1f) "Con un límite de FPS o de resolución se usa el modo personalizado." else "Lo define cada juego o Xiaomi.") { Choice(listOf(ModeWish.NONE to "Sin cambios", ModeWish.PERFORMANCE to "Rendimiento", ModeWish.BATTERY to "Batería"), p.mode, { set(p.copy(mode = it)) }) }
    Group("Pantalla", "HyperOS puede ignorarlo en algunos juegos.") { Choice(listOf(Refresh.SYSTEM to "Sin cambios", Refresh.MAX to "Máxima", Refresh.HZ60 to "60 Hz"), p.refresh, { set(p.copy(refresh = it)) }) }
    Group("Interrupciones", null) { Choice(listOf(Quiet.OFF to "Sin cambios", Quiet.PRIORITY to "No molestar", Quiet.TOTAL to "Silencio total"), p.quiet, { set(p.copy(quiet = it)) }) }
    Toggle("Fijar el brillo", p.brightness != null, { set(p.copy(brightness = if (it) 60 else null)) }, detail = p.brightness?.let { "Al $it %" } ?: "Lo maneja Android")
    p.brightness?.let { b -> Slide(b / 100f, { set(p.copy(brightness = (it * 100).roundToInt().coerceIn(1, 100))) }, "Brillo", Modifier.widthIn(max = 420.dp), 0.01f..1f) }
    Toggle("Pantalla siempre horizontal", p.lockLandscape, { set(p.copy(lockLandscape = it)) })
    Group("Liberar memoria", p.sweep.about + ". Lo que está en Memory Exceptions no se toca nunca.") { Row(Modifier.horizontalScroll(rememberScrollState())) { Choice(Sweep.entries.map { it to it.title }, p.sweep, { set(p.copy(sweep = it)) }) } }
    Toggle("Frenar el segundo plano", p.hold, { set(p.copy(hold = it)) }, detail = "Las apps sin proteger no arrancan nada mientras jugás")
    Toggle("Modo rendimiento de HyperOS", p.fast, { set(p.copy(fast = it, saver = if (it) false else p.saver)) }, detail = "El de Batería. Más velocidad y más calor")
    Toggle("Wi-Fi de baja latencia", p.wifi, { set(p.copy(wifi = it)) }, detail = "No necesita permisos")
    Toggle("Sin búsqueda de redes", p.scans, { set(p.copy(scans = it)) })
    Toggle("Sin gestos de tres dedos", p.gestures, { set(p.copy(gestures = it)) }, detail = "Para que HyperOS no retenga toques")
    Group("Cuando sube la temperatura", p.stance.about + ".") { Choice(Stance.entries.map { it to it.title }, p.stance, { set(p.copy(stance = it)) }) }
    Toggle("Ahorro de batería de Android", p.saver, { set(p.copy(saver = it, fast = if (it) false else p.fast)) })
    Toggle("Rendimiento fijo", p.sustained, { set(p.copy(sustained = it)) }, detail = "Solo si Xiaomi lo incluye")
}

@Composable
fun Group(title: String, detail: String?, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
    Say(title)
    if (detail != null) Say(detail, style = Type.small, color = Horizon.Titanium)
    Spacer(Modifier.height(6.dp))
    content()
}
