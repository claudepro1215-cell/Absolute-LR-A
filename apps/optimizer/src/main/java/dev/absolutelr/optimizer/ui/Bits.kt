package dev.absolutelr.optimizer.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.absolutelr.adaptive.Grade
import dev.absolutelr.adaptive.Room
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.HoleSwitch
import dev.absolutelr.design.space.Orbit
import dev.absolutelr.design.space.Seam
import dev.absolutelr.design.space.Slab
import dev.absolutelr.design.space.Space
import dev.absolutelr.design.space.SpaceIcons
import dev.absolutelr.design.space.rememberPulse
import dev.absolutelr.design.space.touchable

/** How far down a page begins, in px. Only the pictures of the tests use it. */
internal val LocalPeek = staticCompositionLocalOf { 0 }

/**
 * [what] while the app is in sight, and again each time that it comes back. Compose stops drawing when the app is left, but not what a page began: with the live
 * engine on, Android does not freeze the process either, and a page left open would go on reading the phone behind everybody's back.
 */
@Composable
internal fun InSight(vararg keys: Any?, what: suspend () -> Unit) {
    val life = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(life, *keys) { life.repeatOnLifecycle(Lifecycle.State.STARTED) { what() } }
}

/** A page like any other: its bar over the horizon, its list under it, and its readings while it is in sight. */
@Composable
fun Sheaf(page: Page, focus: String? = null, title: String = page.title, list: LazyListState = rememberLazyListState(0, LocalPeek.current), end: @Composable RowScope.() -> Unit = {}, content: LazyListScope.(LazyListState) -> Unit) {
    val desk = LocalDesk.current
    InSight(page, focus) { desk.asks.look(page, focus) }
    Box(Modifier.fillMaxSize().testTag("pagina.${page.name.lowercase()}")) {
        PageList(list) { content(list) }
        Bar(title, desk.back, solid = true) { end(); if (page !in Page.settings) Cog() }
    }
}

/** A name and what goes under it. */
fun LazyListScope.part(key: String, list: LazyListState, title: String? = null, depth: Int = 2, content: @Composable ColumnScope.() -> Unit) = item(key) {
    Column(Modifier.lens(list, key)) {
        if (title != null) { Heading(title); Spacer(Modifier.height(6.dp)) }
        Slab(Modifier.testTag("parte.$key"), depth, content)
    }
}

@Composable internal fun Thin(start: Dp = 16.dp) = Seam(Modifier.padding(start = start, end = 16.dp))

@Composable
internal fun Line(name: String, value: String, tint: Color = Space.Ice, about: String? = null) {
    Sides(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.heightIn(min = 46.dp).padding(horizontal = 16.dp, vertical = 9.dp),
        { Column { LrText(name, style = Lr.type.label, color = Space.Titanium); if (about != null) LrText(about, style = Lr.type.caption, color = Space.Dim) } },
        { LrText(value, style = Lr.type.label, color = tint, textAlign = TextAlign.End) },
    )
}

/** A name and its value, one at each side. The value takes what it needs, and the name keeps what it needs or a bit less than half, whichever is less: nothing wraps while there is room. */
@Composable
internal fun Sides(modifier: Modifier, name: @Composable () -> Unit, value: @Composable () -> Unit) = Layout({ Box { name() }; Box { value() } }, modifier) { m, c ->
    val gap = 12.dp.roundToPx(); val wide = (c.maxWidth - gap).coerceAtLeast(0)
    val keep = minOf(m[0].maxIntrinsicWidth(Constraints.Infinity), wide * 44 / 100)
    val end = m[1].measure(Constraints(maxWidth = wide - keep)); val start = m[0].measure(Constraints(maxWidth = (wide - end.width).coerceAtLeast(0)))
    val high = maxOf(start.height, end.height, c.minHeight)
    layout(c.maxWidth, high) { start.placeRelative(0, (high - start.height) / 2); end.placeRelative(c.maxWidth - end.width, (high - end.height) / 2) }
}

private val UNIT = Regex("(\\d) (%|kB|MB|GB|°C|ms|s|min|h|Hz|MHz|GHz|W|mAh)(?![\\p{L}\\d])")
/** A number and its unit do not part at the end of a line. */
internal fun tight(text: String): String = UNIT.replace(text, "$1\u00A0$2")
/** What has to be known, said once and quietly. */
@Composable internal fun Say(text: String, modifier: Modifier = Modifier, tint: Color = Space.Dim) = LrText(remember(text) { tight(text) }, modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = Lr.type.caption, color = tint)

/** One word about the state of something: a dot with the colour, and the word that says it without the colour. */
@Composable
internal fun Tag(text: String, tint: Color, modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.12f)).padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(tint, CircleShape)); Spacer(Modifier.width(6.dp)); LrText(text, style = Lr.type.caption, color = Space.Ice, maxLines = 1)
    }
}
internal fun Room.tint(): Color = when (this) { Room.WIDE, Room.NORMAL -> Space.Mint; Room.TIGHT -> Space.Amber; Room.LOW -> Space.Red }
internal fun Grade?.tint(): Color = when (this) { null -> Space.Mint; Grade.INFO -> Space.Sky; Grade.MILD -> Space.Amber; Grade.STRONG -> Space.Amber; Grade.URGENT -> Space.Red }

