package dev.absolutelr.launcher.ui

import dev.absolutelr.launcher.data.ClockFit
import dev.absolutelr.launcher.data.FloatingSide
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.BoxWithConstraints
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.BatteryManager
import android.provider.AlarmClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.HomeCell
import dev.absolutelr.launcher.HomeModel
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.Backdrop
import dev.absolutelr.launcher.data.ClockAlign
import dev.absolutelr.launcher.data.ClockStyle
import dev.absolutelr.launcher.data.EcoStyle
import dev.absolutelr.launcher.data.FavoritesAlign
import dev.absolutelr.launcher.data.Hand
import dev.absolutelr.launcher.data.HomeStyle
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.LrSlot
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Where the content of home and of the app box starts and ends, leaving the alphabet its own column. */
internal data class Margins(val start: Dp, val end: Dp)

internal fun marginsFor(settings: LauncherSettings): Margins {
    val rail = if (settings.showAlphabetRail) RailWidth else 12.dp
    return if (settings.hand == Hand.RIGHT) Margins(30.dp, rail) else Margins(rail + 4.dp, 14.dp)
}

/**
 * Home, laid out like the reference: the time, then a single column with icon and name, close to the left and low enough for
 * the thumb. LR Gaming and LR Optimizer go between the time and the favourites. Widgets, dock, floating column and grid are
 * optional. If everything does not fit, the column scrolls.
 */
@Composable
internal fun HomeContent(
    home: HomeModel,
    settings: LauncherSettings,
    lrApps: List<LrSlot>,
    repo: AppRepository,
    onOpen: (AppEntry, Rect?) -> Unit,
    onAppMenu: (AppEntry) -> Unit,
    onOpenFolder: (String) -> Unit,
    onFolderMenu: (String) -> Unit,
    onOpenLr: (LrSlot, Rect?) -> Unit,
    widgets: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
    /** Where scrolling goes when the column has nothing left to scroll: opening the app box. */
    overscroll: NestedScrollConnection? = null,
) {
    val m = marginsFor(settings)
    Box(modifier.fillMaxSize()) {
        if (settings.backdrop == Backdrop.WALLPAPER && settings.wallpaperDim > 0f) Box(Modifier.fillMaxSize().background(Space.Void.copy(alpha = settings.wallpaperDim)))
        Column(
            Modifier
                .fillMaxSize()
                .then(if (preview) Modifier.padding(top = 36.dp, bottom = 20.dp) else Modifier.windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)),
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val viewport = constraints.maxHeight
                var tooTall by remember { mutableStateOf(false) }
                val scroll = rememberScrollState()
                Column(
                    Modifier
                        .fillMaxWidth()
                        .then(if (tooTall && !preview) Modifier.then(if (overscroll != null) Modifier.nestedScroll(overscroll) else Modifier).verticalScroll(scroll) else Modifier)
                        .rest(viewport, settings.favoritesAlign) { tooTall = it }
                        .padding(start = m.start, end = m.end, bottom = LrSpacing.m),
                ) {
                    Column(if (settings.backdrop == Backdrop.HOLE) Modifier.dusk() else Modifier) {
                        ClockHeader(settings, preview)
                        InfoLine(settings, preview)
                    }
                    val presence = LocalPresence.current
                    if (settings.eco == EcoStyle.CARDS) {
                        Spacer(Modifier.height(18.dp))
                        LrCards(lrApps, repo, onOpenLr, onAppMenu, Modifier.arrive(0, presence).padding(start = 6.dp, end = 12.dp))
                    }
                    if (settings.showWidgets && widgets != null && !preview) {
                        Spacer(Modifier.height(LrSpacing.m))
                        widgets()
                    }
                    Spacer(Modifier.height(14.dp))
                    val floating = settings.showFloating
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        if (floating && settings.floatingSide == FloatingSide.LEFT) FloatingColumn(home.floating, home.ready, repo, settings, onOpen, onAppMenu)
                        Column(Modifier.weight(1f)) {
                            if (settings.eco == EcoStyle.ROWS) LrRows(lrApps, repo, listIcon(settings), settings.showFavoriteIcons, onOpenLr, onAppMenu)
                            when (settings.homeStyle) {
                                HomeStyle.LIST -> FavoritesList(home.favorites, home.untouched, settings, repo, onOpen, onAppMenu, onOpenFolder, onFolderMenu)
                                HomeStyle.GRID -> FavoritesGrid(home.favorites, settings, repo, onOpen, onAppMenu, onOpenFolder, onFolderMenu)
                                HomeStyle.MINIMAL -> Unit
                            }
                        }
                        if (floating && settings.floatingSide == FloatingSide.RIGHT) FloatingColumn(home.floating, home.ready, repo, settings, onOpen, onAppMenu)
                    }
                }
            }
            if (settings.showDock && home.dock.isNotEmpty()) {
                Box(Modifier.arrive(7, LocalPresence.current).padding(start = m.start - 14.dp, end = m.end)) { Dock(home.dock, repo, settings, onOpen, onAppMenu) }
                Spacer(Modifier.height(LrSpacing.m))
            }
        }
    }
}

