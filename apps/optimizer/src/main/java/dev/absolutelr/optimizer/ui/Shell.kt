package dev.absolutelr.optimizer.ui

import android.content.Context
import android.view.WindowInsets as Bars
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.util.lerp
import dev.absolutelr.capabilities.Handset
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.capabilities.PhoneGrants
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.HoleArt
import dev.absolutelr.design.space.HolePose
import dev.absolutelr.design.space.LocalStillness
import dev.absolutelr.design.space.Space
import dev.absolutelr.engine.Engine
import dev.absolutelr.engine.Route
import dev.absolutelr.engine.Setting
import dev.absolutelr.engine.phone.Doorman
import dev.absolutelr.optimizer.phone.Frames
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.pow

/** What any page can ask for. */
@Stable
class Desk(
    val engine: Engine,
    /** "Ajustes de Xiaomi", or whatever they are called here. */
    val settings: String,
    val open: (List<Route>) -> Unit,
    val ask: (Permit) -> Unit,
    val tones: (Setting<String>) -> Unit,
    val go: (Page, Rect?, String?) -> Unit,
    val back: () -> Unit,
    /** What is known of the phone, and what can be asked for. */
    val deck: Deck, val asks: Asks,
    /** Asks before something that is noticed or that cannot be undone. */
    val sure: (Sure) -> Unit,
    /** Who the permissions are asked to. */
    val grants: PhoneGrants?,
) {
    /** What LR did, or noticed, that is not a setting. */
    val notes get() = deck.notes
}

/** A question before doing something: what happens, in words, and what the button says. */
class Sure(val title: String, val text: String, val yes: String, val go: () -> Unit)

val LocalDesk = staticCompositionLocalOf<Desk> { error("sin mesa") }

/** Where the line of light is, from the top of the screen: under the bar with the title. The same on every page. */
@Stable
class Horizon(val status: Dp, /** What the bar of gestures takes. */ val foot: Dp) {
    val line = status + 56.dp
    /** The room of the hole at the start, and how far the page goes until it is a line: then the first row is where it is on any other page. */
    val hole = 268.dp
    val run = 238.dp
}
val LocalHorizon = staticCompositionLocalOf { Horizon(0.dp, 0.dp) }

/** Android says how big its bars are a moment after the first frame, and everything would jump down: until then, it is asked to the window. */
@Composable
private fun horizon(): Horizon {
    val c = LocalContext.current
    val d = LocalDensity.current
    val head = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding()
    val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val first = remember(LocalConfiguration.current.orientation) {
        try {
            val i = c.getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
            with(d) { i.getInsetsIgnoringVisibility(Bars.Type.statusBars() or Bars.Type.displayCutout()).top.toDp() to i.getInsetsIgnoringVisibility(Bars.Type.navigationBars()).bottom.toDp() }
        } catch (_: Exception) { 0.dp to 0.dp }
    }
    val known = head > 0.dp || foot > 0.dp
    val h = if (known) head else first.first
    val f = if (known) foot else first.second
    return remember(h, f) { Horizon(h, f) }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Shell(
    engine: Engine, doorman: Doorman?, grants: PhoneGrants?, handset: Handset, art: HoleArt?, deck: Deck, asks: Asks, frames: Frames?, asked: Pair<Page, String?>?,
    stage: Stage = run { val s = rememberCoroutineScope(); val still = LocalStillness.current; rememberSaveable(saver = Stage.saver(s, still)) { Stage(s, still) } },
    list: LazyListState = rememberLazyListState(), spin: Spin = remember { Spin() }, born: Boolean = false, onNotices: () -> Unit = {}, onAsked: () -> Unit = {},
) {
    val context = LocalContext.current
    var permit by remember { mutableStateOf<Permit?>(null) }
    var tone by remember { mutableStateOf<Setting<String>?>(null) }
    var sure by remember { mutableStateOf<Sure?>(null) }
    val desk = remember(engine, handset.settings) {
        Desk(engine, handset.settings, open = { r -> if (doorman?.open(context, r) == false) say(context, "Este teléfono no tiene esa pantalla.") }, ask = { permit = it }, tones = { tone = it }, go = stage::open, back = { stage.close() }, deck, asks, { sure = it }, grants)
    }
    val still = LocalStillness.current
    val horizon = horizon()
    val range = with(LocalDensity.current) { horizon.run.toPx() }
    val fall = remember(list, range) { derivedStateOf { if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / range).coerceIn(0f, 1f) } }

    LaunchedEffect(asked) { if (asked != null) { stage.open(asked.first, null, asked.second); onAsked() } }
    // something that was asked for came back saying that a permission is missing
    LaunchedEffect(deck) { deck.wanted.collect { if (it != null) { permit = it; deck.wanted.value = null } } }
    LaunchedEffect(stage.layers.size) { spin.kick(1.4f) }
    if (!still) LaunchedEffect(spin) { spin.run() }

    PredictiveBackHandler(enabled = stage.layers.any { !it.leaving }) { gesture ->
        val l = stage.top
        try {
            gesture.collect { e -> if (l != null && !still) l.depth.snapTo(1f - 0.34f * (1 - (1 - e.progress).pow(2))) }
            stage.close(l)
        } catch (c: CancellationException) { if (l != null) stage.stay(l); throw c }
    }

    CompositionLocalProvider(LocalDesk provides desk, LocalHorizon provides horizon) {
        Box(Modifier.fillMaxSize().background(Space.Abyss).semantics { testTagsAsResourceId = true }) {
            Under(stage, 0, horizon) { HomePage(list, handset, onMove = { spin.kick(it) }) }
            stage.layers.forEachIndexed { i, layer ->
                key(layer) {
                    Under(stage, i + 1, horizon) {
                        Over(layer) {
                            when (layer.page) {
                                Page.SCREEN, Page.SOUND -> PlacePage(layer)
                                Page.SETTINGS -> SettingsPage()
                                Page.OPTIMIZE -> OptimizePage()
                                Page.RAM -> RamPage()
                                Page.PROCESSES -> ProcessesPage()
                                Page.SERVICES -> ServicesPage()
                                Page.APP -> AppPage(layer.focus.orEmpty())
                                Page.CPU -> CpuPage()
                                Page.GPU -> GpuPage(frames)
                                Page.FLOW -> FlowPage(layer.focus, frames)
                                Page.BATTERY -> BatteryPage(layer.focus)
                                Page.STORAGE -> StoragePage()
                                Page.AUTO -> AutoPage()
                                Page.DIAGNOSIS -> DiagnosisPage()
                                Page.COMPARE -> ComparePage()
                                Page.ADVANCED -> AdvancedPage()
                                Page.HISTORY -> HistoryPage()
                                Page.PHONE -> PhonePage(handset, frames)
                                Page.SEARCH -> SearchPage(layer)
                            }
                        }
                    }
                }
            }
            HoleView(art, deck, spin, horizon, born) { maxOf(fall.value, stage.layers.firstOrNull()?.depth?.value ?: 0f).coerceIn(0f, 1f) }
            BusyStrip()
            PermitSheet(permit, onNotices) { permit = null }
            ToneSheet(tone) { tone = null }
            SureSheet(sure) { sure = null }
            OutcomeSheet()
        }
    }
}