/** Something of LR that is on or off. What belongs to the phone goes through the engine of settings, and is drawn by [ItemRow]. */
@Composable
internal fun Flip(title: String, about: String?, on: Boolean, tag: String, enabled: Boolean = true, onFlip: (Boolean) -> Unit) {
    val pulse = rememberPulse()
    Row(
        Modifier.fillMaxWidth().testTag(tag).touchable(role = Role.Switch, enabled = enabled) { pulse.flip(!on); onFlip(!on) }.semantics(mergeDescendants = true) { toggleableState = ToggleableState(on) }.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) { LrText(title, style = Lr.type.body, color = if (enabled) Space.Ice else Space.Titanium); if (about != null) LrText(about, style = Lr.type.caption, color = Space.Dim) }
        Spacer(Modifier.width(12.dp)); HoleSwitch(on, enabled = enabled)
    }
}

/** A door to another place. [out]: it leaves LR. */
@Composable
internal fun Go(title: String, about: String? = null, icon: ImageVector? = null, out: Boolean = false, tag: String = "", value: String? = null, onClick: (Spot) -> Unit) {
    val spot = remember { Spot() }
    Row(Modifier.fillMaxWidth().spot(spot).testTag(tag).touchable { onClick(spot) }.heightIn(min = 60.dp).padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Orbit(icon, lit = !out, size = 38.dp); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) { LrText(title, style = Lr.type.body, color = if (out) Space.Titanium else Space.Ice); if (about != null) LrText(about, style = Lr.type.caption, color = Space.Dim) }
        if (value != null) { Spacer(Modifier.width(10.dp)); LrText(value, style = Lr.type.numeric, color = Space.Titanium, maxLines = 1) }
        if (out) { Spacer(Modifier.width(8.dp)); LrIcon(SpaceIcons.Out, tint = Space.Dim, size = 22.dp) }
    }
}

/** What is not seen until it is asked for. */
@Composable
internal fun Fold(title: String, about: String? = null, value: String? = null, tag: String = "", start: Boolean = false, icon: ImageVector? = null, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(start) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().testTag(tag).touchable(said = if (open) "Cerrar" else "Ver más") { open = !open }.heightIn(min = 54.dp).padding(start = if (icon != null) 14.dp else 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Orbit(icon, lit = open, size = 38.dp); Spacer(Modifier.width(14.dp)) }
            Column(Modifier.weight(1f)) { LrText(title, style = Lr.type.body); if (about != null) LrText(about, style = Lr.type.caption, color = Space.Dim) }
            if (value != null) { Spacer(Modifier.width(10.dp)); LrText(value, style = Lr.type.numeric, color = Space.Titanium, maxLines = 1) }
            Spacer(Modifier.width(8.dp)); LrIcon(SpaceIcons.Down, Modifier.rotate(if (open) 180f else 0f), tint = Space.Dim, size = 20.dp)
        }
        AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) { Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), content = content) }
    }
}

/** Two or more that exclude one another, when they do not fit in one line. */
@Composable
internal fun Chips(all: List<String>, chosen: Int, modifier: Modifier = Modifier, tag: String = "", onChoose: (Int) -> Unit) {
    val pulse = rememberPulse()
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        all.forEachIndexed { i, t ->
            val on = i == chosen
            Box(
                Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(if (on) Space.Ultramarine else Space.Marine).testTag("$tag.$i").touchable(role = Role.RadioButton) { if (!on) pulse.flip(true); onChoose(i) }.semantics { selected = on }.padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) { LrText(t, style = Lr.type.label, color = if (on) Space.Ice else Space.Titanium, maxLines = 1) }
        }
    }
}

@Composable
internal fun AppIcon(pkg: String, size: Dp = 38.dp) {
    val asks = LocalDesk.current.asks
    var image by remember(pkg) { mutableStateOf(asks.kept(pkg)) }
    LaunchedEffect(pkg) { if (image == null) image = asks.icon(pkg) }
    val i = image
    if (i != null) Image(i, null, Modifier.size(size)) else Orbit(SpaceIcons.Squares, lit = false, size = size)
}

/** Something that cannot be known or done here yet, why, and what gives it. */
@Composable
internal fun Need(title: String, about: String, p: Permit, modifier: Modifier = Modifier) {
    val desk = LocalDesk.current
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp).testTag("falta.${p.id}"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { LrText(title, style = Lr.type.body); LrText(about, style = Lr.type.caption, color = Space.Titanium) }
        Spacer(Modifier.width(10.dp)); WordButton("Ver", strong = true) { desk.ask(p) }
    }
}