/** Night falls softly behind the time: with many apps below, it reaches the white light of the hole, and it still has to be read. Over the dark it is not there. */
private fun Modifier.dusk() = drawBehind {
    if (size.height <= 0f) return@drawBehind
    val middle = Offset(size.width * 0.32f, size.height * 0.55f)
    val far = size.width * 0.58f
    scale(1f, size.height * 0.78f / far, middle) {
        drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.50f), 0.5f to Color.Black.copy(alpha = 0.38f), 0.8f to Color.Black.copy(alpha = 0.12f), 1f to Color.Transparent, center = middle, radius = far), far, middle)
    }
}

/** Icons in lists are a little smaller than in grids: 50 dp there are 39 here, as in the reference. */
internal fun listIcon(settings: LauncherSettings): Dp = (settings.iconSizeDp * 0.78f).dp

/**
 * Lets the column take the height it needs and places it: at the top (a sixth of the way down, like the reference), in the
 * middle or at the bottom. When it is taller than the screen it starts at the top and [onTooTall] turns scrolling on.
 */
private fun Modifier.rest(viewport: Int, align: FavoritesAlign, onTooTall: (Boolean) -> Unit) = layout { measurable, c ->
    val p = measurable.measure(c.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val free = viewport - p.height
    onTooTall(free < 0)
    val y = when {
        free <= 0 -> 0
        align == FavoritesAlign.TOP -> minOf(free, (viewport * 0.17f).roundToInt())
        align == FavoritesAlign.CENTER -> free / 2
        else -> free
    }
    layout(p.width, maxOf(viewport, p.height)) { p.place(0, y) }
}

// ============================================================================ clock & info

@Composable
private fun rememberNow(preview: Boolean): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (!preview) {
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(owner) {
            // out of sight it does not wake up the phone every minute; on return it is right at once
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    now = System.currentTimeMillis()
                    delay(60_000L - now % 60_000L + 50L) // wake right after the minute changes
                }
            }
        }
    }
    return now
}

@Composable
private fun ClockHeader(settings: LauncherSettings, preview: Boolean) {
    if (settings.clockStyle == ClockStyle.HIDDEN) return
    val context = LocalContext.current
    val now = rememberNow(preview)
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val time = remember(now, is24) { SimpleDateFormat(if (is24) "HH:mm" else "h:mm", Locale.getDefault()).format(Date(now)) }
    val date = remember(now) { SimpleDateFormat("EEEE d 'de' MMMM", Locale("es")).format(Date(now)).replaceFirstChar { it.uppercase() } }
    ClockFace(
        time = time, date = date.takeIf { settings.showDate }, style = settings.clockStyle, centered = settings.clockAlign == ClockAlign.CENTER,
        onTime = { safeStart(context, Intent(AlarmClock.ACTION_SHOW_ALARMS)) },
        onDate = { safeStart(context, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)) },
    )
}

/**
 * The clock, always on one line. Digits are tabular, and the size is fitted to the width
 * this screen gives it, measured on the widest time ("00:00") so the clock never jumps or wraps as
 * the minutes change, in 12 h or 24 h.
 */
