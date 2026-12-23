package dev.absolutelr.gaming.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.lrPressable
import dev.absolutelr.gaming.ai.Autonomy
import dev.absolutelr.gaming.ai.Phase
import dev.absolutelr.gaming.overlay.HudText
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Plan
import dev.absolutelr.gaming.profile.Result
import dev.absolutelr.gaming.session.temperature
import dev.absolutelr.sysinfo.Reading
import kotlin.math.roundToInt

/**
 * The centre of control. The hole is the button that starts the game: its core is the darkest place of the screen, so it is
 * where the word goes. What is going to be done, at the left; how the phone is, at the right; quick switches, below.
 */
@Composable
fun CoreScreen(ui: Ui, o: Orders) {
    val edges = LocalEdges.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pose = Place.CORE.pose
        val side = maxWidth * 0.245f
        val tight = maxWidth < 760.dp
        val r = maxHeight * pose.shadow
        Heart(ui, o, Modifier.offset(maxWidth * pose.cx - r, maxHeight * pose.cy - r).size(r * 2))
        Box(Modifier.fillMaxSize().padding(edges)) {
            Left(ui, o, tight, Modifier.align(Alignment.CenterStart).width(side))
            Right(ui, Modifier.align(Alignment.CenterEnd).width(minOf(side, 250.dp)))
        }
        Quick(ui, o, tight, if (maxWidth < 960.dp) 18.dp else 26.dp, Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).offset(x = maxWidth * (pose.cx - 0.5f)))
    }
}

@Composable
private fun Heart(ui: Ui, o: Orders, modifier: Modifier) {
    val live = ui.live
    // what is leaving the screen keeps its last value
    var clock by remember { mutableStateOf(0) }
    if (live != null) clock = live.seconds
    val label = when { live != null -> "Volver a ${live.label}"; ui.chosen != null -> "Iniciar ${ui.chosen.label}"; else -> "Elegir un juego" }
    Box(
        modifier.clip(CircleShape).semantics { contentDescription = label }.lrPressable(role = Role.Button) { when { live != null -> o.back(); ui.chosen != null -> o.start(); else -> o.go(Place.LIBRARY) } },
        contentAlignment = Alignment.Center,
    ) {
        // over the disk, which crosses the lower half of the core
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(y = if (ui.live == null) (-14).dp else (-24).dp)) {
            AnimatedContent(Triple(live != null, ui.chosen?.pkg, ui.chosen == null), transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "heart") { (running, _, empty) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (running) { Figure(HudText.clock(clock), style = Type.big); Say("Volver al juego", style = Type.small, color = Horizon.Electric, lines = 1) } else if (empty) Say("Elegir juego", style = Type.title) else Say("Iniciar", style = Type.name)
                }
            }
        }
    }
}

