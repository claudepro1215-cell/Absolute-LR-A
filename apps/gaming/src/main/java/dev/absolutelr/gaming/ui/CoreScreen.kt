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
import dev.absolutelr.gaming.auto.Command
import dev.absolutelr.gaming.overlay.HudText
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Plan
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Result
import dev.absolutelr.gaming.session.temperature
import dev.absolutelr.sysinfo.Reading
import kotlin.math.roundToInt

/**
 * The centre of control. The hole is the button that starts the game: its core is the darkest place of the screen, so it is
 * where the word goes. What is going to be done, at the left; how the phone is, at the right; who decides, and the four modes, below.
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
        Modes(ui, o, tight, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).offset(x = maxWidth * (pose.cx - 0.5f)))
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
                    if (running) { Figure(HudText.clock(clock), style = Type.big); Say("Volver al juego", style = Type.small, color = Horizon.Flare, lines = 1) } else if (empty) Say("Elegir juego", style = Type.title) else Say("Iniciar", style = Type.name)
                }
            }
        }
    }
}

@Composable
private fun Left(ui: Ui, o: Orders, tight: Boolean, modifier: Modifier) {
    val game = ui.chosen
    val live = ui.live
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
        if (ui.allowed.owed) Row(Modifier.lrPressable(role = Role.Button) { o.go(Place.SYSTEM) }.padding(top = 8.dp)) { Say("Quedaron cambios de una partida sin reponer. Ver", style = Type.small, color = Horizon.Alarm) }
        Spacer(Modifier.height(14.dp))
        val profile = ui.profile
        val why = live?.why ?: if (live == null) ui.modeOf(game?.pkg).second else null
        val own = game?.let { ui.configs[it.pkg]?.tweaks?.count } ?: 0
        Row(Modifier.fillMaxWidth().lrPressable(enabled = live == null && name != null, role = Role.Button) { o.go(Place.LIBRARY) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Say(profile.name, style = Type.title, lines = 1); if (own > 0) { Spacer(Modifier.width(8.dp)); Say(if (own == 1) "+1 propio" else "+$own propios", style = Type.small, color = Horizon.Flare, lines = 1) } }
                if (profile.experimental) Say("Experimental: alto consumo y más calor", style = Type.small, color = Horizon.Alarm, lines = 1)
                else if (why != null) Say(why, style = Type.small, color = Horizon.Titanium, lines = 3)
            }
            if (live == null && name != null) LrIcon(LrIcons.ChevronRight, tint = Horizon.Titanium, size = 18.dp)
        }
        Hairline()
        Column(Modifier.weight(2.6f).verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
            run {
                val out = live?.outcomes
                val steps = out?.map { it.step } ?: Plan.of(ui.fullOf(live?.pkg ?: game?.pkg))
                val done = out?.count { it.active }
                val can = Plan.ready(steps, ui.allowed.have)
                Say(
                    when { live != null && out == null -> "Aplicando el modo"; done != null -> "$done de ${steps.size} cambios activos"; steps.isEmpty() -> "Este modo no cambia nada"; can == steps.size -> "Al iniciar, ${if (can == 1) "1 cambio" else "$can cambios"}"; else -> "Al iniciar, $can de ${steps.size} cambios posibles" },
                    style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(bottom = 4.dp),
                )
                steps.forEach { s -> StepLine(s, s.need in ui.allowed.have, out?.firstOrNull { it.step.change == s.change }) }
                val ai = ui.settings.ai
                val state = live?.pilot?.let { if (it.phase == Phase.HOLDING) "sosteniendo ${it.tune.words}" else it.phase.title.replaceFirstChar(Char::lowercase) } ?: when (ai.autonomy) { Autonomy.AUTO -> "cuida los ${number(ai.target, if (ai.target % 1f == 0f) 0 else 1)} °C"; Autonomy.ADVISE -> "solo sugiere"; Autonomy.OFF -> "apagado" }
                Row(Modifier.fillMaxWidth().lrPressable(role = Role.Button) { o.go(Place.AI) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    LrIcon(Glyphs.Orbit, tint = if (ai.autonomy == Autonomy.OFF) Horizon.Dim else Horizon.Flare, size = 14.dp); Spacer(Modifier.width(9.dp)); Say("LR AI: $state", style = Type.small, color = Horizon.Ice, lines = 1)
                }
                if (live == null && can < steps.size) Act("Ver qué falta", { o.go(Place.SYSTEM) }, weight = Weight.QUIET)
            }
        }
        if (live != null) Act("Terminar sesión", o::end, icon = Glyphs.Stop)
    }
}

@Composable
private fun Right(ui: Ui, modifier: Modifier) {
    val v = ui.now
    val live = ui.live
    val last = ui.heads.firstOrNull { it.pkg == ui.chosen?.pkg && it.summary.avgFps != null }
    Column(modifier.fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
        if (live != null) {
            Row(verticalAlignment = Alignment.Bottom) {
                Figure(number(v.fps.value), style = Type.huge.copy(fontSize = Type.huge.fontSize * 0.75f, lineHeight = Type.huge.lineHeight * 0.8f), color = if (live.falling) Horizon.Alarm else Horizon.Ice)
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
        Datum("Temperatura", t, t.value?.let { "${number(it, 1)} °C" }, suffix = where, tone = when (v.thermal.value?.ordinal ?: 0) { 0 -> Horizon.Ice; 1 -> Horizon.Warm; else -> Horizon.Alarm })
        Datum("Batería", v.level, v.level.value?.let { "$it %" }, suffix = if (v.charging) "cargando" else null)
    }
}

/** Who decides, and with what. With LR in charge, the lit mode is the one that it chose; touching one fixes it for this game. */
@Composable
private fun Modes(ui: Ui, o: Orders, tight: Boolean, modifier: Modifier) {
    val now = ui.profile
    val fixed = ui.chosen?.let { ui.configs[it.pkg]?.profile } != null
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Choice(Command.entries.map { it to if (tight) it.brief else it.title }, ui.settings.command, o::command)
        Spacer(Modifier.height(if (tight) 4.dp else 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Profile.MODES.forEach { m ->
                val on = m.id == now.id
                Orb(Glyphs.of(m), m.name, on, { if (ui.live == null) o.mode(m) else o.go(Place.PROFILES) }, size = if (tight) 36.dp else 46.dp, room = if (tight) 10.dp else 34.dp, bare = tight, note = if (tight) null else if (on && ui.live != null) "en uso" else if (on && fixed) "fijado" else if (on && ui.settings.command == Command.AUTO) "lo eligió LR" else if (m.experimental) "experimental" else null)
            }
        }
        // on a small screen the names do not fit below each one: only the one that is lit says it
        if (tight) Say(now.name + if (now.experimental) ", experimental" else "", style = Type.small, color = Horizon.Flare, lines = 1)
    }
}
