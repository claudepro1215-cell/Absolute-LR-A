package dev.absolutelr.launcher.ui

import android.app.SearchManager
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIconButton
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.SearchModel
import dev.absolutelr.launcher.data.AppRepository
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.SearchPlace
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Search. By default the field sits on the keyboard and the results grow from it upwards, best first: the answer is next to the
 * thumb. With [SearchPlace.TOP], the usual way round.
 */
@Composable
internal fun SearchPane(
    results: () -> SearchModel, text: SearchText, settings: LauncherSettings, repo: AppRepository, drawer: DrawerController, focus: FocusRequester, actions: BoxActions, onClose: () -> Unit,
) {
    val search = results()
    val below = settings.searchPlace == SearchPlace.BOTTOM
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        // the keyboard comes up when the box is all but open: two animations at once stutter, and waiting for the very end is noticed
        snapshotFlow { drawer.progress > 0.9f }.first { it }
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
    val top = search.apps.firstOrNull()
    if (settings.searchAutoOpen) {
        LaunchedEffect(search.query, search.apps.size, top?.key) {
            if (search.query.trim().length < 2 || search.apps.size != 1 || top == null) return@LaunchedEffect
            delay(280) // time to finish the word: another letter starts this again
            // only if that is still what is written: the results may be the ones of the letter before
            if (text.now == search.query) actions.onOpen(top, null, true)
        }
    }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(results)
    val field = @Composable {
        Row(Modifier.fillMaxWidth().padding(horizontal = LrSpacing.m, vertical = LrSpacing.s), verticalAlignment = Alignment.CenterVertically) {
            LrIconButton(LrIcons.ChevronLeft, "Cerrar la búsqueda", onClose)
            Spacer(Modifier.width(4.dp))
            SearchField(text, "Buscar apps", Modifier.weight(1f), focus) {
                val wanted = text.now
                scope.launch { withTimeoutOrNull(1_500) { SearchText.answer(snapshotFlow { latest() }, wanted) }?.apps?.firstOrNull()?.let { actions.onOpen(it, null, true) } }
            }
        }
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))) {
        if (!below) field()
        Box(Modifier.weight(1f)) {
            if (search.query.isBlank()) Before(search, text, settings, repo, drawer, actions, below) else Results(search, settings, repo, drawer, actions, below)
        }
        if (below) field()
    }
}

/** Nothing written yet: what was searched and what was opened lately. */
@Composable
private fun Before(search: SearchModel, text: SearchText, settings: LauncherSettings, repo: AppRepository, drawer: DrawerController, actions: BoxActions, below: Boolean) {
    val m = marginsFor(settings)
    LazyColumn(Modifier.fillMaxSize().nestedScroll(drawer.nestedScroll), reverseLayout = below, contentPadding = PaddingValues(vertical = LrSpacing.s)) {
        if (settings.searchHistory && search.history.isNotEmpty()) item(key = "history") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = LrSpacing.l, vertical = LrSpacing.s),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                search.history.forEach { q ->
                    LrText(
                        q, style = Lr.type.label, color = Lr.colors.textSecondary,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Lr.colors.surface)
                            .lrPressable(role = Role.Button) { text.write(q) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
                LrText("Borrar", style = Lr.type.label, color = Lr.colors.accent, modifier = Modifier.lrPressable(role = Role.Button, onClick = actions.onClearHistory).padding(10.dp))
            }
        }
        items(search.recents.take(6), key = { it.key }, contentType = { "app" }) { e ->
            AppListRow(e, repo, listIcon(settings), { a, r -> actions.onOpen(a, r, true) }, actions.onMenu, Modifier.padding(start = m.start, end = LrSpacing.m), follow = true)
        }
    }
}