@Composable
private fun Left(ui: Ui, o: Orders, tight: Boolean, modifier: Modifier) {
    val game = ui.chosen
    val live = ui.live
    var picking by remember { mutableStateOf(false) }
    Column(modifier.fillMaxHeight()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HoleMark(Modifier.size(30.dp))
            Spacer(Modifier.width(9.dp))
            Say("LR GAMING", style = Type.wordmark, lines = 1)
        }
        Spacer(Modifier.weight(0.55f))
        val name = live?.label ?: game?.label
        if (name == null) {
            Say(if (ui.games == null) "Buscando juegos" else "Sin juegos todavía", style = Type.name)
            Say(if (ui.games == null) "" else "Agregá uno desde la biblioteca.", color = Horizon.Titanium)
        } else {
            Row(Modifier.lrPressable(role = Role.Button) { o.go(Place.LIBRARY) }, verticalAlignment = Alignment.CenterVertically) {
                GameIcon(live?.pkg ?: game!!.pkg, name, if (tight) 34.dp else 46.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Say(name, style = Type.name.copy(fontSize = if (name.length > 14 || tight) Type.title.fontSize else Type.name.fontSize, lineHeight = if (name.length > 14 || tight) Type.title.lineHeight else Type.name.lineHeight), lines = 2)
                    Say(when { live != null -> if (live.inGame) "En juego" else "En pausa: el juego no está en pantalla"; game?.last != null -> "Último juego, ${ago(game.last)}"; else -> "Listo para jugar" }, style = Type.small, color = Horizon.Titanium, lines = 2)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        val profile = ui.profile
        Row(Modifier.fillMaxWidth().lrPressable(enabled = live == null && name != null, role = Role.Button) { picking = !picking }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Say("Perfil", style = Type.small, color = Horizon.Titanium); Say(profile.name, style = Type.title, lines = 1) }
            if (live == null && name != null) LrIcon(if (picking) LrIcons.Close else LrIcons.ChevronRight, tint = Horizon.Titanium, size = 18.dp)
        }
        Hairline()
        Column(Modifier.weight(2.6f).verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
            if (picking && live == null) ui.profiles.forEach { p ->
                val on = p.id == profile.id
                Say(p.name, color = if (on) Horizon.Electric else Horizon.Ice, lines = 1, modifier = Modifier.fillMaxWidth().lrPressable(role = Role.RadioButton) { game?.let { o.assign(it.pkg, p.id) }; picking = false }.padding(vertical = 8.dp))
            } else {
                val steps = Plan.of(profile)
                val out = live?.outcomes
                val done = out?.count { it.result == Result.DONE }
                val can = Plan.ready(steps, ui.allowed.have)
                Say(
                    when { live != null && out == null -> "Aplicando el perfil"; done != null -> "$done de ${steps.size} cambios activos"; steps.isEmpty() -> "Este perfil no cambia nada"; can == steps.size -> "Al iniciar, ${if (can == 1) "1 cambio" else "$can cambios"}"; else -> "Al iniciar, $can de ${steps.size} cambios posibles" },
                    style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(bottom = 4.dp),
                )
                steps.forEach { s -> StepLine(s, s.need in ui.allowed.have, out?.firstOrNull { it.step.change == s.change }) }
                val ai = ui.settings.ai
                val state = live?.pilot?.let { if (it.phase == Phase.HOLDING) "sosteniendo ${it.tune.words}" else it.phase.title.replaceFirstChar(Char::lowercase) } ?: when (ai.autonomy) { Autonomy.AUTO -> "cuida los ${number(ai.target, if (ai.target % 1f == 0f) 0 else 1)} °C"; Autonomy.ADVISE -> "solo sugiere"; Autonomy.OFF -> "apagado" }
                Row(Modifier.fillMaxWidth().lrPressable(role = Role.Button) { o.go(Place.AI) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    LrIcon(Glyphs.Orbit, tint = if (ai.autonomy == Autonomy.OFF) Horizon.Dim else Horizon.Electric, size = 14.dp); Spacer(Modifier.width(9.dp)); Say("LR AI: $state", style = Type.small, color = Horizon.Ice, lines = 1)
                }
                if (live == null && can < steps.size) Act("Ver qué falta", { o.go(Place.SYSTEM) }, weight = Weight.QUIET)
            }
        }
        if (live != null) Act("Terminar sesión", o::end, icon = Glyphs.Stop)
    }
}

@Composable
private fun Right(ui: Ui, modifier: Modifier) {
    val v = ui.live?.vitals ?: ui.vitals
    val live = ui.live
    val last = ui.heads.firstOrNull { it.pkg == ui.chosen?.pkg && it.summary.avgFps != null }
    Column(modifier.fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
        if (live != null) {
            Row(verticalAlignment = Alignment.Bottom) {
                Figure(number(v.fps.value), style = Type.huge.copy(fontSize = Type.huge.fontSize * 0.75f, lineHeight = Type.huge.lineHeight * 0.8f), color = if (live.falling) Horizon.Red else Horizon.Ice)
                Say("FPS", style = Type.title, color = Horizon.Titanium, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
            }
            if (live.trend.count { it.isFinite() } > 2) Trace(live.trend, Modifier.fillMaxWidth().height(44.dp).padding(vertical = 4.dp))
            Datum("Promedio", live.avg?.let { Reading.measured(it, "De toda la sesión") } ?: v.fps, number(live.avg))
        } else {
            // with no game running there are no FPS to show: the last real ones, saying that they are
            Datum("FPS", if (last != null) Reading.measured(last.summary.avgFps!!, "Promedio de la última sesión de ${last.label}, ${day(last.start)}") else v.fps, last?.let { number(it.summary.avgFps) }, suffix = last?.let { "última sesión" })
        }
        Datum("CPU", v.cpu, v.cpu.value?.let { "${it.roundToInt()} %" }, share = v.cpu.value?.div(100f))
        if (!v.cpu.isAvailable) Datum("Frecuencia CPU", v.cpuMhz, v.cpuMhz.value?.let { "$it MHz" })
        Datum("GPU", v.gpu, v.gpu.value?.let { "${it.roundToInt()} %" }, share = v.gpu.value?.div(100f))
        Datum("RAM en uso", v.ramUsed, v.ramUsed.value?.let { gb(it) }, share = v.ramTotal.value?.let { t -> v.ramUsed.value?.toFloat()?.div(t) }, suffix = if (live != null) v.ramFree.value?.let { "quedan ${gb(it)}" } else null)
        if (live == null) Datum("RAM disponible", v.ramFree, v.ramFree.value?.let { gb(it) })
        val (t, where) = live?.temperature ?: v.temperature
        Datum("Temperatura", t, t.value?.let { "${number(it, 1)} °C" }, suffix = where, tone = when (v.thermal.value?.ordinal ?: 0) { 0 -> Horizon.Ice; 1 -> Horizon.Warm; else -> Horizon.Red })
        Datum("Batería", v.level, v.level.value?.let { "$it %" }, suffix = if (v.charging) "cargando" else null)
    }
}

@Composable
private fun Quick(ui: Ui, o: Orders, tight: Boolean, room: Dp, modifier: Modifier) {
    val s = ui.settings
    val size = if (tight) 38.dp else 50.dp
    val space = if (tight) 2.dp else room
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        val over = !ui.allowed.overlay
        fun need(then: () -> Unit) { if (over) o.allow(Permit.OVERLAY) else then() }
        Orb(Glyphs.Hud, "HUD", s.hud.enabled && !over, { need { o.hud { it.copy(enabled = !it.enabled) } } }, locked = over, size = size, bare = tight, room = space)
        Orb(Glyphs.Hole, "Panel", s.handle && !over, { need { o.settings { it.copy(handle = !it.handle) } } }, locked = over, size = size, bare = tight, room = space)
        Orb(Glyphs.Edges, "Bordes", s.edges && !over, { need { o.settings { it.copy(edges = !it.edges) } } }, locked = over, size = size, bare = tight, room = space)
        val steps = listOf(0, 30, 45, 60, 90, 120)
        Orb(LrIcons.Timer, "Aviso", s.timer > 0, { o.settings { it.copy(timer = steps[(steps.indexOf(it.timer) + 1) % steps.size]) } }, note = if (s.timer > 0) "${s.timer} min" else null, size = size, bare = tight, room = space)
        val linked = Need.LINK in ui.allowed.have
        Orb(LrIcons.Bolt, "Enlace", linked, { o.go(Place.SYSTEM) }, note = if (linked) (if (ui.allowed.root) "root" else "ADB") else null, size = size, bare = tight, room = space)
    }
}
