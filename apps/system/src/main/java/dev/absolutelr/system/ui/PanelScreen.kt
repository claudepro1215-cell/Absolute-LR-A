package dev.absolutelr.system.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.system.App
import dev.absolutelr.system.R
import dev.absolutelr.system.data.Look
import dev.absolutelr.system.data.Tile
import dev.absolutelr.system.panel.PanelActions
import dev.absolutelr.system.phone.Face
import dev.absolutelr.system.phone.How
import dev.absolutelr.system.phone.Now
import dev.absolutelr.system.phone.Playing
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Immutable data class Clock(val time: String, val date: String)

private val Side = 20.dp
private val Gap = 11.dp
private val Round = 26.dp

/** The panel with the real phone behind it. */
@Composable
fun LivePanel(app: App, actions: PanelActions, progress: () -> Float, blurred: () -> Boolean) {
    val look by app.prefs.look.collectAsState()
    val now by app.phone.now.collectAsState()
    val busy by app.phone.busy.collectAsState()
    val message by app.phone.message.collectAsState()
    val playing by app.media.now.collectAsState()
    SystemTheme(look.accent) { PanelScreen(now, playing, look, busy, message, rememberClock(), blurred(), rememberBars(), progress, actions) }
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

/** Each piece arrives a little after the one before, coming from where the finger pulls. Only the layer changes: nothing is measured or composed again. */
private fun Modifier.arrive(order: Int, progress: () -> Float) = graphicsLayer {
    val lag = 0.055f * order
    val t = ((progress() - lag) / (1f - lag)).coerceIn(0f, 1.1f)
    val p = if (t < 1f) t * t * (3 - 2 * t) else t
    alpha = p.coerceIn(0f, 1f)
    translationY = -(1 - p) * (34 + 9 * order).dp.toPx()
    scaleX = 0.93f + 0.07f * p; scaleY = scaleX
    transformOrigin = TransformOrigin(0.86f, 0f)
}

@Composable
fun PanelScreen(
    now: Now, playing: Playing?, look: Look, busy: Set<String>, message: String?, clock: Clock, blurred: Boolean, bars: PaddingValues, progress: () -> Float, actions: PanelActions, modifier: Modifier = Modifier,
) {
    val accent = Color(look.accent.argb)
    val solid = if (blurred) look.solid else (look.solid + 0.16f).coerceAtMost(1f)
    // when nothing blurs what is behind, letters would mix with letters: the veil closes more
    val veil = if (blurred) look.veil else 0.55f * look.veil + 0.45f
    val pull = remember(actions) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource) = if (progress() < 1f) Offset(0f, actions.drag(available.y)) else Offset.Zero
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = if (available.y < 0f && source == NestedScrollSource.UserInput) Offset(0f, actions.drag(available.y)) else Offset.Zero
            override suspend fun onPreFling(available: Velocity): Velocity { if (progress() >= 1f) return Velocity.Zero; actions.release(available.y); return available }
        }
    }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Space.Void, alpha = (progress() * veil).coerceIn(0f, 1f)) }.pointerInput(actions) { detectTapGestures { actions.close() } })
        if (look.hole > 0.01f) Hole(look.hole, progress)
        Column(
            Modifier.fillMaxSize().padding(bars).nestedScroll(pull).verticalScroll(rememberScrollState())
                .pointerInput(actions) { detectTapGestures { actions.close() } }.padding(horizontal = Side),
            verticalArrangement = Arrangement.spacedBy(Gap),
        ) {
            Header(clock, now, Modifier.arrive(0, progress))
            Row(Modifier.arrive(1, progress), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                NetCard(Glyphs.Wifi, "Wi‑Fi", now.wifi, "wifi" in busy, solid, accent, actions::wifi, actions::wifiHold)
                NetCard(Glyphs.Data, "Datos móviles", now.data, "data" in busy, solid, accent, actions::data, actions::dataHold)
            }
            Row(Modifier.height(176.dp).arrive(2, progress), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                Player(playing, solid, accent, actions, Modifier.weight(2f).fillMaxHeight())
                Lift(
                    "Brillo", Glyphs.Sun, now.brightness, solid, accent, look.haptics, actions::brightness, actions::displayHold, Modifier.weight(1f).fillMaxHeight(), enabled = now.canBrightness,
                    corner = { AutoMark(now.auto, actions::auto) },
                )
                Lift("Volumen", if (now.volume == 0f) Glyphs.Mute else Glyphs.Volume, now.volume, solid, accent, look.haptics, actions::volume, actions::soundHold, Modifier.weight(1f).fillMaxHeight())
            }
            // a button for something this phone does not have is not shown
            look.tiles.filter { it in now.tiles || now.tiles.isEmpty() }.chunked(4).forEachIndexed { i, row ->
                Row(Modifier.arrive(3 + i, progress), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    row.forEach { t -> Button(t, now.tiles[t] ?: Face(), t.id in busy, look.labels, solid, accent, { actions.tile(t) }, { actions.tileHold(t) }) }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Foot(solid, accent, actions, Modifier.arrive(6, progress))
            Spacer(Modifier.height(4.dp))
        }
        AnimatedVisibility(message != null, Modifier.align(Alignment.BottomCenter).padding(bars).padding(horizontal = Side, vertical = 18.dp), fadeIn(), fadeOut()) {
            val last = remember { mutableStateOf("") }
            if (message != null) last.value = message
            Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Space.Abyss).glass(20.dp, 1f, accent).padding(horizontal = 18.dp, vertical = 14.dp)) { LrText(last.value, style = Lr.type.label.copy(lineHeight = 18.sp), textAlign = TextAlign.Center) }
        }
    }
}

