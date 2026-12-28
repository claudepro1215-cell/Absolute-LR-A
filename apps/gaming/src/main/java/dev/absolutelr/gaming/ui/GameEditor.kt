package dev.absolutelr.gaming.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.absolutelr.gaming.ai.Autonomy
import dev.absolutelr.gaming.auto.Command
import dev.absolutelr.gaming.data.GameConfig
import dev.absolutelr.gaming.library.Game
import dev.absolutelr.gaming.profile.Change
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Quiet
import dev.absolutelr.gaming.profile.Refresh
import dev.absolutelr.gaming.profile.Result
import dev.absolutelr.gaming.profile.Sweep
import dev.absolutelr.gaming.profile.Tweaks
import dev.absolutelr.gaming.vivid.Paint
import kotlin.math.roundToInt

/** Everything that a game can have of its own. What is not touched here follows its mode, and says what the mode has. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameEditor(ui: Ui, o: Orders, g: Game) {
    val conf = ui.configs[g.pkg] ?: GameConfig(g.pkg)
    val own = conf.tweaks
    val mode = ui.profileOf(g.pkg)
    val linked = Need.LINK in ui.allowed.have
    var picking by remember(g.pkg) { mutableStateOf(false) }
    fun set(change: (Tweaks) -> Tweaks) = o.game(g.pkg) { it.copy(tweaks = change(it.tweaks)) }
    if (picking) { Exceptions(ui, o, conf.keep, "Solo mientras juegues a ${g.label}", { pkgs, on -> o.game(g.pkg) { it.copy(keep = if (on) it.keep + pkgs else it.keep - pkgs.toSet()) } }, onBack = { picking = false }); return }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(end = 8.dp, bottom = 16.dp)) {
        Group("Modo", ui.modeOf(g.pkg).second?.let { "LR eligió ${mode.name}. $it." } ?: mode.summary.substringBefore('.') + ".") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Choice(listOf(null to if (ui.settings.command == Command.AUTO) "Que elija LR" else "El general"), if (conf.profile == null) null else "", { o.mode(null) })
                ui.profiles.forEach { p -> Choice(listOf(p.id to p.name), conf.profile, { o.mode(p) }) }
            }
        }
        if (!linked) Say("Sin Shizuku, de esta lista solo se aplican la frecuencia de pantalla, el Wi-Fi, No molestar, la orientación, los bordes y el HUD. Lo demás queda guardado para cuando lo tengas.", style = Type.small, color = Horizon.Warm, modifier = Modifier.padding(vertical = 4.dp))

        Head("Imagen")
        Own("Objetivo de FPS", "El modo pone " + (if (mode.cap == 0) "sin tope" else "${mode.cap} FPS") + ". Android solo sostiene parejo lo que divide justo a tu pantalla", own.cap, { v -> set { it.copy(cap = v) } }, listOf(0 to "Sin tope") + Profile.CAPS.filter { c -> c > 0 && ui.rates.any { r -> r % c == 0 } }.map { it to "$it" })
        Own("Frecuencia de pantalla", if (mode.refresh == Refresh.MAX) "El modo pide la máxima" else if (mode.refresh == Refresh.HZ60) "El modo pide 60 Hz" else "El modo no la toca", own.refresh, { v -> set { it.copy(refresh = v) } }, listOf(Refresh.MAX to "${ui.rates.max()} Hz", Refresh.HZ60 to "60 Hz", Refresh.SYSTEM to "La de HyperOS"))
        val scale = own.scale ?: mode.scale
        Group("Resolución del juego, ${(scale * 100).roundToInt()} %", if (own.scale == null) "Como el modo. Se ve al abrir el juego" else "Propia de este juego. Se ve al abrirlo") {
            Row { Slide(scale, { v -> set { it.copy(scale = (v * 20).roundToInt() / 20f) } }, "Resolución", Modifier.widthIn(max = 360.dp), 0.5f..1f); if (own.scale != null) Act("Como el modo", { set { it.copy(scale = null) } }, weight = Weight.QUIET) }
        }
        val paint = ui.paint
        Own("Colores", if (paint == Paint.NONE) "Tu sistema no deja cambiarlos" else if (ui.settings.vivid.on) "En Display tenés Vivid encendido" else "En Display tenés Vivid apagado", own.vivid?.let { if (it == 0) 0 else 1 }, { v -> set { it.copy(vivid = if (v == null) null else if (v == 0) 0 else ui.settings.vivid.level) } }, listOf(1 to "Vivid", 0 to "Sin tocar"), same = "Como en Display")
        if ((own.vivid ?: 0) > 0 && paint?.dial != false) Slide(own.vivid!! / 100f, { v -> set { it.copy(vivid = (v * 100).roundToInt().coerceIn(10, 100)) } }, "Intensidad", Modifier.widthIn(max = 360.dp), 0.1f..1f)
        Say("Los gráficos de adentro del juego (sombras, texturas, calidad) no se pueden cambiar desde otra app: Android no lo permite. Lo que más se le parece es la resolución, que sí baja el trabajo de la GPU.", style = Type.small, color = Horizon.Dim, modifier = Modifier.padding(top = 4.dp))

        Head("Memoria y segundo plano")
        Own("Liberar memoria", (own.sweep ?: mode.sweep).about, own.sweep, { v -> set { it.copy(sweep = v) } }, Sweep.entries.map { it to it.title })
        Own("Frenar el segundo plano", if (mode.hold) "El modo lo hace" else "El modo no lo hace", own.hold, { v -> set { it.copy(hold = v) } }, listOf(true to "Sí", false to "No"))
        Line("Excepciones de este juego", detail = if (conf.keep.isEmpty()) "Además de las de Memory Exceptions" else conf.keep.joinToString(", ") { k -> ui.apps?.firstOrNull { it.pkg == k }?.label ?: k.substringAfterLast('.') }) { Act(if (conf.keep.isEmpty()) "Elegir" else "${conf.keep.size}", { picking = true }) }

        Head("Toques y red")
        Own("Gestos de tres dedos", if (mode.gestures) "El modo los apaga, para que HyperOS no retenga toques" else "El modo no los toca", own.gestures, { v -> set { it.copy(gestures = v) } }, listOf(true to "Apagados", false to "Sin tocar"))
        Own("Cuidar los bordes", "Dos franjas que se tragan los toques de las palmas y el gesto de volver", conf.edges, { v -> o.game(g.pkg) { it.copy(edges = v) } }, listOf(true to "Sí", false to "No"), same = "General")
        Own("Wi-Fi de baja latencia", if (mode.wifi) "El modo lo pide" else "El modo no lo pide", own.wifi, { v -> set { it.copy(wifi = v) } }, listOf(true to "Sí", false to "No"))
        Own("Interrupciones", when (mode.quiet) { Quiet.OFF -> "El modo las deja pasar"; Quiet.PRIORITY -> "El modo pone No molestar"; Quiet.TOTAL -> "El modo silencia todo" }, own.quiet, { v -> set { it.copy(quiet = v) } }, listOf(Quiet.OFF to "Dejar pasar", Quiet.PRIORITY to "No molestar", Quiet.TOTAL to "Nada de nada"))
        Own("Orientación", null, own.landscape, { v -> set { it.copy(landscape = v) } }, listOf(true to "Siempre horizontal", false to "Libre"))

        Head("Control")
        Own("LR AI", "Ajusta el ritmo mientras jugás y deshace lo que no sirve", conf.ai, { v -> o.game(g.pkg) { it.copy(ai = v) } }, listOf(Autonomy.AUTO to "Auto", Autonomy.ADVISE to "Sugiere", Autonomy.OFF to "Apagado"), same = "General")
        Own("HUD", null, conf.hud, { v -> o.game(g.pkg) { it.copy(hud = v) } }, listOf(true to "Mostrar", false to "Ocultar"), same = "General")
        Toggle("Arrancar solo al abrir el juego", conf.detect, { v -> o.game(g.pkg) { it.copy(detect = v) } }, detail = if (ui.settings.detect) "Aunque lo abras desde otro lado" else "La detección está apagada: se enciende en Settings")

        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Say("Experimental", style = Type.title); Tag("Hay que medirlo", Horizon.Alarm) }
        val angle = ui.answers[Change.ANGLE]
        Own("OpenGL sobre Vulkan", if (angle?.first == Result.ABSENT) "Este sistema no trae ANGLE: no se puede aplicar" else "Cambia el controlador con el que dibuja el juego. Puede emparejar los cuadros o empeorarlos", own.angle, { v -> set { it.copy(angle = v) } }, listOf(true to "Probar", false to "No"))
        Line("Preparar el juego", detail = "Traduce todo su código antes de jugar. Ayuda en juegos hechos en Java o Kotlin; en los de Unity o Unreal casi no cambia. Tarda entre segundos y minutos y ocupa algo de espacio") {
            Act(if (ui.preparing == g.pkg) "Preparando" else if (conf.prepared) "Deshacer" else "Preparar", { o.prepare(g.pkg, !conf.prepared) }, enabled = linked && ui.preparing == null)
        }

        Hairline(Modifier.padding(vertical = 10.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (own.count > 0) Act("Volver todo a como lo tiene el modo", { set { Tweaks() } })
            Act("Quitar de la lista", { o.hide(g) }, weight = Weight.QUIET, tone = Horizon.Titanium)
        }
    }
}

/** Something that follows the mode until the person says otherwise. */
@Composable
private fun <T> Own(title: String, detail: String?, value: T?, onChange: (T?) -> Unit, options: List<Pair<T, String>>, same: String = "Como el modo") = Group(title, detail) {
    Row(Modifier.horizontalScroll(rememberScrollState())) { Choice(listOf<Pair<T?, String>>(null to same) + options, value, onChange) }
    Spacer(Modifier.height(2.dp))
}