private fun say(c: Context, t: String) = Toast.makeText(c, t, Toast.LENGTH_SHORT).show()

/** While another page opens over this one, this one goes away towards the horizon. Behind a page that is fully open, it is not even drawn. */
@Composable
private fun Under(stage: Stage, i: Int, horizon: Horizon, content: @Composable () -> Unit) {
    val over = stage.layers.getOrNull(i)
    val covered by remember(over) { derivedStateOf { over != null && over.depth.value >= 0.999f } }
    Box(
        Modifier.fillMaxSize()
            .then(if (over != null) Modifier.clearAndSetSemantics { } else Modifier.semantics { isTraversalGroup = true })
            .graphicsLayer {
                val d = over?.depth?.value ?: 0f
                if (covered) { alpha = 0f; return@graphicsLayer }
                val s = 1 - 0.10f * d
                scaleX = s; scaleY = s
                transformOrigin = TransformOrigin(0.5f, (horizon.line.toPx() / size.height).coerceIn(0f, 1f))
            },
    ) { content() }
}

/** The page itself: seen through an opening that grows from what was touched, while what is behind gets dark. */
@Composable
private fun Over(layer: Layer, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().pointerInput(Unit) { }) {
        Canvas(Modifier.fillMaxSize()) { val d = layer.depth.value; if (d < 0.999f) drawRect(Space.Void, alpha = (0.78f * d).coerceIn(0f, 1f)) }
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val d = layer.depth.value
                    if (d >= 0.999f) return@graphicsLayer
                    val from = layer.from ?: Rect(size.width * 0.12f, size.height * 0.30f, size.width * 0.88f, size.height * 0.52f)
                    shape = Opening(from, d.coerceIn(0f, 1f), 22.dp.toPx())
                    clip = true
                    alpha = smooth(0f, 0.10f, d)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .background(Space.Abyss),
        ) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val d = layer.depth.value
                    if (d >= 0.999f) return@graphicsLayer
                    val from = layer.from?.top ?: (size.height * 0.3f)
                    translationY = (from - 40.dp.toPx()) * (1 - d) * 0.55f
                    val s = 0.95f + 0.05f * d
                    scaleX = s; scaleY = s
                    alpha = smooth(0.08f, 0.55f, d)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
            ) { content() }
        }
    }
}

// ---------------------------------------------------------------- the hole

/**
 * The hole and the horizon are one thing, drawn over every page. At the start it is whole: the lit part of its ring is the memory that is available, and the
 * light of its disk, how much the processor is working. Going down, or into a page, the camera drops to the plane of the disk, the hole falls into it and what
 * is left is the line.
 */
