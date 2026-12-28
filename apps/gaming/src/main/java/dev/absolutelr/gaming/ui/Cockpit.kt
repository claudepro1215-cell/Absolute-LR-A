package dev.absolutelr.gaming.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.lrPressable
import dev.absolutelr.gaming.ai.Phase
import dev.absolutelr.gaming.hole.Pose
import dev.absolutelr.gaming.profile.Profile

/**
 * The whole app: the hole behind, the rail at the left, and the place where one is. The hole is not a background of each
 * screen: there is only one, and going from one place to another moves the camera around it.
 */
@Composable
fun Cockpit(ui: Ui, o: Orders, hole: @Composable (Pose) -> Unit) {
    BackHandler(ui.place != Place.CORE) { o.go(if (ui.place.home != ui.place) ui.place.home else Place.CORE) }
    val cut = WindowInsets.displayCutout.asPaddingValues()
    val dir = LocalLayoutDirection.current
    val start = cut.calculateStartPadding(dir)
    val calm = LocalCalm.current
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Horizon.Void)
            // any touch wakes the hole up from its slow rhythm
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); o.touched() } } },
    ) {
        hole(ui.pose(maxWidth, start))
        // first the hole, then the instruments
        var arrived by remember { mutableStateOf(calm) }
        LaunchedEffect(Unit) { arrived = true }
        val seen by animateFloatAsState(if (ui.launching || !arrived) 0f else 1f, if (ui.launching) tween(260) else tween(700, 260), label = "seen")
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = seen }) {
            val right = cut.calculateEndPadding(dir) + 28.dp
            val group = Place.group(ui.place)
            CompositionLocalProvider(LocalEdges provides PaddingValues(start = start + RailWidth + 14.dp, end = right, top = if (group.size > 1) 58.dp else 16.dp, bottom = 14.dp)) {
                AnimatedContent(
                    ui.place, Modifier.fillMaxSize(), label = "place",
                    transitionSpec = {
                        val way = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        // the old place goes out at once, the new one arrives while the hole is still travelling
                        (fadeIn(tween(260, 90)) + (if (calm) fadeIn() else slideInHorizontally(tween(380, 60)) { way * it / 28 })) togetherWith fadeOut(tween(90))
                    },
                ) { p ->
                    when (p) {
                        Place.CORE -> CoreScreen(ui, o)
                        Place.AI -> AiScreen(ui, o)
                        Place.LIBRARY -> LibraryScreen(ui, o)
                        Place.PROFILES -> ProfilesScreen(ui, o)
                        Place.HUD -> HudScreen(ui, o)
                        Place.SESSIONS -> SessionsScreen(ui, o)
                        Place.LAB -> LabScreen(ui, o)
                        Place.SYSTEM -> SystemScreen(ui, o)
                        Place.BENCH -> BenchScreen(ui, o)
                        Place.MEMORY -> MemoryScreen(ui, o)
                        Place.DISPLAY -> DisplayScreen(ui, o)
                        Place.MONITOR -> MonitorScreen(ui, o)
                        Place.FEATURES -> FeaturesScreen(ui, o)
                    }
                }
            }
            if (group.size > 1) Tabs(ui.place, group, o, Modifier.padding(start = start + RailWidth + 14.dp, end = right, top = 10.dp))
            Rail(ui, o, Modifier.padding(start = start))
        }
        AnimatedVisibility(ui.asking != null, enter = fadeIn(tween(160)), exit = fadeOut(tween(120))) { Sure(ui.asking, o) }
        AnimatedVisibility(ui.message != null, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp), enter = fadeIn(), exit = fadeOut()) {
            Slab { Say(ui.message.orEmpty(), style = Type.label, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) }
        }
    }
}

val RailWidth = 84.dp

/** The name of the group, and its places. The line of light under the chosen one slides from one to the other. */
@Composable
private fun Tabs(at: Place, group: List<Place>, o: Orders, modifier: Modifier) = Row(modifier.height(42.dp), verticalAlignment = Alignment.CenterVertically) {
    Say(at.home.title, style = Type.place, lines = 1)
    Spacer(Modifier.width(26.dp))
    group.forEach { p ->
        val on = p == at
        val lit by animateFloatAsState(if (on) 1f else 0f, tween(220), label = "tab")
        Box(
            Modifier.semantics { selected = on }.lrPressable(role = Role.Tab) { o.go(p) }.drawBehind {
                if (lit > 0f) { val w = size.width * (0.35f + 0.65f * lit); val y = size.height - 4.dp.toPx(); drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Horizon.Crimson, Horizon.Flare, Color.Transparent), (size.width - w) / 2, (size.width + w) / 2), Offset((size.width - w) / 2, y), Offset((size.width + w) / 2, y), 2.dp.toPx(), alpha = lit) }
            }.padding(horizontal = 13.dp, vertical = 10.dp),
        ) { Say(p.tab, style = Type.label, color = if (on) Horizon.Ice else Horizon.Titanium, lines = 1) }
    }
}

