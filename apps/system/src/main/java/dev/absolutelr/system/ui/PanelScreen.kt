package dev.absolutelr.system.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.hole.HoleGlass
import dev.absolutelr.hole.HoleLook
import dev.absolutelr.hole.HoleStatus
import dev.absolutelr.hole.Pose
import dev.absolutelr.hole.Power
import dev.absolutelr.hole.Tier
import dev.absolutelr.system.App
import dev.absolutelr.system.R
import dev.absolutelr.system.data.Life
import dev.absolutelr.system.data.Look
import dev.absolutelr.system.data.Tile
import dev.absolutelr.system.panel.Flowing
import dev.absolutelr.system.panel.PanelActions
import dev.absolutelr.system.panel.Stage
import dev.absolutelr.system.phone.Door
import dev.absolutelr.system.phone.Face
import dev.absolutelr.system.phone.How
import dev.absolutelr.system.phone.Now
import dev.absolutelr.system.phone.Playing
import dev.absolutelr.system.phone.Stack
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

@Immutable data class Clock(val time: String, val date: String)

internal val Side = 20.dp
internal val Gap = 11.dp
internal val Round = 26.dp

/** The panel with the real phone behind it. [over]: above everything, and not inside the app. */
@Composable
fun LivePanel(app: App, actions: PanelActions, flow: Flowing, blurred: () -> Boolean, over: Boolean) {
    val look by app.prefs.look.collectAsState()
    val now by app.phone.now.collectAsState()
    val busy by app.phone.busy.collectAsState()
    val message by app.phone.message.collectAsState()
    val playing by app.media.now.collectAsState()
    val stacks by app.notices.all.collectAsState()
    val changed by app.phone.changed.collectAsState()
    val door by app.notices.door.collectAsState()
    var allowed by remember { mutableStateOf(app.notices.allowed()) }
    LifecycleStartEffect(app) { allowed = app.notices.allowed(); onStopOrDispose { } }
    SystemTheme(look.accent) {
        PanelScreen(now, playing, look, busy, message, rememberClock(), blurred(), rememberBars(), flow, actions, notices = if (over && look.notices && allowed) stacks else null, live = true, changed = changed, door = door)
    }
}

/** The bars of the system, asked to the screen: a window above them is not told that they are there. */
@Composable
private fun rememberBars(): PaddingValues {
    val context = LocalContext.current
    val density = LocalDensity.current
    val screen = LocalConfiguration.current
    return remember(screen, density) {
        val i = context.getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
        with(density) { PaddingValues(top = i.top.toDp(), bottom = i.bottom.toDp()) }
    }
}

@Composable
private fun rememberClock(): Clock {
    val context = LocalContext.current
    fun read(): Clock {
        val t = LocalDateTime.now()
        val es = Locale("es", "AR")
        val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "H:mm" else "h:mm"
        return Clock(t.format(DateTimeFormatter.ofPattern(pattern, es)), t.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", es)).replaceFirstChar { it.uppercase(es) })
    }
    var clock by remember { mutableStateOf(read()) }
    // only while the panel is seen
    LifecycleStartEffect(context) {
        clock = read()
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { clock = read() } }
        context.registerReceiver(r, IntentFilter().apply { addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED) }, Context.RECEIVER_NOT_EXPORTED)
        onStopOrDispose { context.unregisterReceiver(r) }
    }
    return clock
}

