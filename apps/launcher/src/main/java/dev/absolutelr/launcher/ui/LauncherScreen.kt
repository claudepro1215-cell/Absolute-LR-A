package dev.absolutelr.launcher.ui

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.provider.AlarmClock
import android.text.format.DateFormat
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrButton
import dev.absolutelr.design.LrButtonStyle
import dev.absolutelr.design.LrCard
import dev.absolutelr.design.LrPalette
import dev.absolutelr.design.LrSearchField
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.LauncherEvent
import dev.absolutelr.launcher.LauncherViewModel
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HomeIconSize = 56.dp
private val DrawerIconSize = 52.dp
private const val HOME_COLUMNS = 4
private const val DRAWER_COLUMNS = 5

private val LabelShadow = Shadow(color = Color(0x99000000), offset = Offset(0f, 1f), blurRadius = 6f)

@Composable
fun LauncherScreen(vm: LauncherViewModel) {
    val results by vm.results.collectAsStateWithLifecycle()
    val pinned by vm.pinned.collectAsStateWithLifecycle()
    val pinnedKeys by vm.pinnedKeys.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    val drawer = remember { DrawerController(scope) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val view = LocalView.current
    var menuFor by remember { mutableStateOf<AppEntry?>(null) }

    drawer.onClose = {
        keyboard?.hide()
        focus.clearFocus()
        vm.setQuery("")
    }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                LauncherEvent.CloseDrawer -> {
                    menuFor = null
                    drawer.animateTo(0f)
                }
                LauncherEvent.Reset -> {
                    menuFor = null
                    drawer.snapClosed()
                }
            }
        }
    }

    val launch: (AppEntry, Rect?) -> Unit = { entry, bounds ->
        vm.launch(entry, bounds, revealOptions(view, bounds))
    }

    // Lowest priority: Home never finishes on Back.
    BackHandler(enabled = true) {}
    BackHandler(enabled = drawer.isVisible) { drawer.animateTo(0f) }
    BackHandler(enabled = menuFor != null) { menuFor = null }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        drawer.heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val dragState = rememberDraggableState { dy -> drawer.dragBy(dy) }
        val dragModifier = Modifier.draggable(
            state = dragState,
            orientation = Orientation.Vertical,
            onDragStopped = { velocity -> drawer.settle(-velocity) },
        )

        // ---- home page: wallpaper shows through
        HomePage(
            pinned = pinned,
            loaded = loaded,
            repo = vm.repo,
            onOpen = launch,
            onMenu = { menuFor = it },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = drawer.progress
                    alpha = 1f - p
                    val s = 1f - 0.05f * p
                    scaleX = s
                    scaleY = s
                }
                .then(dragModifier),
        )

        // ---- app drawer: composed only while visible, moved only in the draw phase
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
                    apps = results,
                    query = query,
                    repo = vm.repo,
                    drawer = drawer,
                    onQuery = vm::setQuery,
                    onOpen = launch,
                    onMenu = { menuFor = it },
                )
            }
        }

        menuFor?.let { entry ->
            AppMenu(
                entry = entry,
                pinned = entry.key in pinnedKeys,
                onTogglePin = { vm.togglePin(entry); menuFor = null },
                onInfo = { vm.openAppInfo(entry); menuFor = null },
                onDismiss = { menuFor = null },
            )
        }
    }
}

/** Clip-reveal from the icon's bounds; the window manager animates it, not us. */
private fun revealOptions(view: View, bounds: Rect?) = bounds?.let {
    ActivityOptions.makeClipRevealAnimation(view, it.left, it.top, it.width(), it.height()).toBundle()
}

// ===================================================================== home

@Composable
private fun HomePage(
    pinned: List<AppEntry>,
    loaded: Boolean,
    repo: AppRepository,
    onOpen: (AppEntry, Rect?) -> Unit,
    onMenu: (AppEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(
        modifier
            .background(
                Brush.verticalGradient(
                    0f to LrPalette.Graphite.copy(alpha = 0.40f),
                    0.28f to Color.Transparent,
                    0.62f to Color.Transparent,
                    1f to LrPalette.Graphite.copy(alpha = 0.55f),
                ),
            )
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(horizontal = LrSpacing.xl),
    ) {
        Spacer(Modifier.height(LrSpacing.xxl))
        Clock(onClick = { openAlarms(context) })
        Spacer(Modifier.weight(1f))

        if (loaded && pinned.isEmpty()) {
            LrText(
                "Deslizá hacia arriba para ver tus apps.\nMantené presionada una app para fijarla acá.",
                modifier = Modifier.fillMaxWidth().padding(bottom = LrSpacing.xl),
                style = Lr.type.body.copy(shadow = LabelShadow),
                color = Lr.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }

        pinned.chunked(HOME_COLUMNS).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { entry ->
                    AppIcon(entry, repo, HomeIconSize, onOpen, onMenu, labelShadow = true)
                }
                repeat(HOME_COLUMNS - row.size) { Spacer(Modifier.width(HomeIconSize + LrSpacing.l)) }
            }
        }

        Spacer(Modifier.height(LrSpacing.l))
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .size(width = 36.dp, height = 4.dp)
                .background(Lr.colors.textTertiary, LrShapes.pill),
        )
        Spacer(Modifier.height(LrSpacing.s))
    }
}

