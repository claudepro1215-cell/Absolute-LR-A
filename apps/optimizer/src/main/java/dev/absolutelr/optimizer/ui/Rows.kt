package dev.absolutelr.optimizer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.HoleSwitch
import dev.absolutelr.design.space.LightSlider
import dev.absolutelr.design.space.OrbitChoice
import dev.absolutelr.design.space.Space
import dev.absolutelr.design.space.SpaceIcons
import dev.absolutelr.design.space.rememberPulse
import dev.absolutelr.design.space.touchable
import dev.absolutelr.engine.Control
import dev.absolutelr.engine.Door
import dev.absolutelr.engine.Fact
import dev.absolutelr.engine.Item
import dev.absolutelr.engine.Live
import dev.absolutelr.engine.Setting

/**
 * One thing of the catalogue, drawn as what it is. What decides is its kind: a [Setting] gets its control, a [Door] an arrow that leaves LR and a [Fact]
 * only its value. [where]: says which page it belongs to, for the search. [lit]: points at it when it comes from there.
 */
@Composable
fun ItemRow(i: Item, modifier: Modifier = Modifier, where: Boolean = false, lit: Boolean = false, /** in place of its own */ name: String? = null, /** what has to be known before turning it off */ sure: String? = null, onTitle: (() -> Unit)? = null) {
    val m = modifier.then(if (lit) Modifier.pointed() else Modifier).testTag(i.id)
    @Suppress("UNCHECKED_CAST")
    when (i) {
        is Setting<*> -> when (i.control) {
            is Control.Switch -> SwitchRow(i as Setting<Boolean>, m, where, name, sure)
            is Control.Slide -> SlideRow(i as Setting<Int>, m, where, onTitle)
            is Control.Pick<*> -> PickRow(i as Setting<Any>, m, where, onTitle)
            is Control.Tone -> ToneRow(i as Setting<String>, m, where)
        }
        is Door -> DoorRow(i, m, where)
        is Fact -> FactRow(i, m, where)
    }
}

/** The name of a control that has its own place to be touched. Holding it opens the original; from the search, touching it goes to its page. */
@Composable
private fun Modifier.heading(s: Setting<*>, onTitle: (() -> Unit)?): Modifier {
    val desk = LocalDesk.current
    val hand = LocalHapticFeedback.current
    val label = "Abrir en ${desk.settings}"
    if (onTitle != null) return touchable(said = "Ver en ${s.place.title}", onHold = { desk.open(s.official) }, holdSaid = label, onClick = onTitle)
    return semantics { customActions = listOf(CustomAccessibilityAction(label) { desk.open(s.official); true }) }
        .pointerInput(s) { detectTapGestures(onLongPress = { hand.performHapticFeedback(HapticFeedbackType.LongPress); desk.open(s.official) }) }
}

/** A light that goes over the row and leaves. */
@Composable
private fun Modifier.pointed(): Modifier {
    val glow = remember { Animatable(1f) }
    LaunchedEffect(Unit) { glow.animateTo(0f, tween(1600, 500)) }
    return drawBehind { if (glow.value > 0f) drawRect(Space.Beam, alpha = 0.20f * glow.value) }
}

@Composable
private fun Head(i: Item, value: String?, where: Boolean, modifier: Modifier = Modifier, live: Live<*>? = null, dim: Boolean = false, name: String? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            LrText(name ?: i.title, style = Lr.type.body, color = if (dim) Space.Titanium else Space.Ice)
            val under = live?.trouble ?: if (where) i.place.title else (i as? Setting<*>)?.note
            if (under != null) LrText(under, style = Lr.type.caption, color = if (live?.trouble != null) Space.Amber else Space.Dim)
        }
        if (value != null) { Spacer(Modifier.width(12.dp)); LrText(value, style = Lr.type.numeric, color = Space.Titanium, maxLines = 1) }
    }
}

@Composable
private fun SwitchRow(s: Setting<Boolean>, modifier: Modifier, where: Boolean, name: String? = null, sure: String? = null) {
    val desk = LocalDesk.current
    val pulse = rememberPulse()
    val live by remember(s) { desk.engine.live(s) }.collectAsStateWithLifecycle()
    val on = live.value == true
    fun now() { val miss = desk.engine.change(s, !on); if (miss != null) { pulse.no(); desk.ask(miss) } else pulse.flip(!on) }
    fun flip() { if (sure != null && on && live.missing == null) desk.sure(Sure("¿Apagar «${name ?: s.title}»?", sure, "Apagar", ::now)) else now() }
    Row(
        modifier.fillMaxWidth().touchable(role = Role.Switch, onHold = { desk.open(s.official) }, holdSaid = "Abrir en ${desk.settings}", onClick = ::flip)
            .semantics(mergeDescendants = true) { toggleableState = ToggleableState(on); stateDescription = live.text.orEmpty() }
            .heightIn(min = 62.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Head(s, null, where, Modifier.weight(1f), live, name = name)
        Spacer(Modifier.width(12.dp))
        HoleSwitch(on, enabled = live.value != null && live.missing == null)
    }
}

@Composable
private fun SlideRow(s: Setting<Int>, modifier: Modifier, where: Boolean, onTitle: (() -> Unit)?) {
    val desk = LocalDesk.current
    val c = s.control as Control.Slide
    val live by remember(s) { desk.engine.live(s) }.collectAsStateWithLifecycle()
    val range = remember(live.value) { c.range() }
    val place = live.value?.let { c.toPlace(it, range) } ?: 0f
    Column(modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp)) {
        Head(s, live.text ?: "…", where, Modifier.heading(s, onTitle).padding(horizontal = 16.dp, vertical = 2.dp), live)
        LightSlider(
            place, s.title, live.text.orEmpty(), modifier = Modifier.padding(horizontal = 8.dp).testTag("${s.id}.control"), stops = if (c.stepped) range.last - range.first + 1 else 0, locked = live.missing != null, onLocked = { live.missing?.let(desk.ask) },
            onSlide = { desk.engine.slide(s, c.toValue(it, range))?.let(desk.ask) },
            onSettle = { p -> val v = c.toValue(p, range); val miss = desk.engine.slide(s, v); if (miss != null) desk.ask(miss) else desk.engine.settle(s, v) },
        )
    }
}

