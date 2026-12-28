package dev.absolutelr.gaming.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrIcons
import dev.absolutelr.gaming.ai.Phase
import dev.absolutelr.gaming.ai.PilotView
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Result
import dev.absolutelr.gaming.session.Live
import dev.absolutelr.gaming.session.temperature
import dev.absolutelr.gaming.ui.Act
import dev.absolutelr.gaming.ui.Choice
import dev.absolutelr.gaming.ui.Datum
import dev.absolutelr.gaming.ui.Figure
import dev.absolutelr.gaming.ui.Glyphs
import dev.absolutelr.gaming.ui.Horizon
import dev.absolutelr.gaming.ui.LocalCalm
import dev.absolutelr.gaming.ui.Orb
import dev.absolutelr.gaming.ui.Say
import dev.absolutelr.gaming.ui.Slide
import dev.absolutelr.gaming.ui.Trace
import dev.absolutelr.gaming.ui.Type
import dev.absolutelr.gaming.ui.Weight
import dev.absolutelr.gaming.ui.gb
import dev.absolutelr.gaming.ui.number
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What the panel shows and what it can ask for. [Tools] is the real one. */
interface Deck {
    val live: StateFlow<Live?>
    val have: StateFlow<Set<Need>>
    val quiet: StateFlow<Boolean>
    val landscape: StateFlow<Boolean>
    val edges: StateFlow<Boolean>
    val hud: StateFlow<Boolean>
    val dot: StateFlow<Boolean>
    val timer: StateFlow<Int>
    val color: StateFlow<ColorHelp>
    /** 0–1, or null while Android decides. */
    val brightness: StateFlow<Float?>
    /** Seconds recorded, or null. */
    val recording: StateFlow<Int?>
    val busy: StateFlow<Boolean>
    val message: StateFlow<String?>
    /** The mode that was touched once and wants to be touched again. Its question goes below the modes: above, it would move them away from the finger. */ val sure: StateFlow<Profile?>
    val closing: StateFlow<Boolean>
    val profiles: StateFlow<List<Profile>>
    fun toggleQuiet()
    fun setBrightness(v: Float?)
    fun toggleLandscape()
    fun toggleEdges()
    fun toggleHud()
    fun toggleDot()
    fun lock()
    fun nextTimer()
    fun nextColor()
    fun closeCached()
    fun shot()
    fun record()
    fun use(p: Profile)
    /** Automatic ↔ by hand, for this session. */
    fun aiSwitch()
    /** Yes to its suggestion. */
    fun aiAccept()
    fun end()
}

/**
 * The panel over the game: two wings, and the game between them. What the phone is doing at one side, what can be done at the
 * other. Touching the game closes it.
 */
@Composable
fun Panel(t: Deck, onClosed: () -> Unit) {
    val live by t.live.collectAsState()
    val closing by t.closing.collectAsState()
    val calm = LocalCalm.current
    val open = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    fun leave() { scope.launch { if (!calm) open.animateTo(0f, tween(170)); onClosed() } }
    LaunchedEffect(Unit) { if (calm) open.snapTo(1f) else open.animateTo(1f, spring(0.86f, 420f)) }
    LaunchedEffect(closing) { if (closing) leave() }

    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { leave() } }) {
        val l = live ?: return@BoxWithConstraints
        val w = minOf(maxWidth * 0.46f, 386.dp)
        Wing(true, open::value, Modifier.align(Alignment.CenterStart).width(w)) { Readings(l) }
        Wing(false, open::value, Modifier.align(Alignment.CenterEnd).width(w)) { Controls(t) { leave() } }
    }
}