@Composable
internal fun ClockFace(time: String, date: String?, style: ClockStyle, onTime: () -> Unit, onDate: () -> Unit, centered: Boolean = false) {
    val base = Lr.type.display
    val digits = base.copy(fontFeatureSettings = "tnum", shadow = LabelShadow)
    val dateStyle = Lr.type.headline.copy(fontWeight = FontWeight.Normal, shadow = LabelShadow)
    val side = if (centered) Alignment.CenterHorizontally else Alignment.Start
    val place = if (centered) Alignment.Center else Alignment.CenterStart
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = side) {
        when (style) {
            ClockStyle.LARGE -> {
                FitLine(time, digits.copy(fontSize = base.fontSize * 1.06f, letterSpacing = (-1).sp), "00:00",
                    Modifier.lrPressable(role = Role.Button, onClick = onTime), place)
                if (date != null) {
                    LrText(date, style = dateStyle, color = Lr.colors.textSecondary, maxLines = 1,
                        modifier = Modifier.padding(top = 2.dp).lrPressable(role = Role.Button, onClick = onDate))
                }
            }
            ClockStyle.STACKED -> {
                val parts = time.split(':')
                val big = digits.copy(fontSize = base.fontSize * 1.5f)
                Column(Modifier.lrPressable(role = Role.Button, onClick = onTime), horizontalAlignment = side) {
                    FitLine(parts.getOrElse(0) { "" }.padStart(2, '0'), big.copy(fontWeight = FontWeight.Medium), "00", align = place)
                    FitLine(parts.getOrElse(1) { "" }, big.copy(fontWeight = FontWeight.Light, color = Lr.colors.accent), "00", align = place)
                }
                if (date != null) {
                    LrText(date, style = dateStyle, color = Lr.colors.textSecondary, maxLines = 1,
                        modifier = Modifier.padding(top = LrSpacing.s).lrPressable(role = Role.Button, onClick = onDate))
                }
            }
            ClockStyle.COMPACT -> Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = if (centered) Arrangement.Center else Arrangement.Start) {
                BasicText(time, style = Lr.type.title.copy(fontSize = 34.sp, fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum", shadow = LabelShadow, color = Lr.colors.textPrimary),
                    softWrap = false, maxLines = 1, modifier = Modifier.lrPressable(role = Role.Button, onClick = onTime))
                if (date != null) {
                    Spacer(Modifier.width(LrSpacing.m))
                    LrText(date, style = Lr.type.body.copy(shadow = LabelShadow), color = Lr.colors.textSecondary, maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false).padding(bottom = 6.dp).lrPressable(role = Role.Button, onClick = onDate))
                }
            }
            ClockStyle.HIDDEN -> Unit
        }
    }
}

/**
 * One line of text that shrinks (never grows) to fit its width, sized from [sample] so the size is
 * stable for every value the line can show. Never wraps.
 */
@Composable
internal fun FitLine(text: String, style: TextStyle, sample: String, modifier: Modifier = Modifier, align: Alignment = Alignment.Center) {
    val color = if (style.color.isSpecified) style.color else Lr.colors.textPrimary
    val measurer = rememberTextMeasurer(cacheSize = 8)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = align) {
        val available = constraints.maxWidth.toFloat()
        val fitted = remember(style, sample, text.length, available) {
            fun w(s: String) = measurer.measure(s, style, softWrap = false, maxLines = 1).size.width.toFloat()
            val scale = ClockFit.scale(maxOf(w(sample), w(text)), available)
            if (scale < 1f) style.copy(fontSize = style.fontSize * scale, letterSpacing = if (style.letterSpacing.isSpecified) style.letterSpacing * scale else style.letterSpacing) else style
        }
        BasicText(
            text,
            style = fitted.copy(color = color, lineHeight = fitted.fontSize * 1.08f, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
            softWrap = false, maxLines = 1, overflow = TextOverflow.Clip,
            modifier = modifier.tight(fitted.fontSize * 1.08f),
        )
    }
}

/** Some faces reserve half a line of air above and below the digits: this takes only [height], centred on the glyphs. */
private fun Modifier.tight(height: TextUnit) = layout { measurable, c ->
    val p = measurable.measure(c)
    val h = minOf(p.height, height.roundToPx())
    layout(p.width, h) { p.place(0, (h - p.height) / 2) }
}