@Composable
private fun PickRow(s: Setting<Any>, modifier: Modifier, where: Boolean, onTitle: (() -> Unit)?) {
    val desk = LocalDesk.current
    val c = s.control as Control.Pick<Any>
    val live by remember(s) { desk.engine.live(s) }.collectAsStateWithLifecycle()
    val options = remember(live.value) { c.options() }
    val at = options.indexOfFirst { o -> live.value?.let { s.same(o.value, it) } == true }
    fun choose(i: Int) { options.getOrNull(i)?.let { desk.engine.change(s, it.value) }?.let(desk.ask) }
    Column(modifier.fillMaxWidth().padding(top = 10.dp, bottom = if (c.ordered) 4.dp else 14.dp), verticalArrangement = Arrangement.spacedBy(if (c.ordered) 0.dp else 8.dp)) {
        Head(s, if (c.ordered) live.text ?: "…" else null, where, Modifier.heading(s, onTitle).padding(horizontal = 16.dp, vertical = 2.dp), live)
        if (c.ordered) LightSlider(
            if (at >= 0 && options.size > 1) at / (options.size - 1f) else 0f, s.title, live.text.orEmpty(), modifier = Modifier.padding(horizontal = 8.dp).testTag("${s.id}.control"),
            stops = options.size, marks = true, locked = live.missing != null, onLocked = { live.missing?.let(desk.ask) }, onSlide = { },
            onSettle = { p -> choose(Math.round(p * (options.size - 1))) },
        ) else OrbitChoice(options.map { it.title }, at, ::choose, Modifier.padding(horizontal = 12.dp).testTag("${s.id}.control"), locked = live.missing != null)
    }
}

@Composable
private fun ToneRow(s: Setting<String>, modifier: Modifier, where: Boolean) {
    val desk = LocalDesk.current
    val live by remember(s) { desk.engine.live(s) }.collectAsStateWithLifecycle()
    Row(
        modifier.fillMaxWidth().touchable(onHold = { desk.open(s.official) }, holdSaid = "Abrir en ${desk.settings}") { live.missing?.let(desk.ask) ?: desk.tones(s) }
            .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { Head(s, live.text ?: "…", where, live = live) }
}

@Composable
private fun DoorRow(d: Door, modifier: Modifier, where: Boolean) {
    val desk = LocalDesk.current
    val said by remember(d) { desk.engine.said(d) }.collectAsStateWithLifecycle()
    Row(
        modifier.fillMaxWidth().touchable(said = "Abrir en ${desk.settings}") { desk.open(d.official) }.heightIn(min = 56.dp).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            LrText(d.title, style = Lr.type.body, color = Space.Titanium)
            val under = listOfNotNull(said, if (where) "${d.place.title} · abre ${desk.settings}" else null).joinToString(" · ")
            if (under.isNotEmpty()) LrText(under, style = Lr.type.caption, color = Space.Dim)
        }
        LrIcon(SpaceIcons.Out, tint = Space.Dim, size = 22.dp)
    }
}

@Composable
private fun FactRow(f: Fact, modifier: Modifier, where: Boolean) {
    val desk = LocalDesk.current
    val said by remember(f) { desk.engine.said(f) }.collectAsStateWithLifecycle()
    Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Head(f, null, where, Modifier.weight(0.8f), dim = true)
        Spacer(Modifier.width(12.dp))
        LrText(said ?: "No lo informa", Modifier.weight(1.2f), style = Lr.type.label, color = if (said != null) Space.Ice else Space.Dim, textAlign = TextAlign.End)
    }
}

/** The ones that this phone really has. Until it is known, all of them. */
@Composable
internal fun here(all: List<Item>): List<Item> {
    val desk = LocalDesk.current
    val routes by desk.engine.routes.collectAsStateWithLifecycle()
    return all.filter { i -> when (i) { is Setting<*> -> remember(i) { desk.engine.live(i) }.collectAsStateWithLifecycle().value.here; is Door -> routes?.containsKey(i.id) != false; is Fact -> true } }
}

/** Some of the catalogue, one under the other. */
@Composable
internal fun Items(ids: List<String>, focus: String? = null) {
    val desk = LocalDesk.current
    here(ids.mapNotNull(desk.engine::item)).forEachIndexed { n, i -> if (n > 0) dev.absolutelr.design.space.Seam(Modifier.padding(horizontal = 16.dp)); ItemRow(i, lit = i.id == focus) }
}
