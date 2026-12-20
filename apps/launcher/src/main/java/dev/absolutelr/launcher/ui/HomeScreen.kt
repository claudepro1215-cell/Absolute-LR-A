package dev.absolutelr.launcher.ui

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.BatteryManager
import android.provider.AlarmClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import dev.absolutelr.launcher.data.ClockStyle
import dev.absolutelr.launcher.data.FavoritesAlign
import dev.absolutelr.launcher.data.HomeStyle
import dev.absolutelr.launcher.data.LauncherSettings
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Home: clock and useful context on top, favourites within thumb reach, optional widgets,
 * a dock, and the alphabet rail on the edge to reach any app without opening the drawer.
 */
@Composable
internal fun HomeContent(
    home: HomeModel,
    settings: LauncherSettings,
    letters: List<Pair<Char, List<AppEntry>>>,
    repo: AppRepository,
    onOpen: (AppEntry, Rect?) -> Unit,
    onAppMenu: (AppEntry) -> Unit,
    onOpenFolder: (String) -> Unit,
    onFolderMenu: (String) -> Unit,
    widgets: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
) {
    var railLetter by remember { mutableStateOf<Char?>(null) }
    var railY by remember { mutableFloatStateOf(0f) }
    var popupOpen by remember { mutableStateOf(false) }

    Box(modifier.fillMaxSize()) {
        if (settings.wallpaperDim > 0f) Box(Modifier.fillMaxSize().background(Color(0xFF080B10).copy(alpha = settings.wallpaperDim)))
        Column(
            Modifier
                .fillMaxSize()
                .then(if (preview) Modifier.padding(top = 36.dp, bottom = 20.dp) else Modifier.windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars))
                .padding(end = if (settings.showAlphabetRail && settings.homeStyle != HomeStyle.GRID) 30.dp else 0.dp),
        ) {
            Spacer(Modifier.height(LrSpacing.xl))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ClockHeader(settings, preview) }
                if (settings.showEcosystem) {
                    EcosystemButtons(
                        Modifier.padding(end = if (settings.showAlphabetRail && settings.homeStyle != HomeStyle.GRID) 34.dp else LrSpacing.l),
                        interactive = !preview,
                    )
                }
            }
            InfoLine(settings, preview)
            if (settings.showWidgets && widgets != null && !preview) {
                Spacer(Modifier.height(LrSpacing.l))
                widgets()
            }
            val align = settings.favoritesAlign
            Spacer(Modifier.weight(1f))
            when (settings.homeStyle) {
                HomeStyle.LIST -> FavoritesList(home.favorites, settings, repo, onOpen, onAppMenu, onOpenFolder, onFolderMenu)
                HomeStyle.GRID -> FavoritesGrid(home.favorites, settings, repo, onOpen, onAppMenu, onOpenFolder, onFolderMenu)
                HomeStyle.MINIMAL -> Unit
            }
            if (align == FavoritesAlign.CENTER) Spacer(Modifier.weight(1f))
            if (settings.showDock && home.dock.isNotEmpty()) {
                Spacer(Modifier.height(LrSpacing.m))
                Dock(home.dock, repo, settings, onOpen, onAppMenu)
            }
            Spacer(Modifier.height(LrSpacing.m))
        }

        if (settings.showAlphabetRail && settings.homeStyle != HomeStyle.GRID && letters.isNotEmpty()) {
            AlphabetRail(
                letters = letters.map { it.first },
                selected = railLetter,
                enabled = !preview,
                onTouch = { l, y -> railLetter = l; railY = y; popupOpen = true },
                onRelease = { },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .then(if (preview) Modifier else Modifier.windowInsetsPadding(WindowInsets.statusBars))
                    .padding(vertical = 120.dp),
            )
        }
        val apps = letters.firstOrNull { it.first == railLetter }?.second.orEmpty()
        if (popupOpen && railLetter != null) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { popupOpen = false; railLetter = null } })
        }
        LetterPopup(
            visible = popupOpen && railLetter != null,
            letter = railLetter,
            apps = apps,
            y = railY,
            repo = repo,
            onOpen = { e, r -> popupOpen = false; railLetter = null; onOpen(e, r) },
            onLongPress = { popupOpen = false; railLetter = null; onAppMenu(it) },
        )
    }
}

// ============================================================================ clock & info