private data class BatteryInfo(val pct: Int, val charging: Boolean)

@Composable
private fun rememberBattery(enabled: Boolean): BatteryInfo? {
    val context = LocalContext.current
    var info by remember { mutableStateOf<BatteryInfo?>(null) }
    if (enabled) {
        LifecycleStartEffect(Unit) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                    val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    if (level >= 0) info = BatteryInfo(level * 100 / scale.coerceAtLeast(1),
                        status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
                }
            }
            context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { receiver.onReceive(context, it) }
            onStopOrDispose { runCatching { context.unregisterReceiver(receiver) } }
        }
    }
    return info
}

@Composable
private fun InfoLine(settings: LauncherSettings, preview: Boolean) {
    val context = LocalContext.current
    val battery = rememberBattery(settings.showBattery && !preview)
    val now = rememberNow(preview)
    val alarm = remember(now, settings.showNextAlarm) {
        if (!settings.showNextAlarm) null
        else runCatching { context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime }.getOrNull()
            ?.takeIf { it - now < 24 * 3600_000L }
            ?.let { SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a", Locale.getDefault()).format(Date(it)) }
    }
    val items = buildList {
        if (preview && settings.showBattery) add(LrIcons.Battery to "86 %")
        battery?.let { add((if (it.charging) LrIcons.Bolt else LrIcons.Battery) to "${it.pct} %") }
        alarm?.let { add(LrIcons.Alarm to it) }
        if (preview && settings.showNextAlarm) add(LrIcons.Alarm to "07:30")
    }
    if (items.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = LrSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(LrSpacing.l, if (settings.clockAlign == ClockAlign.CENTER) Alignment.CenterHorizontally else Alignment.Start),
    ) {
        items.forEach { (icon, text) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                LrIcon(icon, tint = Lr.colors.textSecondary, size = 15.dp)
                Spacer(Modifier.width(5.dp))
                LrText(text, style = Lr.type.label.copy(shadow = LabelShadow), color = Lr.colors.textSecondary)
            }
        }
    }
}

// ============================================================================ favourites

@Composable
private fun FavoritesList(
    cells: List<HomeCell>, untouched: Boolean, settings: LauncherSettings, repo: AppRepository,
    onOpen: (AppEntry, Rect?) -> Unit, onAppMenu: (AppEntry) -> Unit, onOpenFolder: (String) -> Unit, onFolderMenu: (String) -> Unit,
) {
    // only for whoever has not put any app on home yet, here, in the floating column or below: nobody else needs to be told how
    AnimatedVisibility(untouched, enter = fadeIn(LocalMotion.current.soft()), exit = fadeOut(LocalMotion.current.quick()) + shrinkVertically(LocalMotion.current.panel())) {
        LrText(
            "Mantené presionada una app en el cajón para sumarla a favoritos",
            style = Lr.type.body.copy(shadow = LabelShadow), color = Lr.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = LrSpacing.s),
        )
    }
    if (cells.isEmpty()) return
    val icon = listIcon(settings)
    val presence = LocalPresence.current
    Column {
        cells.forEachIndexed { i, c -> key(c.id) { Box(Modifier.follow(i).arrive(i + 1, presence)) {
            when (c) {
                is HomeCell.AppCell -> AppListRow(c.entry, repo, icon, onOpen, onAppMenu, large = true, showIcon = settings.showFavoriteIcons, shadow = true, follow = true)
                is HomeCell.FolderCell -> FolderRow(c.name, c.apps, repo, icon, { onOpenFolder(c.id) }, { onFolderMenu(c.id) },
                    large = true, showIcon = settings.showFavoriteIcons, shadow = true, follow = true)
            }
        } } }
    }
}

