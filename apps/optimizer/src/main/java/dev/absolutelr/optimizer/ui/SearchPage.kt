package dev.absolutelr.optimizer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.Slab
import dev.absolutelr.design.space.Space
import dev.absolutelr.design.space.SpaceIcons
import dev.absolutelr.engine.Door
import dev.absolutelr.engine.Finder
import dev.absolutelr.engine.Item
import dev.absolutelr.engine.Place
import dev.absolutelr.engine.Setting

/**
 * Everything in one place: what LR changes, with its control right there, and the screens of the phone. The best answer is the closest to the
 * thumb, just above what is being written.
 */
@Composable
fun SearchPage(layer: Layer) {
    val desk = LocalDesk.current
    val text = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    val keys = LocalSoftwareKeyboardController.current
    val routes by desk.engine.routes.collectAsStateWithLifecycle()
    val apps by desk.deck.apps.collectAsStateWithLifecycle()
    // the sections of LR are looked for as if they were doors
    val finder = remember(routes) { Finder(Page.all.map { Door("page.${it.name}", it.title, Place.SYSTEM, it.words.split(' ') + it.about, emptyList()) } + desk.engine.items.filter { (it !is Door || routes?.containsKey(it.id) != false) && (it !is Setting<*> || desk.engine.live(it).value.here) }) }
    val found by remember(finder) { derivedStateOf { finder.find(text.text.toString(), 18) } }
    val people by remember(apps) { derivedStateOf { val q = Finder.normalize(text.text.toString()); if (q.length < 2) emptyList() else apps.values.map { it to Finder.score(q, Finder.normalize(it.title), typos = false) + (if (it.system) 0 else 30) }.filter { it.second > 400 }.sortedByDescending { it.second }.take(5).map { it.first } } }
    val empty by remember { derivedStateOf { text.text.isBlank() } }
    val past by desk.engine.journal.all.collectAsStateWithLifecycle()
    // with nothing written: what was changed lately, and what is changed the most
    val usual = remember(past != null) { (past.orEmpty().map { it.setting } + USUAL).distinct().mapNotNull(desk.engine::item).filterIsInstance<Setting<*>>().take(4) }
    val shown: List<Item> = if (empty) usual else found
    val list = rememberLazyListState()
    LaunchedEffect(found) { list.scrollToItem(0) }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(Modifier.fillMaxSize().testTag("pagina.search")) {
        Bar("Buscar", desk.back, solid = true)
        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))) {
            Box(Modifier.weight(1f)) {
                LazyColumn(Modifier.fillMaxSize().testTag("resultados"), state = list, reverseLayout = true, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)) {
                    itemsIndexed(shown, key = { _, i -> i.id }) { n, i ->
                        val spot = remember { Spot() }
                        Slab(Modifier.spot(spot).animateItem(), depth = n) {
                            val page = Page.of(i.place)
                            if (i.id.startsWith("page.")) { val p = Page.valueOf(i.id.removePrefix("page.")); Go(p.title, p.about, p.icon, tag = "ir.${p.name.lowercase()}") { keys?.hide(); desk.go(p, spot.rect(), null) } }
                            else ItemRow(i, where = true, onTitle = if (page != null && i is Setting<*>) ({ keys?.hide(); desk.go(page, spot.rect(), i.id) }) else null)
                        }
                    }
                    if (people.isNotEmpty()) { itemsIndexed(people, key = { _, a -> "app ${a.pkg}" }) { n, a -> Slab(Modifier.animateItem(), depth = (n + 2).coerceAtMost(6)) { UseRow(a.pkg, a.pkg, null) } } }
                    if (empty && usual.isNotEmpty()) item("usual") { Heading("Lo que más se cambia") }
                    if (!empty && found.isEmpty() && people.isEmpty()) item("nothing") {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            LrText("Nada con ese nombre", style = Lr.type.headline)
                            Spacer(Modifier.height(4.dp))
                            LrText("Probá con otra palabra, o buscalo en ${desk.settings}.", color = Space.Titanium, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(14.dp))
                            WordButton("Abrir ${desk.settings}") { desk.engine.item("settings")?.let { desk.open(it.official) } }
                        }
                    }
                }
            }
            Row(
                Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp).fillMaxWidth().height(54.dp).clip(RoundedCornerShape(27.dp)).drawBehind {
                    drawRect(Space.Marine)
                    val w = 1.3.dp.toPx()
                    drawRoundRect(Brush.horizontalGradient(listOf(Space.Beam.copy(alpha = 0.4f), Space.Sky, Space.Beam.copy(alpha = 0.4f))), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(size.height / 2), style = Stroke(w))
                }.padding(start = 18.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LrIcon(SpaceIcons.Look, tint = Space.Sky, size = 21.dp)
                Spacer(Modifier.width(12.dp))
                BasicTextField(
                    text, Modifier.weight(1f).focusRequester(focus).testTag("escribir"), textStyle = Lr.type.body.copy(color = Space.Ice), cursorBrush = SolidColor(Space.Sky), lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), onKeyboardAction = { keys?.hide() },
                    decorator = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (text.text.isEmpty()) LrText("Memoria, WhatsApp, brillo…", color = Space.Dim, maxLines = 1); inner() } },
                )
                if (!empty) IconSpot(LrIcons.Close, "Borrar") { text.clearText() }
            }
        }
    }
}

private val USUAL = listOf("screen.brightness", "sound.media", "sound.mode", "screen.timeout")