/** Extreme asks once per choice: what it is, what it costs, and what it does not touch. */
@Composable
private fun Sure(p: Profile?, o: Orders) {
    // what is leaving the screen keeps its last value
    var shown by remember { mutableStateOf(p) }
    if (p != null) shown = p
    val m = shown ?: return
    BackHandler(p != null) { o.sure(false) }
    Box(Modifier.fillMaxSize().background(Horizon.Void.copy(alpha = 0.86f)).pointerInput(Unit) { detectTapGestures { o.sure(false) } }, contentAlignment = Alignment.Center) {
        Slab(Modifier.width(470.dp).pointerInput(Unit) { detectTapGestures { } }) {
            Column(Modifier.padding(horizontal = 26.dp, vertical = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { HoleMark(Modifier.size(34.dp)); Spacer(Modifier.width(12.dp)); Say(m.name, style = Type.name); Spacer(Modifier.width(12.dp)); Tag("Experimental", Horizon.Alarm) }
                Spacer(Modifier.height(10.dp))
                Say("Pide todo a la vez: menos resolución, pantalla al máximo, modo rendimiento de HyperOS, y cierra las apps que no protegiste, también las que trabajan atrás.")
                Spacer(Modifier.height(8.dp))
                Say("Gasta mucha más batería y calienta más. En algunos juegos no gana nada, y si el teléfono se calienta puede terminar rindiendo menos que Stable FPS: comparalo en Performance › Comparativa.", color = Horizon.Titanium)
                Spacer(Modifier.height(8.dp))
                Say("Las protecciones térmicas y de batería de Android y Xiaomi siguen activas. Al terminar, todo vuelve a como estaba.", color = Horizon.Titanium)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Act("Usar Extreme", { o.sure(true) }, weight = Weight.MAIN); Act("Mejor no", { o.sure(false) }) }
            }
        }
    }
}

@Composable
private fun Rail(ui: Ui, o: Orders, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxHeight().width(RailWidth)) { val names = maxHeight >= 385.dp; Column(
        Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Horizon.Void.copy(alpha = 0.8f), Color.Transparent))).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Place.rail.forEach { p ->
            val on = p == ui.place.home
            val lit by animateFloatAsState(if (on) 1f else 0f, tween(260), label = "rail")
            Column(
                Modifier.weight(1f).width(RailWidth).semantics(mergeDescendants = true) { selected = on; if (!names) contentDescription = p.title }.lrPressable(role = Role.Tab) { o.go(p) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        if (lit > 0f) { val r = size.minDimension / 2 - 2.dp.toPx(); halo(center, r, 1.4f, 0.5f * lit); drawCircle(Horizon.Void, r, alpha = lit); photon(center, r * (1.2f - 0.2f * lit), 1.8.dp.toPx(), -50f, lit) }
                    }
                    if (p == Place.CORE) HoleMark(Modifier.size(if (on) 19.dp else 24.dp)) else LrIcon(p.icon, tint = if (on) Horizon.Ice else Horizon.Titanium, size = 18.dp)
                    // something is missing, or something is running
                    val busy = p == Place.PROFILES && !on && ui.live?.pilot?.let { it.phase == Phase.TRYING || it.phase == Phase.HOLDING || it.phase == Phase.GUARDING } == true
                    if (busy) Canvas(Modifier.align(Alignment.TopEnd).padding(3.dp).size(6.dp)) { drawCircle(if (ui.live?.pilot?.phase == Phase.GUARDING) Horizon.Alarm else Horizon.Flare) }
                    if (p == Place.SYSTEM && ui.allowed.missing > 0 && !on) Canvas(Modifier.align(Alignment.TopEnd).padding(4.dp).size(6.dp)) { drawCircle(Horizon.Flare) }
                }
                if (names) { Spacer(Modifier.height(1.dp)); Say(p.title, style = Type.small.copy(fontSize = 11.5.sp, lineHeight = 15.sp), color = if (on) Horizon.Ice else Horizon.Dim, lines = 1) }
            }
        }
    } }
}
