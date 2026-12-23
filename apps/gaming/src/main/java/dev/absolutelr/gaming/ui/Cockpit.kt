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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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

/**
 * The whole app: the hole behind, the rail at the left, and the place where one is. The hole is not a background of each
 * screen: there is only one, and going from one place to another moves the camera around it.
 */
@Composable
fun Cockpit(ui: Ui, o: Orders, hole: @Composable (Pose) -> Unit) {
    BackHandler(ui.place != Place.CORE) { o.go(Place.CORE) }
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
            CompositionLocalProvider(LocalEdges provides PaddingValues(start = start + RailWidth + 14.dp, end = cut.calculateEndPadding(dir) + 28.dp, top = 16.dp, bottom = 14.dp)) {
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
                    }
                }
            }
            Rail(ui, o, Modifier.padding(start = start))
        }
        AnimatedVisibility(ui.message != null, Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp), enter = fadeIn(), exit = fadeOut()) {
            Slab { Say(ui.message.orEmpty(), style = Type.label, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) }
        }
    }
}

val RailWidth = 84.dp

@Composable
private fun Rail(ui: Ui, o: Orders, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxHeight().width(RailWidth)) { val names = maxHeight >= 385.dp; Column(
        Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Horizon.Void.copy(alpha = 0.8f), Color.Transparent))).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Place.entries.forEach { p ->
            val on = p == ui.place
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
                    val busy = p == Place.AI && !on && ui.live?.pilot?.let { it.phase == Phase.TRYING || it.phase == Phase.HOLDING || it.phase == Phase.GUARDING } == true
                    if (busy) Canvas(Modifier.align(Alignment.TopEnd).padding(3.dp).size(6.dp)) { drawCircle(if (ui.live?.pilot?.phase == Phase.GUARDING) Horizon.Red else Horizon.Electric) }
                    if (p == Place.SYSTEM && ui.allowed.missing > 0 && !on) Canvas(Modifier.align(Alignment.TopEnd).padding(4.dp).size(6.dp)) { drawCircle(Horizon.Electric) }
                }
                if (names) { Spacer(Modifier.height(1.dp)); Say(p.title, style = Type.small.copy(fontSize = 12.sp, lineHeight = 15.sp), color = if (on) Horizon.Ice else Horizon.Dim, lines = 1) }
            }
        }
    } }
}
