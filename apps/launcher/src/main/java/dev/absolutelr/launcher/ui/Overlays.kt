package dev.absolutelr.launcher.ui

import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrActionRow
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrMotion
import dev.absolutelr.design.LrSegmented
import dev.absolutelr.design.LrSettingRow
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrSwitch
import dev.absolutelr.design.LrText
import dev.absolutelr.design.LrTone
import dev.absolutelr.launcher.HomeCell
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.HomeItem
import dev.absolutelr.launcher.data.HomeLayout
import dev.absolutelr.launcher.data.IconShape
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.SwipeDownAction

/** What the bottom sheet is showing. */
internal sealed interface LauncherSheet {
    data object None : LauncherSheet
    data class AppActions(val entry: AppEntry) : LauncherSheet
    data class FolderPicker(val entry: AppEntry) : LauncherSheet
    data class FolderActions(val folderId: String, val name: String) : LauncherSheet
    data object HomeMenu : LauncherSheet
    data object Settings : LauncherSheet
}

// ======================================================================= folder

@Composable
internal fun FolderOverlay(
    folder: HomeCell.FolderCell?,
    visible: Boolean,
    repo: AppRepository,
    settings: LauncherSettings,
    onOpen: (AppEntry, Rect?) -> Unit,
    onAppMenu: (AppEntry) -> Unit,
    onRename: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(enabled = visible, onBack = onDismiss)
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(tween(160)), exit = fadeOut(tween(140))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Lr.colors.scrim.copy(alpha = 0.80f))
                    .pointerInput(Unit) { detectTapGestures { onDismiss() } },
            )
        }
        AnimatedVisibility(
            visible,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(tween(140)) + scaleIn(LrMotion.panel(), initialScale = 0.92f),
            exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.95f),
        ) {
            if (folder != null) FolderPanel(folder, repo, settings, onOpen, onAppMenu, onRename)
        }
    }
}