@Composable
private fun Results(search: SearchModel, settings: LauncherSettings, repo: AppRepository, drawer: DrawerController, actions: BoxActions, below: Boolean) {
    val context = LocalContext.current
    val m = marginsFor(settings)
    val top = search.apps.firstOrNull()
    // asked for once the word stops changing: with fast typing the best result changes with each letter
    val loaded by loadedFor(top?.key.orEmpty(), { null }) { top?.let { delay(140); actions.loadShortcuts(it) } }
    val shortcuts = loaded.orEmpty()
    val state = rememberLazyListState()
    val motion = LocalMotion.current
    LaunchedEffect(search.query) { state.scrollToItem(0) } // the best one is always in sight
    LazyColumn(Modifier.fillMaxSize().nestedScroll(drawer.nestedScroll), state, reverseLayout = below, contentPadding = PaddingValues(vertical = LrSpacing.s)) {
        if (top != null) item(key = "top", contentType = "top") {
            Column(Modifier.padding(start = m.start - 4.dp, end = LrSpacing.m).clip(RoundedCornerShape(22.dp)).background(Lr.colors.surface.copy(alpha = if (LocalFeel.current.solid) 1f else 0.72f))) {
                AppListRow(top, repo, listIcon(settings), { a, r -> actions.onOpen(a, r, true) }, actions.onMenu, follow = true)
                shortcuts.forEach { ShortcutRow(it, actions) }
                if (shortcuts.isNotEmpty()) Spacer(Modifier.height(LrSpacing.s))
            }
        }
        items(search.apps.drop(1), key = { it.key }, contentType = { "app" }) { e ->
            AppListRow(e, repo, listIcon(settings), { a, r -> actions.onOpen(a, r, true) }, actions.onMenu, Modifier.then(if (motion.reduced) Modifier else Modifier.animateItem(motion.quick(), motion.quick(), null)).padding(start = m.start, end = LrSpacing.m), follow = true)
        }
        if (top == null) item(key = "none") {
            LrText("Ninguna app se llama así", style = Lr.type.body, color = Lr.colors.textSecondary, modifier = Modifier.padding(horizontal = m.start + 16.dp, vertical = LrSpacing.m))
        }
        if (settings.searchActions) item(key = "actions", contentType = "actions") {
            val at = Actions(m.start + 16.dp, listIcon(settings))
            Column(Modifier.padding(vertical = LrSpacing.s)) {
                QuickAction(at, LrIcons.Search, "Buscar “${search.query.trim()}” en la web") {
                    safeStart(context, Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, search.query.trim()))
                }
                QuickAction(at, LrIcons.Grid, "Buscar en Play Store") {
                    safeStart(context, Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(search.query.trim()))))
                }
                if (search.query.trim().all { it.isDigit() || it in "+ -()" } && search.query.count { it.isDigit() } >= 3) {
                    QuickAction(at, LrIcons.Pulse, "Llamar a ${search.query.trim()}") {
                        safeStart(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(search.query.trim()))))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutRow(s: ShortcutInfo, actions: BoxActions) {
    val px = with(LocalDensity.current) { 24.dp.roundToPx() }
    val icon by loadedFor(s.`package` to s.id, { null }) { actions.shortcutIcon(s, px) }
    Row(
        Modifier.fillMaxWidth().lrPressable(role = Role.Button) { actions.onShortcut(s) }.padding(start = 24.dp, end = LrSpacing.l, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Image(it, null, Modifier.size(22.dp)) } ?: Spacer(Modifier.size(22.dp))
        Spacer(Modifier.width(30.dp))
        LrText((s.shortLabel ?: s.longLabel ?: "").toString(), style = Lr.type.body, color = Lr.colors.textSecondary, maxLines = 1)
    }
}

/** The column of the app icons, for what goes below them. */
private class Actions(val start: Dp, val icon: Dp)

@Composable
private fun QuickAction(at: Actions, icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().lrPressable(role = Role.Button, onClick = onClick).padding(start = at.start, end = LrSpacing.l, top = 13.dp, bottom = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(at.icon), contentAlignment = Alignment.Center) { LrIcon(icon, tint = Lr.colors.accent, size = 20.dp) }
        Spacer(Modifier.width(RowGap))
        LrText(label, style = Lr.type.body, maxLines = 1)
    }
}