@Composable
private fun FavoritesGrid(
    cells: List<HomeCell>, settings: LauncherSettings, repo: AppRepository,
    onOpen: (AppEntry, Rect?) -> Unit, onAppMenu: (AppEntry) -> Unit, onOpenFolder: (String) -> Unit, onFolderMenu: (String) -> Unit,
) {
    val cols = settings.gridColumns
    Column {
        cells.chunked(cols).forEachIndexed { i, row ->
            Row(Modifier.fillMaxWidth().arrive(i + 1, LocalPresence.current)) {
                row.forEach { c ->
                    Box(Modifier.weight(1f)) {
                        when (c) {
                            is HomeCell.AppCell -> AppTile(c.entry, repo, settings.iconSizeDp.dp, settings.showLabels, onOpen, onAppMenu, shadow = true)
                            is HomeCell.FolderCell -> FolderTile(c.name, c.apps, repo, settings.iconSizeDp.dp, settings.showLabels,
                                { onOpenFolder(c.id) }, { onFolderMenu(c.id) }, shadow = true)
                        }
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Dark glass that floats before the hole: what is behind goes through it, and the light of the disk stays on its upper edge. */
@Composable
private fun Modifier.glass(shape: Shape, alpha: Float): Modifier {
    val solid = LocalFeel.current.solid
    val light = Lr.colors.accent
    val rim = remember(light) { Brush.verticalGradient(0f to light.copy(alpha = 0.34f), 0.35f to light.copy(alpha = 0.10f), 1f to light.copy(alpha = 0.05f)) }
    return clip(shape).background(Lr.colors.surface.copy(alpha = if (solid) 1f else alpha)).border(0.75.dp, rim, shape)
}

/**
 * Optional second column: a few apps that float on their own edge, icons only (labels optional),
 * on a quiet capsule. Configured apart from favourites; long-press an app to add or reorder it.
 */
@Composable
private fun FloatingColumn(
    apps: List<AppEntry>, ready: Boolean, repo: AppRepository, settings: LauncherSettings,
    onOpen: (AppEntry, Rect?) -> Unit, onAppMenu: (AppEntry) -> Unit,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(percent = 50)
    val icon = settings.floatingIconDp.dp
    val motion = LocalMotion.current
    val presence = LocalPresence.current
    // an app that is added later grows in; the ones that were already there come with the rest of home
    val settled = remember { booleanArrayOf(false) }
    SideEffect { if (ready) settled[0] = true }
    Column(
        Modifier
            .arrive(1, presence, flat = false)
            .padding(start = if (settings.floatingSide == FloatingSide.LEFT) 14.dp else 4.dp, end = if (settings.floatingSide == FloatingSide.RIGHT) 10.dp else 4.dp, bottom = 6.dp)
            .shadow(16.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .glass(shape, 0.50f)
            .then(if (motion.reduced) Modifier else Modifier.animateContentSize(motion.panel()))
            .padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (apps.isEmpty() && ready) {
            Box(
                Modifier
                    .size(icon)
                    .clip(CircleShape)
                    .background(Lr.colors.surfaceRaised.copy(alpha = 0.6f))
                    .lrPressable(role = Role.Button) {
                        android.widget.Toast.makeText(context, "Mantené presionada una app y elegí «Agregar a la columna flotante»", android.widget.Toast.LENGTH_LONG).show()
                    },
                contentAlignment = Alignment.Center,
            ) { LrIcon(LrIcons.Plus, tint = Lr.colors.textSecondary, size = 20.dp) }
        }
        apps.forEachIndexed { i, e ->
            key(e.key) {
                val grown = remember { Animatable(if (settled[0] && !motion.reduced) 0.3f else 1f) }
                LaunchedEffect(Unit) { grown.animateTo(1f, motion.soft()) }
                AppTile(e, repo, icon, settings.floatingLabels, onOpen, onAppMenu, Modifier.follow(i, 4f).arrive(i + 2, presence).graphicsLayer { scaleX = grown.value; scaleY = grown.value; alpha = grown.value.coerceIn(0f, 1f) }.width(icon + 16.dp))
            }
        }
    }
}

@Composable
private fun Dock(apps: List<AppEntry>, repo: AppRepository, settings: LauncherSettings, onOpen: (AppEntry, Rect?) -> Unit, onAppMenu: (AppEntry) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(30.dp), 0.50f)
            .padding(horizontal = LrSpacing.s, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        apps.forEach { AppTile(it, repo, (settings.iconSizeDp * 0.92f).dp, false, onOpen, onAppMenu, Modifier.weight(1f)) }
    }
}

internal fun safeStart(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        // nothing handles it on this build
    }
}
