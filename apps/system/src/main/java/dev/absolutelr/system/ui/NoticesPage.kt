package dev.absolutelr.system.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.system.panel.Flowing
import dev.absolutelr.system.panel.PanelActions
import dev.absolutelr.system.panel.Stage
import dev.absolutelr.system.phone.Door
import dev.absolutelr.system.phone.Notice
import dev.absolutelr.system.phone.Stack
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How long ago, short. */
fun ago(time: Long, now: Long = System.currentTimeMillis()): String {
    val m = ((now - time) / 60_000).coerceAtLeast(0)
    return when { m < 1 -> "ahora"; m < 60 -> "$m min"; m < 60 * 24 -> "${m / 60} h"; m < 60 * 48 -> "ayer"; else -> "${m / (60 * 24)} días" }
}

/** The notifications of the phone in the glass of the house. The finger to the right takes one away; to the left, it goes back to the controls. */
@Composable
internal fun NoticesPage(all: List<Stack>, list: LazyListState, head: Dp, solid: Float, accent: Color, flow: Flowing, actions: PanelActions, pull: NestedScrollConnection, door: Door = Door.OPEN) {
    val (behind, seen) = remember(all) { all.partition { it.quiet } }
    // the ones of the system are folded each time that the panel opens
    var unfolded by remember { mutableStateOf(false) }
    LifecycleStartEffect(Unit) { onStopOrDispose { unfolded = false } }
    Column(Modifier.fillMaxSize().page(flow, left = true)) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().nestedScroll(pull).pointerInput(actions) { detectTapGestures { actions.close() } }, list,
            contentPadding = PaddingValues(start = Side, end = Side, top = head, bottom = Gap), verticalArrangement = Arrangement.spacedBy(Gap),
        ) {
            if (seen.isEmpty()) item(key = "none") {
                Column(Modifier.fillParentMaxWidth().fillParentMaxHeight(if (behind.isEmpty()) 0.72f else 0.6f).arrive(4, flow, left = true), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    LrIcon(LrIcons.Hole, tint = Space.Sky.copy(alpha = 0.75f), size = 44.dp)
                    Spacer(Modifier.height(12.dp))
                    // an empty page is only the truth if Android is handing them over
                    LrText(when (door) { Door.OPEN -> "Sin notificaciones"; Door.WAITING -> "Cargando notificaciones"; Door.SHUT -> "Android no conectó las notificaciones" }, style = Lr.type.headline, textAlign = TextAlign.Center)
                    if (door == Door.SHUT) {
                        Spacer(Modifier.height(8.dp))
                        LrText("El permiso está dado, pero no llega ninguna. Apagalo y volvé a prenderlo.", style = Lr.type.label, color = Lr.colors.textSecondary, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(14.dp))
                        Choice("Abrir el permiso", accent, Modifier) { actions.noticeAccess() }
                    } else Which(actions)
                }
            }
            if (seen.any { s -> s.all.any { it.hidden } }) item(key = "closed") {
                Row(
                    Modifier.fillMaxWidth().animateItem().arrive(2, flow, left = true).semantics { contentDescription = "Desbloquear para ver el contenido" }.lrPressable(role = Role.Button) { actions.unlock() }.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    LrIcon(Glyphs.Lock, tint = Space.Sky, size = 17.dp)
                    Spacer(Modifier.width(8.dp))
                    LrText("Desbloquear para ver el contenido", style = Lr.type.label, color = Space.Sky, maxLines = 1)
                }
            }
            itemsIndexed(seen, key = { _, s -> s.packageName }) { i, s ->
                Group(s, solid, accent, actions, Modifier.animateItem().arrive((2 + i * 1.6f).roundToInt().coerceAtMost(Stage.PIECES - 2), flow, left = true, drift = 0.3f + 0.12f * (i % 5)))
            }
            if (behind.isNotEmpty()) item(key = "behind") {
                val n = behind.sumOf { it.all.size }
                Behind(n, unfolded, Modifier.animateItem().arrive((3 + seen.size * 1.6f).roundToInt().coerceAtMost(Stage.PIECES - 2), flow, left = true)) { unfolded = !unfolded }
            }
            if (unfolded) items(behind, key = { "behind " + it.packageName }) { s -> Group(s, solid * 0.7f, accent, actions, Modifier.animateItem()) }
            if (seen.isNotEmpty()) item(key = "which") { Box(Modifier.fillMaxWidth().animateItem(), contentAlignment = Alignment.Center) { Which(actions) } }
        }
        Foot(
            listOf(Triple(Glyphs.Broom, "Borrar todo", actions::clearNotices), Triple(Glyphs.Original, "Panel original", actions::originalNotices), Triple(Glyphs.Panel, "Controles") { actions.turn(false, 0f) }),
            solid, accent, flow, left = true, Modifier.padding(horizontal = Side),
        )
        Spacer(Modifier.height(8.dp))
    }
}