private fun soft(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

/**
 * A piece on its way: it comes out of the corner where the panel is born, unfolding, and each one moves by itself (panel/Motion.kt).
 * Only its layer changes: nothing is measured, composed or drawn again. [left]: the corner is the other one.
 */
internal fun Modifier.arrive(piece: Int, flow: Flowing, left: Boolean = false, drift: Float = 0f) = graphicsLayer {
    val p = flow.at(piece)
    val far = 1 - p
    val way = if (left) -1f else 1f
    alpha = soft(p * 1.12f - 0.06f)
    translationX = far * way * (8 + 2.4f * piece).dp.toPx() + drift * (if (left) flow.side() - 1f else flow.side()) * 30.dp.toPx()
    translationY = -far * (38 + 8 * piece).dp.toPx()
    val s = 0.91f + 0.09f * p
    scaleX = s; scaleY = s
    rotationX = far.coerceIn(-0.2f, 1f) * 10f
    cameraDistance = 16f
    transformOrigin = TransformOrigin(if (left) 0.14f else 0.86f, 0f)
    // the letters do not overlap with anything that matters: fading them one by one saves a drawing of the whole piece aside
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/** Which place in the parade: by how far it is from the corner. [column] counts from the right. */
private fun turn(row: Int, column: Int) = (row * 1.75f + column * 0.72f).roundToInt().coerceAtMost(Stage.PIECES - 1)

@Composable
fun PanelScreen(
    now: Now, playing: Playing?, look: Look, busy: Set<String>, message: String?, clock: Clock, blurred: Boolean, bars: PaddingValues, flow: Flowing, actions: PanelActions, modifier: Modifier = Modifier,
    /** Null: the panel has only one page. */
    notices: List<Stack>? = null, live: Boolean = false, changed: Int = 0, door: Door = Door.OPEN,
) {
    val accent = Color(look.accent.argb)
    val solid = if (blurred) look.solid else (look.solid + 0.16f).coerceAtMost(1f)
    // when nothing blurs what is behind, letters would mix with letters: the veil closes more
    val veil = if (blurred) look.veil else 0.55f * look.veil + 0.45f
    val pull = remember(actions, flow) {
        object : NestedScrollConnection {
            /** The finger has the whole panel, and it has to be let go when it lifts. */
            private var mine = false
            override fun onPreScroll(available: Offset, source: NestedScrollSource) = if (flow.lead() < 1f && source == NestedScrollSource.UserInput) { mine = true; Offset(0f, actions.drag(available.y)) } else Offset.Zero
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = if (available.y < 0f && source == NestedScrollSource.UserInput) { mine = true; Offset(0f, actions.drag(available.y)) } else Offset.Zero
            override suspend fun onPreFling(available: Velocity): Velocity { if (!mine) return Velocity.Zero; mine = false; val whole = flow.lead() < 1f; actions.release(available.y); return if (whole) available else Velocity.Zero }
        }
    }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().backdrop(flow, veil).pointerInput(actions) { detectTapGestures { actions.close() } })
        if (look.hole > 0.01f) Hole(look, now, flow, live && look.life != Life.STILL, changed)
        val scroll = rememberScrollState()
        val list = rememberLazyListState()
        // the pages go under the heading, so that nothing cuts what comes from above; the first guess is right with the usual size of letter
        val density = LocalDensity.current
        val small = Lr.type.body.lineHeight
        var head by remember { mutableStateOf(with(density) { 20.dp + 60.sp.toDp() + small.toDp() }) }
        BoxWithConstraints(Modifier.fillMaxSize().padding(bars).then(if (notices != null) Modifier.pages(flow, actions) else Modifier)) {
            Controls(now, playing, look, busy, solid, accent, flow, actions, pull, scroll, head + Gap, maxHeight)
            if (notices != null) NoticesPage(notices, list, head + Gap, solid, accent, flow, actions, pull, door)
            Header(
                clock, now, notices != null, flow,
                Modifier.padding(horizontal = Side).onSizeChanged { head = with(density) { it.height.toDp() } }.graphicsLayer {
                    // it goes up with whichever page is seen
                    val a = scroll.value.toFloat()
                    val b = if (notices == null) 0f else if (list.firstVisibleItemIndex > 0) size.height * 2 else list.firstVisibleItemScrollOffset.toFloat()
                    translationY = -(a + (b - a) * flow.side().coerceIn(0f, 1f))
                }.arrive(0, flow),
            )
        }
        AnimatedVisibility(message != null, Modifier.align(Alignment.BottomCenter).padding(bars).padding(horizontal = Side, vertical = 18.dp), fadeIn() + slideInVertically { it / 2 }, fadeOut() + slideOutVertically { it / 3 }) {
            val last = remember { mutableStateOf("") }
            if (message != null) last.value = message
            Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Space.Abyss).glass(20.dp, 1f, accent).padding(horizontal = 18.dp, vertical = 14.dp)) { LrText(last.value, style = Lr.type.label.copy(lineHeight = 18.sp), textAlign = TextAlign.Center) }
        }
    }
}