@Composable
private fun Wing(left: Boolean, open: () -> Float, modifier: Modifier, content: @Composable () -> Unit) {
    val dark = Horizon.Abyss.copy(alpha = 0.95f)
    Box(
        modifier.fillMaxHeight()
            .graphicsLayer { val k = open(); alpha = k.coerceIn(0f, 1f); translationX = (if (left) -1 else 1) * size.width * 0.35f * (1f - k) }
            .background(Brush.horizontalGradient(if (left) listOf(dark, dark, dark, Color.Transparent) else listOf(Color.Transparent, dark, dark, dark)))
            .pointerInput(Unit) { detectTapGestures { } } // touches between the controls do not close it
            .padding(start = if (left) 32.dp else 60.dp, end = if (left) 60.dp else 32.dp),
    ) { content() }
}

@Composable
private fun Readings(l: Live) {
    val v = l.vitals
    Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 18.dp)) {
        Say(l.label, style = Type.title, lines = 1)
        Say("${HudText.clock(l.seconds)} de sesión", style = Type.small, color = Horizon.Titanium)
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 6.dp)) {
            Figure(v.fps.value?.roundToInt()?.toString() ?: "—", style = Type.huge, color = if (l.falling) Horizon.Alarm else Horizon.Ice)
            Column(Modifier.padding(start = 10.dp, bottom = 10.dp)) {
                Say("FPS", style = Type.title, color = Horizon.Titanium)
                Say(l.pace?.let { "${number(it, 1)} ms por cuadro" } ?: v.fps.note.orEmpty(), style = Type.small, color = Horizon.Titanium, lines = 2)
            }
        }
        if (l.trend.count { it.isFinite() } > 2) Trace(l.trend, Modifier.fillMaxWidth().height(52.dp).padding(vertical = 4.dp).clearAndSetSemantics { })
        if (l.avg != null) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Small("Promedio", number(l.avg)); Small("Mínimo", number(l.min)); Small("Máximo", number(l.max)); Small("1 % lento", number(l.low)); Small("Estable", l.steadiness?.let { "${(it * 100).roundToInt()} %" } ?: "—")
        }
        Spacer(Modifier.height(4.dp))
        Datum("CPU", v.cpu, v.cpu.value?.let { "${it.roundToInt()} %" }, share = v.cpu.value?.div(100f))
        Datum("GPU", v.gpu, v.gpu.value?.let { "${it.roundToInt()} %" }, share = v.gpu.value?.div(100f))
        val (temp, where) = l.temperature
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Small("RAM en uso", v.ramUsed.value?.let { gb(it) } ?: "—"); Small(where.replaceFirstChar(Char::uppercase), temp.value?.let { "${number(it, 1)} °C" } ?: "—", if ((v.thermal.value?.ordinal ?: 0) >= 2) Horizon.Alarm else Horizon.Ice)
            Small("Pantalla", v.hz.value?.let { "${it.roundToInt()} Hz" } ?: "—"); Small(v.power.value?.let { "≈ ${number(it, 1)} W" } ?: "Carga", v.level.value?.let { "$it %" } ?: "—")
        }
    }
}