/** Where the notices that only say that something works behind are kept: all together, and open for whoever wants to look. */
@Composable
private fun Behind(count: Int, open: Boolean, modifier: Modifier, tap: () -> Unit) {
    val turned by animateFloatAsState(if (open) 1f else 0f, spring(0.8f, 420f), label = "behind")
    Row(
        modifier.fillMaxWidth().semantics { contentDescription = if (open) "Plegar los avisos del sistema" else "Ver los $count avisos del sistema" }.lrPressable(role = Role.Button, onClick = tap).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        LrText(if (count == 1) "1 aviso del sistema" else "$count avisos del sistema", style = Lr.type.label, color = Space.Dim, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        LrIcon(LrIcons.ChevronRight, Modifier.graphicsLayer { rotationZ = 90f + 180f * turned }, tint = Space.Dim, size = 16.dp)
    }
}

/** An app that was turned off sends nothing any more, so it has to be possible to find it without a notice of its own. */
@Composable
private fun Which(actions: PanelActions) = LrText(
    "Elegir qué apps avisan", style = Lr.type.label, color = Space.Titanium,
    modifier = Modifier.lrPressable(role = Role.Button) { actions.noticeApps() }.padding(horizontal = 16.dp, vertical = 12.dp),
)

@Composable
private fun Group(s: Stack, solid: Float, accent: Color, actions: PanelActions, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val turned by animateFloatAsState(if (open) 1f else 0f, spring(0.8f, 420f), label = "open")
    var asked by remember { mutableStateOf(false) } // held: what can be done with this app
    val can = s.all.filter { it.clearable }
    val expandable = s.all.size > 1 || s.all[0].run { acts.isNotEmpty() || picture != null || more.length > text.length || text.length > 80 }
    Column(modifier.fillMaxWidth().swipeAway(can.isNotEmpty() && !open) { actions.dismiss(can.map { it.key }) }.glass(Round, solid, accent).padding(vertical = 13.dp).animateContentSize(spring(0.9f, 460f))) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val icon = s.all[0].icon
            if (icon != null) Image(icon, null, Modifier.size(26.dp).clip(RoundedCornerShape(7.dp))) else LrIcon(Glyphs.Bell, tint = Space.Titanium, size = 22.dp)
            Spacer(Modifier.width(9.dp))
            Row(Modifier.weight(1f)) {
                LrText(s.app, style = Lr.type.caption, color = Lr.colors.textSecondary, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                LrText("  ·  " + ago(s.all[0].time), style = Lr.type.caption, color = Space.Dim, maxLines = 1)
            }
            if (expandable) Row(
                Modifier.heightIn(min = 34.dp).semantics { contentDescription = if (open) "Plegar ${s.app}" else "Desplegar ${s.app}" }.lrPressable(role = Role.Button) { open = !open }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (s.all.size > 1) LrText("${s.all.size}", style = Lr.type.caption, color = Space.Titanium)
                LrIcon(LrIcons.ChevronRight, Modifier.graphicsLayer { rotationZ = 90f + 180f * turned }, tint = Space.Titanium, size = 17.dp)
            } else Spacer(Modifier.height(34.dp))
        }
        (if (open) s.all else s.all.take(1)).forEach { n -> key(n.key) { One(n, open, s.all.size > 1, accent, actions) { asked = !asked } } }
        if (asked) Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // different things: one takes away what is here; another goes to the switch of Android for this app, and only this app; and the
            // last one only changes the place where LR shows the ones like this
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (can.isNotEmpty()) Choice(if (can.size > 1) "Descartar ${can.size}" else "Descartar", accent, Modifier.weight(1f)) { asked = false; actions.dismiss(can.map { it.key }) }
                Choice("Avisos de esta app", accent, Modifier.weight(1f)) { actions.noticeSettings(s.packageName) }
            }
            val move = s.all.filter { it.movable }.map { it.kind }.distinct()
            if (move.isNotEmpty()) Choice(if (s.quiet) "Mostrar con las demás" else "Mover a los avisos del sistema", accent, Modifier.fillMaxWidth()) { asked = false; move.forEach { actions.moveNotice(it, !s.quiet) } }
        }
    }
}

