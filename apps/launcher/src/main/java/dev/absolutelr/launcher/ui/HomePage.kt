package dev.absolutelr.launcher.ui

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.provider.AlarmClock
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrPalette
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.HomeCell
import dev.absolutelr.launcher.HomeModel
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.LauncherSettings
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HomeIconSize = 58.dp
private val DockIconSize = 56.dp

@Composable
internal fun HomePage(
    home: HomeModel,
    settings: LauncherSettings,
    loaded: Boolean,
    repo: AppRepository,
    onOpen: (AppEntry, Rect?) -> Unit,
    onAppMenu: (AppEntry) -> Unit,
    onOpenFolder: (String) -> Unit,
    onFolderMenu: (String) -> Unit,
    onHomeMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(
        modifier
            .background(
                Brush.verticalGradient(
                    0f to LrPalette.Graphite.copy(alpha = 0.45f),
                    0.30f to Color.Transparent,
                    0.60f to Color.Transparent,
                    1f to LrPalette.Graphite.copy(alpha = 0.55f),
                ),
            )
            // Long-press on empty space: home menu. Icons consume their own presses first.
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onHomeMenu() }) }
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(horizontal = LrSpacing.l),
    ) {
        Spacer(Modifier.height(LrSpacing.xxl))
        Clock(showAlarm = settings.showNextAlarm, onClick = { openAlarms(context) }, modifier = Modifier.padding(horizontal = LrSpacing.s))
        Spacer(Modifier.weight(1f))

        if (loaded && home.grid.isEmpty() && home.dock.isEmpty()) {
            EmptyHomeHint()
        }

        home.grid.chunked(settings.homeColumns).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { cell ->
                    val cellModifier = Modifier.weight(1f)
                    when (cell) {
                        is HomeCell.AppCell -> AppTile(
                            cell.entry, repo, HomeIconSize, settings.iconShape,
                            showLabel = settings.showHomeLabels, labelShadow = true,
                            onOpen = onOpen, onLongPress = onAppMenu, modifier = cellModifier,
                        )
                        is HomeCell.FolderCell -> FolderTile(
                            cell.name, cell.apps, repo, HomeIconSize, settings.iconShape,
                            showLabel = settings.showHomeLabels,
                            onOpen = { onOpenFolder(cell.id) }, onLongPress = { onFolderMenu(cell.id) },
                            modifier = cellModifier,
                        )
                    }
                }
                repeat(settings.homeColumns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }

        Spacer(Modifier.height(LrSpacing.m))
        if (home.dock.isNotEmpty()) {
            Dock(home.dock, repo, settings, onOpen, onAppMenu)
            Spacer(Modifier.height(LrSpacing.s))
        }
        // Swipe affordance
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .padding(vertical = LrSpacing.s)
                .size(width = 36.dp, height = 4.dp)
                .background(Lr.colors.textTertiary, LrShapes.pill),
        )
    }
}

@Composable
private fun Dock(
    apps: List<AppEntry>,
    repo: AppRepository,
    settings: LauncherSettings,
    onOpen: (AppEntry, Rect?) -> Unit,
    onAppMenu: (AppEntry) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(LrShapes.large)
            .background(Lr.colors.surface.copy(alpha = 0.62f))
            .border(1.dp, Lr.colors.outline, LrShapes.large)
            .padding(horizontal = LrSpacing.s, vertical = LrSpacing.xs),
    ) {
        apps.forEach { e ->
            AppTile(
                e, repo, DockIconSize, settings.iconShape, showLabel = false, labelShadow = false,
                onOpen = onOpen, onLongPress = onAppMenu, modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun EmptyHomeHint() {
    Column(
        Modifier.fillMaxWidth().padding(bottom = LrSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LrIcon(LrIcons.Grid, tint = Lr.colors.textSecondary, size = 28.dp)
        Spacer(Modifier.height(LrSpacing.m))
        LrText(
            "Tu inicio está vacío",
            style = Lr.type.headline.copy(shadow = LabelShadow),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(LrSpacing.xs))
        LrText(
            "Deslizá hacia arriba para ver tus apps y mantené presionada una para agregarla acá o al dock.",
            style = Lr.type.body.copy(shadow = LabelShadow),
            color = Lr.colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = LrSpacing.l),
        )
    }
}

@Composable
private fun Clock(showAlarm: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now by produceState(initialValue = LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50L) // wake right after the minute flips
        }
    }
    val locale = remember { Locale.getDefault() }
    val is24 = DateFormat.is24HourFormat(context)
    val timeFmt = remember(is24) { DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm", locale) }
    val dateFmt = remember { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale) }
    // Re-read on every minute tick: cheap, and picks up alarm changes without a receiver.
    val alarm = remember(now, showAlarm) { if (showAlarm) nextAlarmLabel(context, is24, locale) else null }

    Column(modifier.lrPressable(role = Role.Button, onClick = onClick)) {
        LrText(now.format(timeFmt), style = Lr.type.display.copy(shadow = LabelShadow))
        LrText(
            now.format(dateFmt).replaceFirstChar { it.titlecase(locale) },
            style = Lr.type.headline.copy(shadow = LabelShadow),
            color = Lr.colors.textSecondary,
        )
        if (alarm != null) {
            Spacer(Modifier.height(LrSpacing.s))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LrIcon(LrIcons.Alarm, tint = Lr.colors.textSecondary, size = 16.dp)
                Spacer(Modifier.width(LrSpacing.xs + LrSpacing.xxs))
                LrText(alarm, style = Lr.type.label.copy(shadow = LabelShadow), color = Lr.colors.textSecondary)
            }
        }
    }
}

/** Real next alarm from AlarmManager (no permission needed); null if none is set. */
private fun nextAlarmLabel(context: Context, is24: Boolean, locale: Locale): String? {
    val info = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock ?: return null
    val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(info.triggerTime), ZoneId.systemDefault())
    val time = at.format(DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", locale))
    val today = LocalDate.now()
    return when (at.toLocalDate()) {
        today -> "Alarma hoy $time"
        today.plusDays(1) -> "Alarma mañana $time"
        else -> "Alarma " + at.format(DateTimeFormatter.ofPattern("EEE", locale)) + " " + time
    }
}

private fun openAlarms(context: Context) {
    try {
        context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        // No clock app: tapping the clock does nothing.
    }
}