/** From one page to the other with the finger, and with its speed. */
private fun Modifier.pages(flow: Flowing, actions: PanelActions) = pointerInput(actions, flow) {
    val speed = VelocityTracker()
    fun end(v: Float) = actions.turn(if (abs(v) > 500.dp.toPx()) v > 0 else flow.side() > 0.5f, v / size.width)
    detectHorizontalDragGestures(onDragStart = { speed.resetTracking() }, onDragEnd = { end(speed.calculateVelocity().x) }, onDragCancel = { end(0f) }) { c, dx ->
        speed.addPointerInputChange(c)
        c.consume()
        actions.slide(dx, size.width.toFloat())
    }
}

/** One of the two pages. The one that is not there is not drawn, and the finger does not find it. */
internal fun Modifier.page(flow: Flowing, left: Boolean) = graphicsLayer {
    val away = if (left) flow.side() - 1f else flow.side()
    translationX = away * size.width
    alpha = if (abs(away) >= 0.999f) 0f else 1f - 0.55f * abs(away).coerceAtMost(1f)
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

@Composable
private fun Controls(
    now: Now, playing: Playing?, look: Look, busy: Set<String>, solid: Float, accent: Color, flow: Flowing, actions: PanelActions, pull: NestedScrollConnection, scroll: ScrollState, head: Dp, room: Dp,
) {
    // a button for something this phone does not have is not shown
    val rows = look.tiles.filter { it in now.tiles || now.tiles.isEmpty() }.chunked(4)
    // when it does not fit by a little, everything gives up a little; by a lot, it scrolls
    val tall = if (look.labels) 80f else 70f
    val over = head.value + 78f + 176f + rows.size * tall + 46f + (rows.size + 3) * Gap.value - room.value
    val give = if (over <= 0f) 0f else if (over <= 30f + rows.size * 7f) over else 30f + rows.size * 7f
    val row = 176f - minOf(30f, give * 0.6f).coerceAtLeast(give - rows.size * 7f)
    val each = if (rows.isEmpty()) tall else tall - (give - (176f - row)) / rows.size
    Column(
        Modifier.fillMaxSize().page(flow, left = false).nestedScroll(pull).verticalScroll(scroll).pointerInput(actions) { detectTapGestures { actions.close() } }.padding(start = Side, end = Side, top = head),
        verticalArrangement = Arrangement.spacedBy(Gap),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
            NetCard(Glyphs.Wifi, "Wi‑Fi", now.wifi, "wifi" in busy, solid, accent, actions::wifi, actions::wifiHold, Modifier.weight(1f).arrive(turn(1, 2), flow, drift = 0.4f))
            NetCard(Glyphs.Data, "Datos móviles", now.data, "data" in busy, solid, accent, actions::data, actions::dataHold, Modifier.weight(1f).arrive(turn(1, 0), flow, drift = 0.8f))
        }
        Row(Modifier.height(row.dp), horizontalArrangement = Arrangement.spacedBy(Gap)) {
            Player(playing, solid, accent, actions, Modifier.weight(2f).fillMaxHeight().arrive(turn(2, 2), flow, drift = 0.5f))
            Lift(
                "Brillo", Glyphs.Sun, now.brightness, solid, accent, look.haptics, actions::brightness, actions::displayHold, Modifier.weight(1f).fillMaxHeight().arrive(turn(2, 1), flow, drift = 0.8f), enabled = now.canBrightness,
                corner = { AutoMark(now.auto, actions::auto) },
            )
            Lift("Volumen", if (now.volume == 0f) Glyphs.Mute else Glyphs.Volume, now.volume, solid, accent, look.haptics, actions::volume, actions::soundHold, Modifier.weight(1f).fillMaxHeight().arrive(turn(2, 0), flow, drift = 1.1f))
        }
        rows.forEachIndexed { i, four ->
            Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
                four.forEachIndexed { j, t -> key(t) { Button(t, now.tiles[t] ?: Face(), t.id in busy, look.labels, solid, accent, { actions.tile(t) }, { actions.tileHold(t) }, Modifier.weight(1f).height(each.dp).arrive(turn(3 + i, 3 - j), flow, drift = 0.5f + 0.25f * j)) } }
                repeat(4 - four.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Foot(listOf(Triple(LrIcons.Sliders, "Personalizar", actions::customize), Triple(Glyphs.Original, "Panel original", actions::original), Triple(Glyphs.Gear, "Ajustes", actions::settings)), solid, accent, flow, left = false)
    }
}

/** What closes over the phone, and the ring of light that leaves the corner as the panel opens. */
private fun Modifier.backdrop(flow: Flowing, veil: Float) = drawWithCache {
    val far = hypot(size.width, size.height)
    val ring = Brush.radialGradient(0f to Color.Transparent, 0.60f to Color.Transparent, 0.80f to Space.Ultramarine.copy(alpha = 0.20f), 0.93f to Space.Sky.copy(alpha = 0.17f), 1f to Color.Transparent, center = Offset.Zero, radius = far / 2)
    onDrawBehind {
        drawRect(Space.Void, alpha = (flow.lead() * veil).coerceIn(0f, 1f))
        val w = flow.wave()
        if (w >= 0f) {
            val out = 1 - (1 - w) * (1 - w)
            translate(if (flow.side() > 0.5f) 0f else size.width, 0f) { scale(0.1f + 2f * out, Offset.Zero) { drawCircle(ring, far / 2, Offset.Zero, alpha = (1 - w) * (w * 6f).coerceAtMost(1f)) } }
        }
    }
}

/** Only the light of the picture: how bright each point is becomes how much it covers, and what is dark lets the phone through. */
private val OnlyLight = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(0.74f, 0f, 0f, 0f, 0f, 0f, 0.86f, 0f, 0f, 0f, 0f, 0f, 1.1f, 0f, 0f, 0.2f, 0.5f, 1.15f, 0f, -8f)))