@Composable
private fun rememberNow(preview: Boolean): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (!preview) {
        LaunchedEffect(Unit) {
            while (true) {
                now = System.currentTimeMillis()
                delay(60_000L - now % 60_000L + 50L) // wake right after the minute changes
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
    val openAlarms = { safeStart(context, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
    val openCalendar = { safeStart(context, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)) }
    val base = Lr.type.display
    Column(Modifier.padding(horizontal = LrSpacing.xl)) {
        when (settings.clockStyle) {
            ClockStyle.LARGE -> {
                LrText(
                    time, style = base.copy(fontSize = base.fontSize * 1.25f, fontWeight = FontWeight.Light, shadow = LabelShadow),
                    modifier = Modifier.lrPressable(role = Role.Button, onClick = openAlarms),
                )
                if (settings.showDate) {
                    LrText(date, style = Lr.type.headline.copy(fontWeight = FontWeight.Normal, shadow = LabelShadow), color = Lr.colors.textSecondary,
                        modifier = Modifier.lrPressable(role = Role.Button, onClick = openCalendar))
                }
            }
            ClockStyle.STACKED -> {
                val parts = time.split(':')
                Column(Modifier.lrPressable(role = Role.Button, onClick = openAlarms)) {
                    LrText(parts.getOrElse(0) { "" }, style = base.copy(fontSize = base.fontSize * 1.5f, lineHeight = base.fontSize * 1.42f, fontWeight = FontWeight.Medium, shadow = LabelShadow))
                    LrText(parts.getOrElse(1) { "" }, style = base.copy(fontSize = base.fontSize * 1.5f, lineHeight = base.fontSize * 1.42f, fontWeight = FontWeight.Light, shadow = LabelShadow), color = Lr.colors.accent)
                }
                if (settings.showDate) {
                    LrText(date, style = Lr.type.headline.copy(fontWeight = FontWeight.Normal, shadow = LabelShadow), color = Lr.colors.textSecondary,
                        modifier = Modifier.padding(top = LrSpacing.s).lrPressable(role = Role.Button, onClick = openCalendar))
                }
            }
            ClockStyle.COMPACT -> Row(verticalAlignment = Alignment.Bottom) {
                LrText(time, style = Lr.type.title.copy(fontSize = 34.sp, fontWeight = FontWeight.Normal, shadow = LabelShadow), modifier = Modifier.lrPressable(role = Role.Button, onClick = openAlarms))
                if (settings.showDate) {
                    Spacer(Modifier.width(LrSpacing.m))
                    LrText(date, style = Lr.type.body.copy(shadow = LabelShadow), color = Lr.colors.textSecondary,
                        modifier = Modifier.padding(bottom = 6.dp).lrPressable(role = Role.Button, onClick = openCalendar))
                }
            }
            ClockStyle.HIDDEN -> Unit
        }
    }
}

private data class BatteryInfo(val pct: Int, val charging: Boolean)

@Composable
private fun rememberBattery(enabled: Boolean): BatteryInfo? {
    val context = LocalContext.current
    var info by remember { mutableStateOf<BatteryInfo?>(null) }
    if (enabled) {
        DisposableEffect(Unit) {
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
            onDispose { runCatching { context.unregisterReceiver(receiver) } }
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
    Row(Modifier.padding(horizontal = LrSpacing.xl, vertical = LrSpacing.s), horizontalArrangement = Arrangement.spacedBy(LrSpacing.l)) {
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
    cells: List<HomeCell>, settings: LauncherSettings, repo: AppRepository,
    onOpen: (AppEntry, Rect?) -> Unit, onAppMenu: (AppEntry) -> Unit, onOpenFolder: (String) -> Unit, onFolderMenu: (String) -> Unit,
) {
    if (cells.isEmpty()) {
        LrText(
            "Mantené presionada una app en el cajón para sumarla a favoritos",
            style = Lr.type.body.copy(shadow = LabelShadow), color = Lr.colors.textSecondary,
            modifier = Modifier.padding(horizontal = LrSpacing.xl),
        )
        return
    }
    val icon = (settings.iconSizeDp * 0.78f).dp
    Column(Modifier.padding(horizontal = LrSpacing.s)) {
        cells.forEach { c ->
            when (c) {
                is HomeCell.AppCell -> AppListRow(c.entry, repo, icon, onOpen, onAppMenu, large = true, showIcon = settings.showFavoriteIcons, shadow = true)
                is HomeCell.FolderCell -> FolderRow(c.name, c.apps, repo, icon, { onOpenFolder(c.id) }, { onFolderMenu(c.id) },
                    large = true, showIcon = settings.showFavoriteIcons, shadow = true)
            }
        }
    }
}

@Composable
private fun FavoritesGrid(
    cells: List<HomeCell>, settings: LauncherSettings, repo: AppRepository,
    onOpen: (AppEntry, Rect?) -> Unit, onAppMenu: (AppEntry) -> Unit, onOpenFolder: (String) -> Unit, onFolderMenu: (String) -> Unit,
) {
    val cols = settings.gridColumns
    Column(Modifier.padding(horizontal = LrSpacing.m)) {
        cells.chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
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

@Composable
private fun Dock(apps: List<AppEntry>, repo: AppRepository, settings: LauncherSettings, onOpen: (AppEntry, Rect?) -> Unit, onAppMenu: (AppEntry) -> Unit) {
    Row(
        Modifier
            .padding(horizontal = LrSpacing.l)
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(Lr.colors.surface.copy(alpha = 0.36f))
            .padding(horizontal = LrSpacing.s, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        apps.forEach { AppTile(it, repo, (settings.iconSizeDp * 0.92f).dp, false, onOpen, onAppMenu, Modifier.weight(1f)) }
    }
}

// ============================================================================ alphabet rail

/**
 * Letters on the screen edge. Touch or slide: the letter under the finger grows and its apps
 * appear next to it. Haptic tick on every change. Starts inside the screen, away from the
 * system back-gesture edge.
 */
@Composable
internal fun AlphabetRail(
    letters: List<Char>,
    selected: Char?,
    enabled: Boolean,
    onTouch: (Char, Float) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var heightPx by remember { mutableIntStateOf(1) }
    var topPx by remember { mutableFloatStateOf(0f) }
    val touch by rememberUpdatedState(onTouch)
    val release by rememberUpdatedState(onRelease)
    val list by rememberUpdatedState(letters)
    Column(
        modifier
            .width(30.dp)
            .fillMaxHeight()
            .onSizeChanged { heightPx = it.height.coerceAtLeast(1) }
            .onGloballyPositioned { topPx = it.positionInRoot().y }
            .then(
                if (!enabled) Modifier else Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var last: Char? = null
                        fun pick(y: Float) {
                            val l = list
                            if (l.isEmpty()) return
                            val i = (y / heightPx * l.size).toInt().coerceIn(0, l.size - 1)
                            if (l[i] != last) {
                                last = l[i]
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                touch(l[i], topPx + y)
                            }
                        }
                        pick(down.position.y)
                        down.consume()
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull() ?: break
                            if (!c.pressed) break
                            pick(c.position.y)
                            c.consume()
                        }
                        release()
                    }
                },
            ),
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        letters.forEach { l ->
            val on = l == selected
            val scale by animateFloatAsState(if (on) 1.7f else 1f, LocalMotion.current.quick(), label = "railLetter")
            LrText(
                l.toString(),
                style = Lr.type.caption.copy(fontSize = 11.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, shadow = LabelShadow),
                color = if (on) Lr.colors.accent else Lr.colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale; translationX = if (on) -18f else 0f },
            )
        }
    }
}

@Composable
private fun BoxScope.LetterPopup(
    visible: Boolean, letter: Char?, apps: List<AppEntry>, y: Float, repo: AppRepository,
    onOpen: (AppEntry, Rect?) -> Unit, onLongPress: (AppEntry) -> Unit,
) {
    val density = LocalDensity.current
    val motion = LocalMotion.current
    var panelH by remember { mutableIntStateOf(0) }
    var boxH by remember { mutableIntStateOf(0) }
    Box(Modifier.matchParentSize().onSizeChanged { boxH = it.height })
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(motion.quick()) + scaleIn(motion.quick(), initialScale = 0.92f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)),
        exit = fadeOut(motion.quick()) + scaleOut(motion.quick(), targetScale = 0.96f),
        modifier = Modifier
            .align(Alignment.TopEnd)
            .offset { IntOffset(-with(density) { 40.dp.roundToPx() }, (y - panelH / 2f).roundToInt().coerceIn(with(density) { 60.dp.roundToPx() }, (boxH - panelH - with(density) { 60.dp.roundToPx() }).coerceAtLeast(0))) },
    ) {
        Column(
            Modifier
                .width(250.dp)
                .onSizeChanged { panelH = it.height }
                .shadow(20.dp, RoundedCornerShape(22.dp), ambientColor = Color.Black, spotColor = Color.Black)
                .clip(RoundedCornerShape(22.dp))
                .background(Lr.colors.surface.copy(alpha = 0.96f))
                .padding(vertical = LrSpacing.s),
        ) {
            LrText(
                letter?.toString().orEmpty(), style = Lr.type.title, color = Lr.colors.accent,
                modifier = Modifier.padding(horizontal = LrSpacing.l, vertical = LrSpacing.xs),
            )
            Column(Modifier.height((apps.size.coerceAtMost(7) * 50).dp).verticalScroll(rememberScrollState())) {
                apps.forEach { AppListRow(it, repo, 34.dp, onOpen, onLongPress) }
            }
        }
    }
}

internal fun safeStart(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        // nothing handles it on this build
    }
}
