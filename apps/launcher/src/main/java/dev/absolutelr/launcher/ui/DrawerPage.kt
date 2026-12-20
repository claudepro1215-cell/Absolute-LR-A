package dev.absolutelr.launcher.ui

import android.graphics.Rect
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrSearchField
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.launcher.data.AppEntry
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.AppRow
import dev.absolutelr.launcher.data.DrawerIndex
import dev.absolutelr.launcher.data.DrawerModel
import dev.absolutelr.launcher.data.HeaderRow
import dev.absolutelr.launcher.data.IconShape
import kotlinx.coroutines.launch

private val DrawerIconSize = 52.dp
private const val DRAWER_COLUMNS = 5

@Composable
internal fun DrawerPage(
    model: DrawerModel<AppEntry>,
    query: String,
    loaded: Boolean,
    shape: IconShape,
    repo: AppRepository,
    drawer: DrawerController,
    searchFocus: FocusRequester,
    onQuery: (String) -> Unit,
    onOpen: (AppEntry, Rect?) -> Unit,
    onMenu: (AppEntry) -> Unit,
) {
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    var activeLetter by remember { mutableStateOf<Char?>(null) }
    LaunchedEffect(query) { grid.scrollToItem(0) }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))) {
        Spacer(Modifier.height(LrSpacing.m))
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .size(width = 36.dp, height = 4.dp)
                .background(Lr.colors.textTertiary, LrShapes.pill),
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(DRAWER_COLUMNS),
                state = grid,
                modifier = Modifier.fillMaxSize().nestedScroll(drawer.nestedScroll),
                contentPadding = PaddingValues(
                    start = LrSpacing.s,
                    end = if (model.index.isNotEmpty()) 28.dp else LrSpacing.s,
                    top = LrSpacing.s,
                    bottom = LrSpacing.l,
                ),
            ) {
                items(
                    model.rows,
                    key = { it.key },
                    span = { if (it is HeaderRow) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                    contentType = { if (it is HeaderRow) 1 else 0 },
                ) { row ->
                    when (row) {
                        is HeaderRow -> LrText(
                            row.letter.toString(),
                            style = Lr.type.label,
                            color = Lr.colors.textTertiary,
                            modifier = Modifier.padding(start = LrSpacing.m, top = LrSpacing.l, bottom = LrSpacing.xxs),
                        )
                        is AppRow -> AppTile(
                            row.value, repo, DrawerIconSize, shape, showLabel = true, labelShadow = false,
                            onOpen = onOpen, onLongPress = onMenu,
                        )
                    }
                }
                if (model.rows.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { DrawerEmptyState(loaded, query) }
                }
            }

            if (model.index.isNotEmpty()) {
                FastScroller(
                    index = model.index,
                    active = activeLetter,
                    onActive = { activeLetter = it },
                    onJump = { row -> scope.launch { grid.scrollToItem(row) } },
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
            activeLetter?.let { letter ->
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(88.dp)
                        .clip(LrShapes.large)
                        .background(Lr.colors.surface),
                    contentAlignment = Alignment.Center,
                ) { LrText(letter.toString(), style = Lr.type.numericLarge, color = Lr.colors.textPrimary) }
            }
        }

        LrSearchField(
            value = query,
            onValueChange = onQuery,
            placeholder = "Buscar apps",
            onSubmit = { model.rows.firstNotNullOfOrNull { (it as? AppRow<*>)?.value as? AppEntry }?.let { onOpen(it, null) } },
            focusRequester = searchFocus,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = LrSpacing.l, vertical = LrSpacing.m),
        )
    }
}

/** A–Z rail: touch or drag to jump. One haptic tick per letter change. */
@Composable
private fun FastScroller(
    index: List<Pair<Char, Int>>,
    active: Char?,
    onActive: (Char?) -> Unit,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(active)
    Column(
        modifier
            .fillMaxHeight()
            .width(28.dp)
            .padding(vertical = LrSpacing.l)
            .pointerInput(index) {
                fun select(y: Float) {
                    val hit = DrawerIndex.letterAt(index, y / size.height.coerceAtLeast(1)) ?: return
                    if (hit.first != current) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onActive(hit.first)
                    onJump(hit.second)
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    select(down.position.y)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        change.consume()
                        select(change.position.y)
                    }
                    onActive(null)
                }
            },
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        index.forEach { (letter, _) ->
            LrText(
                letter.toString(),
                style = Lr.type.caption,
                color = if (letter == active) Lr.colors.accent else Lr.colors.textTertiary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DrawerEmptyState(loaded: Boolean, query: String) {
    Column(
        Modifier.fillMaxWidth().padding(top = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LrIcon(LrIcons.Search, tint = Lr.colors.textTertiary, size = 28.dp)
        Spacer(Modifier.height(LrSpacing.m))
        LrText(
            when {
                !loaded -> "Cargando apps…"
                query.isNotBlank() -> "Sin resultados para “$query”"
                else -> "No hay apps para mostrar"
            },
            color = Lr.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