/** The adaptive engine in two lines: what it is doing, and the switch to take over. */
@Composable
private fun Engine(p: PilotView, t: Deck) {
    if (p.phase == Phase.OFF) return
    val hands = p.phase == Phase.MANUAL || p.phase == Phase.YIELDED
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Say("LR AI", color = Horizon.Titanium)
            Say(if (p.phase == Phase.HOLDING) "Sosteniendo ${p.tune.words}" else p.phase.title, style = Type.title, lines = 1, color = if (p.phase == Phase.GUARDING) Horizon.Alarm else Horizon.Ice)
        }
        Act(if (hands) "Automático" else "Manual", t::aiSwitch)
    }
    Say(p.said, style = Type.small, color = Horizon.Titanium, lines = 3, modifier = Modifier.padding(top = 2.dp))
    p.advice?.let { Act("Probar ${it.tune.words}", t::aiAccept, weight = Weight.QUIET) }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun Small(name: String, value: String, tone: Color = Horizon.Ice) = Column(horizontalAlignment = Alignment.Start) { Figure(value, style = Type.figure, color = tone); Say(name, style = Type.small, color = Horizon.Titanium) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Controls(t: Deck, leave: () -> Unit) {
    val have by t.have.collectAsState()
    val quiet by t.quiet.collectAsState()
    val land by t.landscape.collectAsState()
    val edges by t.edges.collectAsState()
    val hud by t.hud.collectAsState()
    val dot by t.dot.collectAsState()
    val timer by t.timer.collectAsState()
    val color by t.color.collectAsState()
    val light by t.brightness.collectAsState()
    val rec by t.recording.collectAsState()
    val busy by t.busy.collectAsState()
    val message by t.message.collectAsState()
    val sure by t.sure.collectAsState()
    val live by t.live.collectAsState()
    val profiles by t.profiles.collectAsState()
    Column(Modifier.fillMaxHeight().padding(vertical = 14.dp)) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        live?.pilot?.let { Engine(it, t) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(76.dp)) { Say("Brillo", color = Horizon.Titanium); Say(light?.let { "${(it * 100).roundToInt()} %" } ?: "Automático", style = Type.small, color = Horizon.Dim, lines = 1) }
            Slide(light ?: 0.5f, { t.setBrightness(it) }, "Brillo", Modifier.weight(1f), 0.01f..1f)
            if (light != null) Act("Soltar", { t.setBrightness(null) }, weight = Weight.QUIET)
        }
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(0.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 4) {
            Orb(Glyphs.Moon, "No molestar", quiet, t::toggleQuiet, size = 46.dp, locked = Need.QUIET !in have)
            Orb(Glyphs.Hud, "HUD", hud, t::toggleHud, size = 46.dp)
            Orb(Glyphs.Shot, "Captura", false, t::shot, size = 46.dp)
            Orb(Glyphs.Record, if (rec != null) "Detener" else "Grabar", rec != null, t::record, size = 46.dp, note = rec?.let { HudText.clock(it) })
            Orb(Glyphs.NoTouch, "Bloqueo", false, t::lock, size = 46.dp)
            Orb(Glyphs.Edges, "Bordes", edges, t::toggleEdges, size = 46.dp)
            Orb(Glyphs.Landscape, "Horizontal", land, t::toggleLandscape, size = 46.dp)
            Orb(LrIcons.Timer, "Aviso", timer > 0, t::nextTimer, size = 46.dp, note = if (timer > 0) "$timer min" else null)
            Orb(LrIcons.Memory, "Cerrar apps", false, t::closeCached, size = 46.dp, locked = Need.LINK !in have, busy = busy)
            Orb(Glyphs.Dot, "Punto fijo", dot, t::toggleDot, size = 46.dp)
            Orb(Glyphs.Eye, "Color", color != ColorHelp.NONE, t::nextColor, size = 46.dp, locked = Need.LINK !in have, note = if (color != ColorHelp.NONE) color.label else null)
        }
        AnimatedVisibility(message != null, enter = fadeIn(), exit = fadeOut()) { Say(message.orEmpty(), style = Type.small, color = Horizon.Flare, modifier = Modifier.padding(top = 10.dp)) }
        Spacer(Modifier.height(14.dp))
        Say("Perfil", color = Horizon.Titanium)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            profiles.forEach { p -> Choice(listOf(p.id to if (sure?.id == p.id) "¿Usar ${p.name}?" else p.name), live?.profile?.id, { t.use(p) }) }
        }
        sure?.let { Say("Es experimental: gasta mucho más y calienta más. Tocalo otra vez para usarlo.", style = Type.small, color = Horizon.Alarm, modifier = Modifier.padding(top = 6.dp)) }
        if (sure == null) live?.outcomes?.filter { it.result != Result.DONE }?.forEach { Say("${it.step.title}: ${it.note.replaceFirstChar(Char::lowercase)}", style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(top = 6.dp)) }
    }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Act("Seguir jugando", leave, weight = Weight.MAIN)
            Act("Terminar sesión", t::end, icon = Glyphs.Stop)
        }
    }
}
