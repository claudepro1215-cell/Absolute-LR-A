package dev.absolutelr.launcher.ui

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.provider.Settings
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrSheet
import dev.absolutelr.launcher.HomeCell
import dev.absolutelr.launcher.LauncherEvent
import dev.absolutelr.launcher.LauncherViewModel
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.SwipeDownAction
import kotlinx.coroutines.flow.first

private const val SWIPE_DOWN_PX_S = 1500f
private const val CENTER_PACKAGE = "dev.absolutelr.center"

@Composable
fun LauncherScreen(vm: LauncherViewModel) {
    val home by vm.home.collectAsStateWithLifecycle()
    val drawerModel by vm.drawer.collectAsStateWithLifecycle()
    val layout by vm.layout.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawer = remember { DrawerController(scope) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val view = LocalView.current
    val searchFocus = remember { FocusRequester() }

    var sheet by remember { mutableStateOf<LauncherSheet>(LauncherSheet.None) }
    var lastSheet by remember { mutableStateOf<LauncherSheet>(LauncherSheet.None) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var lastFolder by remember { mutableStateOf<HomeCell.FolderCell?>(null) }
    var pendingSearchFocus by remember { mutableStateOf(false) }

    fun showSheet(s: LauncherSheet) {
        if (s != LauncherSheet.None) lastSheet = s
        sheet = s
    }

    fun closeAll(animated: Boolean) {
        sheet = LauncherSheet.None
        openFolderId = null
        if (animated) drawer.animateTo(0f) else drawer.snapClosed()
    }

    drawer.onClose = {
        keyboard?.hide()
        focus.clearFocus()
        vm.setQuery("")
    }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                LauncherEvent.CloseAll -> closeAll(animated = true)
                LauncherEvent.Reset -> closeAll(animated = false)
            }
        }
    }

    // Swipe-down search: open the drawer, then focus the field once it is composed.
    LaunchedEffect(pendingSearchFocus) {
        if (!pendingSearchFocus) return@LaunchedEffect
        snapshotFlow { drawer.isOpen }.first { it }
        runCatching { searchFocus.requestFocus() }
        keyboard?.show()
        pendingSearchFocus = false
    }

    val launch: (AppEntry, Rect?) -> Unit = { entry, bounds -> vm.launch(entry, bounds, revealOptions(view, bounds)) }
    val appMenu: (AppEntry) -> Unit = { showSheet(LauncherSheet.AppActions(it)) }

    // Lowest priority first: Home never finishes on Back.
    BackHandler(enabled = true) {}
    BackHandler(enabled = drawer.isVisible) { drawer.animateTo(0f) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        drawer.heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val dragState = rememberDraggableState { dy -> drawer.dragBy(dy) }
        val dragModifier = Modifier.draggable(
            state = dragState,
            orientation = Orientation.Vertical,
            onDragStopped = { velocity ->
                val wasClosed = !drawer.isVisible
                drawer.settle(-velocity)
                if (wasClosed && velocity > SWIPE_DOWN_PX_S && settings.swipeDown == SwipeDownAction.SEARCH) {
                    drawer.animateTo(1f)
                    pendingSearchFocus = true
                }
            },
        )

        HomePage(
            home = home,
            settings = settings,
            loaded = loaded,
            repo = vm.repo,
            onOpen = launch,
            onAppMenu = appMenu,
            onOpenFolder = { id -> openFolderId = id },
            onFolderMenu = { id ->
                val f = home.grid.firstOrNull { it.id == id } as? HomeCell.FolderCell
                if (f != null) showSheet(LauncherSheet.FolderActions(f.id, f.name))
            },
            onHomeMenu = { showSheet(LauncherSheet.HomeMenu) },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Read only here (draw phase): dragging never recomposes the home page.
                    val p = drawer.progress
                    alpha = 1f - p
                    val s = 1f - 0.05f * p
                    scaleX = s
                    scaleY = s
                }
                .then(dragModifier),
        )

        if (drawer.isVisible) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = drawer.progress
                        alpha = p
                        translationY = (1f - p) * size.height * 0.10f
                    }
                    .background(Lr.colors.scrim)
                    .then(dragModifier),
            ) {
                DrawerPage(
                    model = drawerModel,
                    query = query,
                    loaded = loaded,
                    shape = settings.iconShape,
                    repo = vm.repo,
                    drawer = drawer,
                    searchFocus = searchFocus,
                    onQuery = vm::setQuery,
                    onOpen = launch,
                    onMenu = appMenu,
                )
            }
        }

        // ---- folder
        val folder = openFolderId?.let { id -> home.grid.firstOrNull { it.id == id } as? HomeCell.FolderCell }
        SideEffect { if (folder != null) lastFolder = folder }
        LaunchedEffect(openFolderId, folder == null) {
            // Dissolved while open. Checked against the store itself, which updates synchronously,
            // so a just-created folder isn't closed before the home model catches up.
            val id = openFolderId
            if (id != null && folder == null && vm.layout.value.folders().none { it.id == id }) openFolderId = null
        }
        FolderOverlay(
            folder = folder ?: lastFolder,
            visible = folder != null,
            repo = vm.repo,
            settings = settings,
            onOpen = launch,
            onAppMenu = appMenu,
            onRename = { id, name -> vm.renameFolder(id, name) },
            onDismiss = { openFolderId = null },
        )

        // ---- bottom sheet (content kept during the exit animation)
        LrSheet(visible = sheet != LauncherSheet.None, onDismiss = { sheet = LauncherSheet.None }) {
            when (val s = if (sheet == LauncherSheet.None) lastSheet else sheet) {
                is LauncherSheet.AppActions -> AppActionsContent(
                    entry = s.entry,
                    layout = layout,
                    onAddHome = { vm.addToHome(s.entry); sheet = LauncherSheet.None },
                    onToggleDock = { vm.toggleDock(s.entry); sheet = LauncherSheet.None },
                    onPickFolder = { showSheet(LauncherSheet.FolderPicker(s.entry)) },
                    onTakeOut = { vm.takeOutOfFolder(s.entry); sheet = LauncherSheet.None },
                    onRemove = { vm.removeFromHome(s.entry); sheet = LauncherSheet.None },
                    onInfo = { vm.openAppInfo(s.entry); sheet = LauncherSheet.None },
                )
                is LauncherSheet.FolderPicker -> FolderPickerContent(
                    entry = s.entry,
                    folders = layout.folders(),
                    onPick = { id -> vm.addToFolder(s.entry, id); sheet = LauncherSheet.None },
                    onNew = {
                        val id = vm.createFolder(s.entry)
                        sheet = LauncherSheet.None
                        if (id != null) openFolderId = id
                    },
                )
                is LauncherSheet.FolderActions -> FolderActionsContent(
                    name = s.name,
                    onOpen = { sheet = LauncherSheet.None; openFolderId = s.folderId },
                    onDissolve = { vm.dissolveFolder(s.folderId); sheet = LauncherSheet.None },
                )
                LauncherSheet.HomeMenu -> HomeMenuContent(
                    onCustomize = { showSheet(LauncherSheet.Settings) },
                    onWallpaper = { sheet = LauncherSheet.None; openWallpaperPicker(context) },
                    onCenter = launchIntent(context, CENTER_PACKAGE)?.let { intent ->
                        { sheet = LauncherSheet.None; context.startActivity(intent) }
                    },
                    onSystemSettings = { sheet = LauncherSheet.None; safeStart(context, Intent(Settings.ACTION_SETTINGS)) },
                )
                LauncherSheet.Settings -> SettingsContent(settings) { change -> vm.updateSettings(change) }
                LauncherSheet.None -> Unit
            }
        }
    }
}

/** Clip-reveal from the icon's bounds; the window manager animates it, not us. */
private fun revealOptions(view: View, bounds: Rect?) = bounds?.let {
    ActivityOptions.makeClipRevealAnimation(view, it.left, it.top, it.width(), it.height()).toBundle()
}

private fun launchIntent(context: Context, pkg: String): Intent? =
    context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

private fun openWallpaperPicker(context: Context) =
    safeStart(context, Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Fondo de pantalla"))

private fun safeStart(context: Context, intent: Intent) {
    try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        // Nothing handles it on this build: ignore rather than crash the home screen.
    }
}