@Composable
private fun HoleView(art: HoleArt?, deck: Deck, spin: Spin, horizon: Horizon, born: Boolean, fall: () -> Float) {
    val still = LocalStillness.current
    val v by deck.vital.collectAsStateWithLifecycle()
    val room = v?.memory?.takeIf { it.known }?.let { it.available.toFloat() / it.total }
    val lit = remember { Animatable(if (still || born) 1f else 0f) }
    LaunchedEffect(art) { if (art != null && lit.value < 1f) { spin.kick(3.2f); lit.animateTo(1f, tween(1100)) } }
    // each time that these move, the hole is drawn some tens of times: only when somebody could see the difference
    val level by animateFloatAsState(steady(room ?: 0f, 0.015f), tween(if (born) 0 else 900), label = "level")
    val energy by animateFloatAsState(steady(((v?.cpu?.total ?: 25f) / 100f).coerceIn(0f, 1f), 0.2f) * 0.8f, tween(if (born) 0 else 900), label = "energy")
    val pose = remember { HolePose() }

    // Fallen, it is a still picture: it is drawn once, on a layer of its own, and what moves under it does not make it be drawn again.
    Canvas(Modifier.fillMaxWidth().height(THREAD * 2).offset(y = horizon.line - THREAD).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.clearAndSetSemantics { }) {
        if (fall() < 1f) return@Canvas
        pose.x = size.width / 2; pose.y = size.height / 2; pose.unit = 0.8f; pose.rise = 0f; pose.roll = 0f; pose.turn = 0f
        pose.level = 1f; pose.energy = 0.3f; pose.lit = lit.value; pose.line = 1f; pose.density = density
        if (art != null) drawIntoCanvas { art.draw(it.nativeCanvas, size.width, 0f, size.height, pose) } else if (lit.value > 0f) plain(pose)
    }
    Canvas(Modifier.fillMaxWidth().height(horizon.line + horizon.hole).clearAndSetSemantics { }) {
        val c = fall()
        if (c >= 1f) return@Canvas
        val line = horizon.line.toPx()
        pose.x = size.width / 2
        pose.y = lerp(line + HOLE_AT.toPx(), line, smooth(0f, 1f, c))
        pose.unit = UNIT.toPx() * (1 - c).pow(1.15f) + 0.8f
        pose.rise = 0.17f * (1 - c)
        pose.roll = -0.10f * (1 - c)
        pose.turn = spin.turn
        pose.level = level; pose.energy = energy; pose.lit = lit.value
        pose.line = smooth(0.30f, 1f, c)
        pose.density = density
        val reach = lerp(size.height, THREAD.toPx(), smooth(0.7f, 1f, c))
        val top = (pose.y - reach).coerceAtLeast(0f); val bottom = (pose.y + reach).coerceAtMost(size.height)
        if (art != null) drawIntoCanvas { art.draw(it.nativeCanvas, size.width, top, bottom, pose) } else if (lit.value > 0f) plain(pose)
    }

    // what is available, in the only place where no light comes from
    Box(
        Modifier.fillMaxWidth().height(NUMBER).offset(y = horizon.line + HOLE_AT - NUMBER / 2)
            .graphicsLayer {
                val c = fall()
                alpha = lit.value * (1 - smooth(0f, 0.32f, c))
                val s = 1 - 0.5f * c
                scaleX = s; scaleY = s
                translationY = -HOLE_AT.toPx() * smooth(0f, 1f, c)
            },
        contentAlignment = Alignment.Center,
    ) {
        val m = v?.memory?.takeIf { it.known }
        if (m != null) Box(Modifier.semantics { contentDescription = "RAM: ${mem(m.available)} disponibles de ${mem(m.total)}" }, contentAlignment = Alignment.Center) {
            LrText(num(m.available / 1_048_576f), Modifier.offset(y = (-11).dp).clearAndSetSemantics { }, style = Lr.type.display.copy(fontSize = 38.sp, lineHeight = 40.sp), maxLines = 1)
            // below the disk, which crosses in front of the hole, there is another piece of dark
            LrText("GB libres", Modifier.offset(y = 43.dp).clearAndSetSemantics { }, style = Lr.type.caption.copy(fontSize = 12.sp), color = Space.Titanium, maxLines = 1)
        }
    }
}

/** Follows [now] in steps: it stays where it was until it is [by] away. */
@Composable
private fun steady(now: Float, by: Float): Float { val kept = remember { floatArrayOf(now) }; if (kotlin.math.abs(now - kept[0]) >= by) kept[0] = now; return kept[0] }

/** How far the light of the line gets, up and down. */
private val THREAD = 18.dp
private val HOLE_AT = 118.dp
private val NUMBER = 72.dp
private val UNIT = 21.5.dp

/** For the moment before the real one, and for a phone that cannot draw it. */
private fun DrawScope.plain(p: HolePose) {
    val r = p.unit * HoleArt.SHADOW; val o = Offset(p.x, p.y)
    if (p.line < 1f) {
        drawCircle(Space.Void, r, o)
        drawCircle(Brush.verticalGradient(listOf(Space.Ice, Space.Ultramarine), o.y - r, o.y + r), r, o, style = Stroke(1.5.dp.toPx()), alpha = 1 - p.line)
    }
    if (p.line > 0f) drawRect(Brush.horizontalGradient(listOf(Space.Abyss, Space.Beam, Space.Ice, Space.Beam, Space.Abyss)), Offset(0f, p.y), Size(size.width, 1.dp.toPx()), alpha = p.line)
}