/** Where the hole is in the picture of the house (drawable/hole_still), so that the live one starts exactly there. */
private val Beside = Pose(cx = 1f, cy = 0.525f, shadow = 0.200f, roll = 1.0f, elev = 0.13f, outer = 9.5f, gain = 0.58f, left = 0.40f, right = 0.22f, reach = 0.70f)

/**
 * The hole of the house. The picture comes in with the panel, at no cost; the live one (core/hole: light really bent around it,
 * matter that turns) takes its place without being noticed as soon as it has something to show. With the panel closed there is
 * nothing: neither thread, nor surface.
 */
@Composable
private fun Hole(look: Look, now: Now, flow: Flowing, live: Boolean, changed: Int) {
    val picture = painterResource(R.drawable.hole_still)
    var ready by remember { mutableStateOf(false) }
    var broken by remember { mutableStateOf(false) }
    // the service lives for days: a stumble of the graphics is not a reason for a still picture until the phone is restarted
    var stumbles by remember { mutableIntStateOf(0) }
    LifecycleStartEffect(Unit) { if (broken && stumbles < 4) broken = false; onStopOrDispose { } }
    val alive by animateFloatAsState(if (live && ready) 1f else 0f, tween(if (ready) 650 else 0), label = "alive")
    val lean = if (live && look.tilt) rememberLean() else null
    val collapse = remember { Collapse() }
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            // closing, it stays where it was and falls into itself, instead of fading on its way to the corner
            val p = flow.stay().coerceIn(0f, 1f)
            val fall = flow.fall()
            renderEffect = if (fall > 0f && size.minDimension > 0f) collapse.at(fall, size, Beside.cx, Beside.cy, Beside.shadow) else null
            alpha = if (fall >= 1f) 0f else 1f
            scaleX = 1.125f - 0.08f * p; scaleY = scaleX
            transformOrigin = TransformOrigin(0.5f, 0.42f)
            translationX = (lean?.value?.x ?: 0f) * 7.dp.toPx() + flow.side() * 34.dp.toPx() + (1 - p) * 40.dp.toPx()
            translationY = -(1 - p) * 90.dp.toPx() + (lean?.value?.y ?: 0f) * 7.dp.toPx()
        },
    ) {
        Box(Modifier.fillMaxSize().drawWithCache {
            val s = maxOf(size.width / picture.intrinsicSize.width, size.height / picture.intrinsicSize.height)
            val d = Size(picture.intrinsicSize.width * s, picture.intrinsicSize.height * s)
            onDrawBehind { val a = (flow.stay() * look.hole * (1 - alive)).coerceIn(0f, 1f); if (a > 0f) translate(left = size.width - d.width) { with(picture) { draw(d, a, OnlyLight) } } }
        })
        if (live && !broken) {
            val fast = now.tiles[Tile.PERFORMANCE]?.on == true
            val saving = now.tiles[Tile.SAVER]?.on == true
            // after a while without touching anything, half the frames: it is an ambient, and nobody is looking at how it turns
            var idle by remember { mutableStateOf(false) }
            var visits by remember { mutableIntStateOf(0) }
            LaunchedEffect(visits, busyKey(now)) { idle = false; delay(9000); idle = true }
            val dress = HoleLook(
                intensity = look.hole, pace = if (fast) 1.9f else if (saving) 0.75f else 1.25f, power = if (look.life == Life.ALIVE) Power.SMOOTH else Power.BALANCED,
                alive = if (look.life == Life.ALIVE) 1f else 0.6f, limit = if (idle || saving) 30 else 0, floor = Tier.MEDIUM,
            )
            var view by remember { mutableStateOf<HoleGlass?>(null) }
            AndroidView({ HoleGlass(it, Beside, dress, { ready = true; stumbles = 0 }, { broken = true; stumbles++; HoleReport.stumbles++ }).also { v -> view = v } }, Modifier.fillMaxSize().graphicsLayer { alpha = (flow.stay() * alive).coerceIn(0f, 1f) }, onRelease = { it.release() }) { it.dress(dress) }
            view?.let { v -> LifecycleStartEffect(v) { visits++; v.show(true); v.pulse(0.2f); onStopOrDispose { v.show(false); ready = false; HoleReport.last = v.measured ?: HoleReport.last } } }
            LaunchedEffect(view, flow) { val v = view ?: return@LaunchedEffect; snapshotFlow { flow.lead().let { it > 0f && it < 1f } || flow.side().let { it > 0f && it < 1f } }.collect { v.ease(it) } }
            // open and at rest, it has to be turning: if in a second and a half nothing new was drawn, it starts again from nothing, once each time
            LaunchedEffect(view, visits) {
                val v = view ?: return@LaunchedEffect
                delay(2000)
                val n = v.frames
                delay(1500)
                if (v.frames == n && flow.lead() == 1f && v.isAttachedToWindow) { HoleReport.stumbles++; v.restart() }
            }
            // a mode of the phone changed for real: it is felt here too
            var seen by remember { mutableIntStateOf(changed) }
            LaunchedEffect(changed) { if (changed != seen) { seen = changed; view?.pulse(if (fast) 0.9f else 0.45f) } }
        }
    }
}