/** Only the light of the picture: how bright each point is becomes how much it covers, and what is dark lets the phone through. */
private val OnlyLight = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(0.74f, 0f, 0f, 0f, 0f, 0f, 0.86f, 0f, 0f, 0f, 0f, 0f, 1.1f, 0f, 0f, 0.2f, 0.5f, 1.15f, 0f, -8f)))

/** The hole of the house, still: it comes in with the panel and then costs nothing. */
@Composable
private fun Hole(light: Float, progress: () -> Float) {
    val picture = painterResource(R.drawable.hole_still)
    Box(
        Modifier.fillMaxSize().graphicsLayer { val p = progress().coerceIn(0f, 1f); translationY = -(1 - p) * 90.dp.toPx(); scaleX = 1.12f - 0.08f * p; scaleY = scaleX; transformOrigin = TransformOrigin(1f, 0.4f) }
            .drawWithCache {
                val s = maxOf(size.width / picture.intrinsicSize.width, size.height / picture.intrinsicSize.height)
                val d = Size(picture.intrinsicSize.width * s, picture.intrinsicSize.height * s)
                onDrawBehind { translate(left = size.width - d.width) { with(picture) { draw(d, (progress() * light).coerceIn(0f, 1f), OnlyLight) } } }
            },
    )
}

@Composable
private fun Header(clock: Clock, now: Now, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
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
private fun Mark(how: How, on: Boolean, modifier: Modifier = Modifier) = when (how) {
    How.DIRECT -> Unit
    How.OPENS -> LrIcon(LrIcons.ChevronRight, modifier, tint = if (on) Space.Ice.copy(alpha = 0.75f) else Space.Dim, size = 13.dp)
    How.ASKS -> Box(modifier.padding(3.dp).size(6.dp).clip(CircleShape).background(Space.Amber))
}

private fun How.spoken() = when (this) { How.DIRECT -> ""; How.OPENS -> ", abre la pantalla de Android"; How.ASKS -> ", falta un permiso" }

@Composable
private fun RowScope.NetCard(icon: ImageVector, title: String, face: Face, busy: Boolean, solid: Float, accent: Color, tap: () -> Unit, hold: () -> Unit) {
    val k by lit(face.on)
    Row(
        Modifier.weight(1f).height(78.dp)
            .semantics(mergeDescendants = true) { stateDescription = face.detail + face.how.spoken() }
            .lrPressable(role = Role.Button, onLongClick = hold, onClick = tap)
            .graphicsLayer { alpha = if (busy) 0.6f else 1f }
            .glass(Round, solid, accent) { k }.padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LrIcon(icon, tint = if (face.on) Space.Ice else Space.Titanium, size = 27.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            LrText(title, style = Lr.type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1)
            LrText(if (busy) "Cambiando…" else face.detail, style = Lr.type.caption, color = if (face.on) Space.Ice.copy(alpha = 0.82f) else Space.Dim, maxLines = 1)
        }
        Mark(face.how, face.on)
    }
}

@Composable
private fun RowScope.Button(t: Tile, face: Face, busy: Boolean, label: Boolean, solid: Float, accent: Color, tap: () -> Unit, hold: () -> Unit) {
    val k by lit(face.on)
    val name = if (t == Tile.SOUND && face.detail.isNotEmpty()) face.detail else t.title
    Box(
        Modifier.weight(1f).height(if (label) 80.dp else 70.dp)
            .semantics(mergeDescendants = true) { contentDescription = t.title; stateDescription = face.detail + face.how.spoken() }
            .lrPressable(role = Role.Button, onLongClick = hold, onClick = tap)
            .graphicsLayer { alpha = if (busy) 0.6f else 1f }
            .glass(Round, solid, accent) { k },
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            LrIcon(Glyphs.of(t, face.detail), tint = if (face.on) Space.Ice else Space.Titanium, size = 25.dp)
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

@Composable
private fun Foot(solid: Float, accent: Color, actions: PanelActions, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        listOf(Triple(LrIcons.Sliders, "Personalizar", actions::customize), Triple(Glyphs.Original, "Panel original", actions::original), Triple(Glyphs.Gear, "Ajustes", actions::settings)).forEach { (icon, name, tap) ->
            Row(
                Modifier.weight(1f).height(46.dp).lrPressable(role = Role.Button, onClick = { tap() }).glass(23.dp, solid * 0.85f, accent).padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                LrIcon(icon, tint = Space.Titanium, size = 16.dp)
                Spacer(Modifier.width(6.dp))
                LrText(name, style = Lr.type.caption, color = Space.Titanium, maxLines = 1)
            }
        }
    }
}