@Composable
private fun FolderPanel(
    folder: HomeCell.FolderCell,
    repo: AppRepository,
    settings: LauncherSettings,
    onOpen: (AppEntry, Rect?) -> Unit,
    onAppMenu: (AppEntry) -> Unit,
    onRename: (String, String) -> Unit,
) {
    val focus = LocalFocusManager.current
    var name by remember(folder.id) { mutableStateOf(folder.name) }
    Column(
        Modifier
            .padding(horizontal = LrSpacing.l)
            .fillMaxWidth()
            .clip(LrShapes.large)
            .background(Lr.colors.surface)
            .border(1.dp, Lr.colors.outline, LrShapes.large)
            .pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
            .padding(LrSpacing.l),
    ) {
        BasicTextField(
            value = name,
            onValueChange = {
                name = it.take(32)
                onRename(folder.id, name)
            },
            singleLine = true,
            textStyle = Lr.type.title.copy(color = Lr.colors.textPrimary, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(Lr.colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth().padding(vertical = LrSpacing.s),
        )
        LrText(
            "${folder.apps.size} apps · tocá el nombre para cambiarlo",
            style = Lr.type.caption,
            color = Lr.colors.textTertiary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(LrSpacing.m))
        folder.apps.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { e ->
                    AppTile(
                        e, repo, 54.dp, settings.iconShape, showLabel = true, labelShadow = false,
                        onOpen = onOpen, onLongPress = onAppMenu, modifier = Modifier.weight(1f),
                    )
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ======================================================================= sheet contents

@Composable
internal fun AppActionsContent(
    entry: AppEntry,
    layout: HomeLayout,
    onAddHome: () -> Unit,
    onToggleDock: () -> Unit,
    onPickFolder: () -> Unit,
    onTakeOut: () -> Unit,
    onRemove: () -> Unit,
    onInfo: () -> Unit,
) {
    val onHome = layout.isOnHome(entry.key)
    val inDock = layout.isInDock(entry.key)
    val folder = layout.folderOf(entry.key)
    SheetTitle(entry.label, if (entry.isWorkProfile) "Perfil de trabajo" else folder?.let { "En la carpeta ${it.name}" })
    if (!onHome) {
        LrActionRow("Agregar a inicio", LrIcons.Plus, onAddHome)
        LrActionRow("Agregar al dock", LrIcons.Grid, onToggleDock)
    }
    if (onHome && folder == null && !inDock) {
        LrActionRow("Agregar a una carpeta", LrIcons.Folder, onPickFolder)
        LrActionRow("Mover al dock", LrIcons.Grid, onToggleDock)
    }
    if (inDock) LrActionRow("Mover del dock a inicio", LrIcons.Grid, onToggleDock)
    if (folder != null) LrActionRow("Sacar de la carpeta", LrIcons.Folder, onTakeOut)
    if (onHome) LrActionRow("Quitar de inicio", LrIcons.Close, onRemove, tone = LrTone.Warning)
    LrActionRow("Información de la app", LrIcons.Info, onInfo)
}

@Composable
internal fun FolderPickerContent(
    entry: AppEntry,
    folders: List<HomeItem.Folder>,
    onPick: (String) -> Unit,
    onNew: () -> Unit,
) {
    SheetTitle("Agregar a una carpeta", entry.label)
    folders.forEach { f -> LrActionRow("${f.name} · ${f.keys.size}", LrIcons.Folder, { onPick(f.id) }) }
    LrActionRow("Nueva carpeta", LrIcons.Plus, onNew)
}

@Composable
internal fun FolderActionsContent(name: String, onOpen: () -> Unit, onDissolve: () -> Unit) {
    SheetTitle(name, "Carpeta")
    LrActionRow("Abrir", LrIcons.Folder, onOpen)
    LrActionRow("Desarmar carpeta", LrIcons.Close, onDissolve, tone = LrTone.Warning)
}

@Composable
internal fun HomeMenuContent(
    onCustomize: () -> Unit,
    onWallpaper: () -> Unit,
    onCenter: (() -> Unit)?,
    onSystemSettings: () -> Unit,
) {
    SheetTitle("Inicio", null)
    LrActionRow("Personalizar", LrIcons.Sliders, onCustomize)
    LrActionRow("Fondo de pantalla", LrIcons.Image, onWallpaper)
    if (onCenter != null) LrActionRow("Abrir LR Center", LrIcons.Pulse, onCenter)
    LrActionRow("Ajustes del sistema", LrIcons.Info, onSystemSettings)
}

@Composable
internal fun SettingsContent(settings: LauncherSettings, onChange: ((LauncherSettings) -> LauncherSettings) -> Unit) {
    SheetTitle("Personalizar", "Los cambios se aplican al instante")
    LrSettingRow("Columnas en inicio") {
        LrSegmented(listOf(4 to "4", 5 to "5"), settings.homeColumns, { v -> onChange { it.copy(homeColumns = v) } })
    }
    LrSettingRow("Forma de los íconos", detail = "LR unifica todos los íconos en una misma silueta") {
        LrSegmented(listOf(IconShape.LR to "LR", IconShape.SYSTEM to "Sistema"), settings.iconShape, { v -> onChange { it.copy(iconShape = v) } })
    }
    LrSettingRow("Nombres en inicio") {
        LrSwitch(settings.showHomeLabels, { v -> onChange { it.copy(showHomeLabels = v) } })
    }
    LrSettingRow("Deslizar hacia abajo", detail = "En el inicio") {
        LrSegmented(listOf(SwipeDownAction.SEARCH to "Buscar", SwipeDownAction.NONE to "Nada"), settings.swipeDown, { v -> onChange { it.copy(swipeDown = v) } })
    }
    LrSettingRow("Próxima alarma", detail = "Debajo del reloj") {
        LrSwitch(settings.showNextAlarm, { v -> onChange { it.copy(showNextAlarm = v) } })
    }
}

@Composable
private fun SheetTitle(title: String, subtitle: String?) {
    LrText(title, style = Lr.type.headline, maxLines = 1, modifier = Modifier.padding(horizontal = LrSpacing.s))
    if (subtitle != null) {
        LrText(subtitle, style = Lr.type.caption, color = Lr.colors.textTertiary, maxLines = 1, modifier = Modifier.padding(horizontal = LrSpacing.s))
    }
    Spacer(Modifier.height(LrSpacing.m))
}