/** What the hole did the last time that the panel was open, for the report. */
object HoleReport { @Volatile var last: HoleStatus? = null; /** Times that it stopped and had to start again. */ @Volatile var stumbles = 0 }

private fun busyKey(n: Now) = n.tiles.values.count { it.on } * 31 + (n.volume * 40).toInt() + (n.brightness * 40).toInt()

/** How the phone leans, from -1 to 1 on each axis, forgetting little by little how it is held: at rest it is always 0. */
@Composable
private fun rememberLean(): State<Offset> {
    val context = LocalContext.current
    val lean = remember { mutableStateOf(Offset.Zero) }
    LifecycleStartEffect(context) {
        val sensors = context.getSystemService(SensorManager::class.java)
        val gravity = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY)
        var x0 = Float.NaN; var y0 = 0f
        val ear = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val x = e.values[0]; val y = e.values[1]
                if (x0.isNaN()) { x0 = x; y0 = y }
                x0 += (x - x0) * 0.012f; y0 += (y - y0) * 0.012f
                val to = Offset(((x - x0) / 3.2f).coerceIn(-1f, 1f), ((y0 - y) / 3.2f).coerceIn(-1f, 1f))
                val next = lean.value + (to - lean.value) * 0.16f
                if ((next - lean.value).getDistance() > 0.002f) lean.value = next
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        }
        if (gravity != null) sensors.registerListener(ear, gravity, SensorManager.SENSOR_DELAY_GAME)
        onStopOrDispose { sensors.unregisterListener(ear); lean.value = Offset.Zero }
    }
    return lean
}