@Composable
private fun Clock(onClick: () -> Unit) {
    val context = LocalContext.current
    val now by produceState(initialValue = LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50L) // wake right after the minute flips
        }
    }
    val locale = remember { Locale.getDefault() }
    val timeFmt = remember(context) {
        DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", locale)
    }
    val dateFmt = remember { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale) }

    Column(Modifier.lrPressable(role = Role.Button, onClick = onClick)) {
        LrText(now.format(timeFmt), style = Lr.type.display.copy(shadow = LabelShadow))
        LrText(
            now.format(dateFmt).replaceFirstChar { it.titlecase(locale) },
            style = Lr.type.headline.copy(shadow = LabelShadow),
            color = Lr.colors.textSecondary,
        )
    }
}

private fun openAlarms(context: Context) {
    try {
        context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        // No clock app: tapping the clock just does nothing.
    }
}

// ===================================================================== drawer

@Composable
private fun DrawerPage(
    apps: List<AppEntry>,
    query: String,
    repo: AppRepository,
    drawer: DrawerController,
    onQuery: (String) -> Unit,
    onOpen: (AppEntry, Rect?) -> Unit,
    onMenu: (AppEntry) -> Unit,
) {
    val grid = rememberLazyGridState()
    LaunchedEffect(query) { grid.scrollToItem(0) }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))) {
        Spacer(Modifier.height(LrSpacing.m))
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .size(width = 36.dp, height = 4.dp)
                .background(Lr.colors.textTertiary, LrShapes.pill),
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(DRAWER_COLUMNS),
            state = grid,
            modifier = Modifier
                .weight(1f)
                .nestedScroll(drawer.nestedScroll),
            contentPadding = PaddingValues(horizontal = LrSpacing.m, vertical = LrSpacing.l),
        ) {
            items(apps, key = { it.key }, contentType = { 0 }) { entry ->
                AppIcon(entry, repo, DrawerIconSize, onOpen, onMenu, labelShadow = false)
            }
            if (apps.isEmpty() && query.isNotBlank()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LrText(
                        "Sin resultados para “$query”",
                        modifier = Modifier.padding(top = LrSpacing.xxl),
                        color = Lr.colors.textTertiary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        LrSearchField(
            value = query,
            onValueChange = onQuery,
            placeholder = "Buscar apps",
            onSubmit = { apps.firstOrNull()?.let { onOpen(it, null) } },
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = LrSpacing.l, vertical = LrSpacing.m),
        )
    }
}

// ===================================================================== shared

@Composable
private fun AppIcon(
    entry: AppEntry,
    repo: AppRepository,
    iconSize: Dp,
    onOpen: (AppEntry, Rect?) -> Unit,
    onMenu: (AppEntry) -> Unit,
    labelShadow: Boolean,
) {
    val px = with(LocalDensity.current) { iconSize.roundToPx() }
    val bitmap by produceState(initialValue = repo.cachedIcon(entry.key), entry.key, px) {
        if (value == null) value = repo.icon(entry, px)
    }
    // Coordinates are kept, not bounds: computing a Rect on every scroll frame would be waste.
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }

    Column(
        modifier = Modifier
            .width(iconSize + LrSpacing.l)
            .lrPressable(
                role = Role.Button,
                onLongClick = { onMenu(entry) },
                onClick = { onOpen(entry, coords[0]?.toRect()) },
            )
            .padding(vertical = LrSpacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(iconSize).onPlaced { coords[0] = it }) {
            bitmap?.let { Image(bitmap = it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
        }
        Spacer(Modifier.height(LrSpacing.xs + LrSpacing.xxs))
        LrText(
            entry.label,
            style = if (labelShadow) Lr.type.caption.copy(shadow = LabelShadow) else Lr.type.caption,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun LayoutCoordinates.toRect(): Rect? {
    if (!isAttached) return null
    val b = boundsInWindow()
    return Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
}

@Composable
private fun AppMenu(
    entry: AppEntry,
    pinned: Boolean,
    onTogglePin: () -> Unit,
    onInfo: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Lr.colors.scrim)
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
    ) {
        LrCard(
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(LrSpacing.l)
                .fillMaxWidth()
                .pointerInput(Unit) { detectTapGestures { } }, // taps on the card itself don't dismiss
        ) {
            LrText(entry.label, style = Lr.type.headline, maxLines = 1)
            if (entry.isWorkProfile) LrText("Perfil de trabajo", style = Lr.type.caption, color = Lr.colors.textTertiary)
            Spacer(Modifier.height(LrSpacing.l))
            LrButton(
                text = if (pinned) "Quitar de inicio" else "Fijar en inicio",
                onClick = onTogglePin,
                style = LrButtonStyle.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(LrSpacing.s))
            LrButton("Información de la app", onInfo, Modifier.fillMaxWidth())
            Spacer(Modifier.height(LrSpacing.s))
            LrButton("Cancelar", onDismiss, Modifier.fillMaxWidth(), style = LrButtonStyle.Quiet)
        }
    }
}