@Composable
private fun Choice(text: String, accent: Color, modifier: Modifier, tap: () -> Unit) =
    Box(modifier.height(38.dp).lrPressable(role = Role.Button, onClick = tap).glass(19.dp, 0.75f, accent).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        LrText(text, style = Lr.type.caption, color = Space.Ice, maxLines = 1)
    }

@Composable
private fun One(n: Notice, open: Boolean, many: Boolean, accent: Color, actions: PanelActions, hold: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().then(if (open && many) Modifier.swipeAway(n.clearable) { actions.dismiss(listOf(n.key)) } else Modifier)
            .lrPressable(role = Role.Button, onLongClick = hold) { actions.notice(n.key) }
            .semantics {
                customActions = listOfNotNull(
                    if (n.clearable) CustomAccessibilityAction("Descartar") { actions.dismiss(listOf(n.key)); true } else null,
                    CustomAccessibilityAction("Avisos de ${n.app}") { actions.noticeSettings(n.packageName); true },
                )
            }
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = if (open) 8.dp else 0.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                LrText(n.title, style = Lr.type.body.copy(fontWeight = FontWeight.Medium), color = if (n.silent) Space.Titanium else Space.Ice, maxLines = if (open) 3 else 1)
                val text = if (open) n.more.ifEmpty { n.text } else n.text
                if (text.isNotEmpty()) LrText(text, style = Lr.type.label, color = Lr.colors.textSecondary, maxLines = if (open) 14 else 2)
            }
            if (n.face != null) { Spacer(Modifier.width(12.dp)); Image(n.face, null, Modifier.size(44.dp).clip(CircleShape), contentScale = ContentScale.Crop) }
        }
        if (n.progress != null) Box(
            Modifier.padding(top = 9.dp).fillMaxWidth().height(4.dp).drawBehind {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(Space.Line, cornerRadius = r)
                drawRoundRect(Space.Sky, size = Size(size.width * n.progress, size.height), cornerRadius = r)
            },
        )
        if (open && n.picture != null) Image(n.picture, null, Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(max = 210.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
        if (open && n.acts.isNotEmpty()) Row(Modifier.padding(top = 10.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            n.acts.take(3).forEach { a ->
                Box(Modifier.weight(1f, fill = n.acts.size > 1).height(38.dp).lrPressable(role = Role.Button) { actions.noticeAct(n.key, a) }.glass(19.dp, 0.75f, accent) { if (a.reply) 1f else 0f }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    LrText(a.title, style = Lr.type.caption, color = Space.Ice, maxLines = 1)
                }
            }
        }
    }
}

/** To the right and away. What cannot be dismissed gives a little and comes back; to the left it is not for this one. */
@Composable
private fun Modifier.swipeAway(can: Boolean, gone: () -> Unit): Modifier {
    val x = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val end by rememberUpdatedState(gone)
    return this.pointerInput(can) {
        val speed = VelocityTracker()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var over = 0f
            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { c, o -> if (o > 0f) { c.consume(); over = o } } ?: return@awaitEachGesture
            speed.resetTracking(); speed.addPointerInputChange(start)
            fun move(d: Float) { val to = (x.value + if (can) d else d * 0.22f).coerceAtLeast(0f); scope.launch { x.snapTo(to) } }
            move(over)
            val whole = horizontalDrag(start.id) { c -> speed.addPointerInputChange(c); move(c.positionChange().x); c.consume() }
            val v = if (whole) speed.calculateVelocity().x else 0f
            scope.launch {
                if (can && whole && (v > 900.dp.toPx() || (x.value > size.width * 0.40f && v > -200f))) { x.animateTo(size.width * 1.15f, spring(1f, 420f), v); end(); delay(600); x.snapTo(0f) } else x.animateTo(0f, spring(0.78f, 420f), v)
            }
        }
    }.graphicsLayer { translationX = x.value; if (size.width > 0f) alpha = 1f - (x.value / size.width).coerceIn(0f, 1f) * 0.9f }
}