@Composable
private fun Header(clock: Clock, now: Now, two: Boolean, flow: Flowing, modifier: Modifier) {
    // with two pages, two marks: the light goes from one to the other with them
    val marks = if (!two) Modifier else Modifier.drawBehind {
        val w = 20.dp.toPx(); val h = 3.dp.toPx(); val gap = 6.dp.toPx()
        val x = size.width - 28.dp.toPx() - w - gap / 2; val y = size.height + 3.dp.toPx() // under the battery: the date can be long
        val at = 1 - flow.side().coerceIn(0f, 1f)
        for (i in 0..1) drawRoundRect(Space.Titanium, Offset(x + i * (w + gap), y), Size(w, h), CornerRadius(h / 2), alpha = 0.28f)
        drawRoundRect(Space.Ice, Offset(x + at * (w + gap), y), Size(w, h), CornerRadius(h / 2))
    }
    Row(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 6.dp).then(marks), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            LrText(clock.time, style = Lr.type.display.copy(fontFeatureSettings = "tnum"), maxLines = 1)
            LrText(clock.date, style = Lr.type.body, color = Lr.colors.textSecondary, maxLines = 1)
        }
        if (now.battery >= 0) Charge(now.battery, now.charging)
    }
}

@Composable
private fun Charge(level: Int, charging: Boolean) {
    val c = Lr.colors
    val tone = if (charging) c.positive else if (level <= 15) c.warning else Space.Sky
    Box(Modifier.padding(bottom = 4.dp).size(56.dp).semantics { contentDescription = "Batería $level por ciento" + if (charging) ", cargando" else "" }, contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().drawBehind {
            val w = 3.dp.toPx()
            val o = Offset(w / 2, w / 2)
            val s = Size(size.width - w, size.height - w)
            drawCircle(Space.Void.copy(alpha = 0.55f))
            drawArc(Space.Line, 0f, 360f, false, o, s, style = Stroke(w))
            drawArc(tone, -90f, 3.6f * level.coerceIn(0, 100), false, o, s, style = Stroke(w, cap = StrokeCap.Round))
        })
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LrText("$level", style = Lr.type.headline.copy(fontFeatureSettings = "tnum", lineHeight = 19.sp), maxLines = 1)
            if (charging) LrIcon(LrIcons.Bolt, tint = tone, size = 12.dp) else LrText("%", style = Lr.type.caption.copy(fontSize = 10.sp, lineHeight = 11.sp), color = c.textTertiary)
        }
    }
}

/** What touching will do, said before touching: nothing if it is done right here, an arrow if it opens Android, a dot if it lacks a permission. */
@Composable
internal fun Mark(how: How, on: Boolean, modifier: Modifier = Modifier) = when (how) {
    How.DIRECT -> Unit
    How.OPENS -> LrIcon(LrIcons.ChevronRight, modifier, tint = if (on) Space.Ice.copy(alpha = 0.75f) else Space.Dim, size = 13.dp)
    How.ASKS -> Box(modifier.padding(3.dp).size(6.dp).clip(CircleShape).background(Space.Amber))
}

private fun How.spoken() = when (this) { How.DIRECT -> ""; How.OPENS -> ", abre la pantalla de Android"; How.ASKS -> ", falta un permiso" }

@Composable
private fun NetCard(icon: ImageVector, title: String, face: Face, busy: Boolean, solid: Float, accent: Color, tap: () -> Unit, hold: () -> Unit, modifier: Modifier) {
    val k by lit(face.on)
    val o by waiting(busy)
    Row(
        modifier.height(78.dp)
            .semantics(mergeDescendants = true) { stateDescription = face.detail + face.how.spoken() }
            .lrPressable(role = Role.Button, onLongClick = hold, onClick = tap)
            .glass(Round, solid, accent, { o }) { k }.padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LrIcon(icon, Modifier.pop { k }, tint = if (face.on) Space.Ice else Space.Titanium, size = 27.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            LrText(title, style = Lr.type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1)
            LrText(if (busy) "Cambiando…" else face.detail, style = Lr.type.caption, color = if (face.on) Space.Ice.copy(alpha = 0.82f) else Space.Dim, maxLines = 1)
        }
        Mark(face.how, face.on)
    }
}

@Composable
private fun Button(t: Tile, face: Face, busy: Boolean, label: Boolean, solid: Float, accent: Color, tap: () -> Unit, hold: () -> Unit, modifier: Modifier) {
    val k by lit(face.on)
    val o by waiting(busy)
    val name = if (t == Tile.SOUND && face.detail.isNotEmpty()) face.detail else if (t == Tile.SAVER && face.detail == "Ahorro extremo") "Extremo" else t.title
    Box(
        modifier
            .semantics(mergeDescendants = true) { contentDescription = t.title; stateDescription = face.detail + face.how.spoken() }
            .lrPressable(role = Role.Button, onLongClick = hold, onClick = tap)
            .glass(Round, solid, accent, { o }) { k },
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            LrIcon(Glyphs.of(t, face.detail), Modifier.pop { k }, tint = if (face.on) Space.Ice else Space.Titanium, size = 25.dp)
            if (label) {
                Spacer(Modifier.height(6.dp))
                LrText(name, style = Lr.type.caption.copy(fontSize = 11.5.sp, lineHeight = 14.sp), color = if (face.on) Space.Ice else Space.Titanium, maxLines = 1, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
        Mark(face.how, face.on, Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp))
    }
}

@Composable
private fun AutoMark(on: Boolean, tap: () -> Unit) {
    val k by lit(on)
    Box(
        Modifier.padding(top = 9.dp).semantics { contentDescription = "Brillo automático"; stateDescription = if (on) "Activado" else "Desactivado" }.lrPressable(role = Role.Switch, onClick = tap).padding(3.dp)
            .drawBehind { drawRoundRect(lerp(Space.Void.copy(alpha = 0.35f), Space.Ice, k), cornerRadius = CornerRadius(size.height / 2)) }.padding(horizontal = 10.dp, vertical = 4.dp),
    ) { LrText("Auto", style = Lr.type.caption.copy(fontSize = 11.sp, lineHeight = 13.sp), color = lerp(Space.Titanium, Space.Void, k)) }
}

/**
 * Brightness and volume: a well of light. The finger moves the level from where it is, without jumping to where it touches, and
 * the top of the light curves like the edge of the hole.
 */
@Composable
private fun Lift(
    name: String, icon: ImageVector, value: Float, solid: Float, accent: Color, haptics: Boolean, onChange: (Float) -> Unit, onHold: () -> Unit, modifier: Modifier,
    enabled: Boolean = true, corner: (@Composable () -> Unit)? = null,
) {
    var held by remember { mutableStateOf(false) }
    var level by remember { mutableFloatStateOf(value) }
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val hold by rememberUpdatedState(onHold)
    val hand = LocalHapticFeedback.current
    val shown = { if (held) level else current }
    Box(
        modifier
            .pointerInput(enabled) { detectTapGestures(onLongPress = { hold() }, onTap = { if (!enabled) hold() }) }
            .pointerInput(enabled, haptics) {
                if (!enabled) return@pointerInput
                detectVerticalDragGestures(onDragStart = { level = current; held = true }, onDragEnd = { held = false }, onDragCancel = { held = false }) { ch, dy ->
                    ch.consume()
                    val before = level
                    level = (level - dy / (size.height * 0.92f)).coerceIn(0f, 1f)
                    if (haptics && level != before && (level == 0f || level == 1f)) hand.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    change(level)
                }
            }
            .semantics { contentDescription = name; progressBarRangeInfo = ProgressBarRangeInfo(current, 0f..1f); setProgress { change(it.coerceIn(0f, 1f)); true } }
            .glass(Round, solid, accent)
            .drawWithCache {
                val shape = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(Round.toPx()))) }
                val water = Path()
                val bend = 7.dp.toPx()
                val glow = Brush.horizontalGradient(listOf(Space.Sky.copy(alpha = 0.1f), Space.Ice, Space.Sky.copy(alpha = 0.1f)))
                onDrawBehind {
                    val v = shown()
                    if (v <= 0.002f) return@onDrawBehind
                    val y = size.height * (1 - v)
                    // flat when it is full or empty: the curve has nowhere to go
                    val b = bend * (minOf(v, 1 - v) * 12f).coerceIn(0f, 1f)
                    water.rewind()
                    water.moveTo(0f, y + b); water.quadraticTo(size.width / 2, y - b, size.width, y + b); water.lineTo(size.width, size.height); water.lineTo(0f, size.height); water.close()
                    clipPath(shape) {
                        drawPath(water, Brush.verticalGradient(listOf(lerp(accent, Space.Sky, 0.42f), accent, lerp(accent, Space.Void, 0.45f)), y, size.height), alpha = if (enabled) 0.96f else 0.4f)
                        if (v < 0.995f) {
                            water.rewind(); water.moveTo(0f, y + b); water.quadraticTo(size.width / 2, y - b, size.width, y + b)
                            drawPath(water, glow, style = Stroke(1.6.dp.toPx()))
                        }
                    }
                }
            },
    ) {
        if (corner != null) Box(Modifier.align(Alignment.TopCenter)) { corner() }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)) {
            LrIcon(icon, tint = Space.Ice, size = 26.dp)
            if (!enabled) Mark(How.ASKS, false, Modifier.align(Alignment.TopEnd))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Player(p: Playing?, solid: Float, accent: Color, actions: PanelActions, modifier: Modifier) {
    Column(
        modifier.lrPressable(role = Role.Button, onClick = actions::openPlayer).glass(Round, solid, accent).padding(start = 16.dp, end = 16.dp, top = 15.dp, bottom = 9.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Space.Void.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                val art = p?.art
                if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else LrIcon(LrIcons.Hole, tint = Space.Sky.copy(alpha = 0.8f), size = 28.dp)
            }
            Spacer(Modifier.width(12.dp))
            LrText(p?.app?.ifEmpty { "Reproductor" } ?: "Reproductor", style = Lr.type.caption, color = Lr.colors.textTertiary, maxLines = 1)
        }
        Column {
            LrText(p?.title ?: "Nada sonando", style = Lr.type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, modifier = if (p?.on == true) Modifier.basicMarquee(iterations = 2) else Modifier)
            LrText(p?.artist?.ifEmpty { " " } ?: "Controla la última app", style = Lr.type.caption, color = Lr.colors.textSecondary, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Key(Glyphs.Previous, "Anterior", 21.dp, actions::previous)
            Key(if (p?.on == true) LrIcons.Pause else LrIcons.Play, if (p?.on == true) "Pausar" else "Reproducir", 28.dp, actions::play)
            Key(Glyphs.Next, "Siguiente", 21.dp, actions::next)
        }
    }
}

@Composable
private fun Key(icon: ImageVector, name: String, size: Dp, tap: () -> Unit) =
    Box(Modifier.size(44.dp).semantics { contentDescription = name }.lrPressable(role = Role.Button, onClick = tap), contentAlignment = Alignment.Center) { LrIcon(icon, tint = Space.Ice, size = size) }

/** The icon answers when its button changes: it grows a little on the way, and nothing once it is there. */
private fun Modifier.pop(k: () -> Float) = graphicsLayer { val s = 1f + 0.16f * sin(PI.toFloat() * k().coerceIn(0f, 1f)); scaleX = s; scaleY = s }

@Composable
internal fun Foot(all: List<Triple<ImageVector, String, () -> Unit>>, solid: Float, accent: Color, flow: Flowing, left: Boolean, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        all.forEachIndexed { i, (icon, name, tap) ->
            Row(
                Modifier.weight(1f).height(46.dp).arrive(Stage.PIECES - 1 - (if (left) 2 - i else i), flow, left, 0.6f).lrPressable(role = Role.Button, onClick = { tap() }).glass(23.dp, solid * 0.85f, accent).padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                LrIcon(icon, tint = Space.Titanium, size = 16.dp)
                Spacer(Modifier.width(6.dp))
                LrText(name, style = Lr.type.caption, color = Space.Titanium, maxLines = 1)
            }
        }
    }
}
