package dev.absolutelr.gaming.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrIconButton
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.lrPressable
import dev.absolutelr.gaming.library.Game

/** The games, each one with its own profile. The chosen one goes to the core of the hole; what it does differently, at the right. */
@Composable
fun LibraryScreen(ui: Ui, o: Orders) {
    val edges = LocalEdges.current
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val start = edges.calculateStartPadding(LocalLayoutDirection.current)
        val pose = Place.LIBRARY.poseOn(maxWidth, start - RailWidth - 14.dp)
        val icon = maxHeight * pose.shadow * 1.24f
        val column = libraryColumn(maxWidth)
        val under = maxHeight * 0.505f
        val chosen = ui.chosen
        chosen?.let { g -> GameIcon(g.pkg, g.label, icon, Modifier.offset(maxWidth * pose.cx - icon / 2, maxHeight * pose.cy - icon / 2)) }
        Row(Modifier.fillMaxSize().padding(start = start, end = edges.calculateEndPadding(LocalLayoutDirection.current))) {
            Column(Modifier.width(column).fillMaxHeight().padding(end = 24.dp, bottom = 12.dp)) {
                Spacer(Modifier.height(under))
                Detail(ui, o, editing) { editing = !editing }
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(top = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Say(if (editing && chosen != null) "Perfil de ${chosen.label}" else "Game Profiles", style = Type.place, modifier = Modifier.weight(1f), lines = 1)
                    if (editing) Act("Listo", { editing = false }, weight = Weight.MAIN) else Act("Agregar", { adding = true }, icon = LrIcons.Plus)
                }
                Spacer(Modifier.height(8.dp))
                val games = ui.games
                when {
                    editing && chosen != null -> GameEditor(ui, o, chosen)
                    games == null -> Say("Buscando los juegos instalados", color = Horizon.Titanium)
                    games.isEmpty() -> Column {
                        Say("Android no encontró juegos", style = Type.title)
                        Say("Algunos juegos no se declaran como tales. Tocá Agregar y elegilos de la lista de apps.", color = Horizon.Titanium)
                    }
                    else -> LazyVerticalGrid(GridCells.Adaptive(150.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
                        val most = games.maxOf { it.used ?: 0L }.coerceAtLeast(1L)
                        items(games, key = { it.pkg }) { g -> val own = ui.configs[g.pkg]?.tweaks?.count ?: 0; Card(g, ui.profileOf(g.pkg).name + if (own > 0) " +$own" else "", g.pkg == chosen?.pkg, (g.used ?: 0L).toFloat() / most, { o.choose(g) }) }
                    }
                }
            }
        }
        AnimatedVisibility(adding, enter = fadeIn(), exit = fadeOut()) { Adding(ui.others, { o.add(it) }, { adding = false }) }
    }
}

private val CardShape = RoundedCornerShape(topStart = 44.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp)

/** A game. The light at its base is how much it is played, against the most played one. */
@Composable
private fun Card(g: Game, profile: String, on: Boolean, share: Float, onClick: () -> Unit) {
    val lit by animateFloatAsState(if (on) 1f else 0f, spring(0.9f, 300f), label = "card")
    Column(
        Modifier.fillMaxWidth().height(132.dp).semantics(mergeDescendants = true) { selected = on }.lrPressable(role = Role.Button, onClick = onClick).clip(CardShape)
            .drawBehind {
                drawRect(Horizon.Coal.copy(alpha = 0.82f))
                val c = Offset(36.dp.toPx(), 36.dp.toPx())
                drawCircle(Brush.radialGradient(listOf(Horizon.Crimson.copy(alpha = 0.30f + 0.45f * lit), Color.Transparent), c, 130.dp.toPx()), 130.dp.toPx(), c)
                if (lit > 0f) photon(c, 27.dp.toPx() * (1.25f - 0.25f * lit), 2.2.dp.toPx(), -50f, lit)
                val y = size.height - 1.5.dp.toPx()
                if (share > 0.01f) drawLine(Brush.horizontalGradient(listOf(Horizon.Crimson, Horizon.Flare), 0f, size.width), Offset(0f, y), Offset(size.width * share, y), 3.dp.toPx())
            }.padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        GameIcon(g.pkg, g.label, 44.dp)
        Column {
            Say(g.label, style = Type.label, lines = 1)
            Say(listOfNotNull(profile, g.used?.let { span(it / 1000) }).joinToString(", "), style = Type.small, color = Horizon.Titanium, lines = 1)
        }
    }
}

@Composable
private fun ColumnScope.Detail(ui: Ui, o: Orders, editing: Boolean, onEdit: () -> Unit) {
    val g = ui.chosen ?: return
    val mine = ui.heads.filter { it.pkg == g.pkg }
    val (mode, why) = ui.modeOf(g.pkg)
    Say(g.label, style = Type.title, lines = 1)
    Say(listOfNotNull(g.last?.let { "Jugado ${ago(it)}" }, if (mine.isNotEmpty()) (if (mine.size == 1) "1 sesión medida" else "${mine.size} sesiones medidas") else null).joinToString(", ").ifEmpty { "Todavía sin sesiones" }, style = Type.small, color = Horizon.Titanium, lines = 1)
    Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
        Say(mode.name, style = Type.label, color = Horizon.Flare, lines = 1)
        Say(why ?: if (mode.experimental) "Experimental: alto consumo" else if (ui.configs[g.pkg]?.profile != null) "Lo fijaste vos" else "El modo general", style = Type.small, color = if (mode.experimental) Horizon.Alarm else Horizon.Titanium, lines = 3)
    }
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Act("Iniciar", o::start, weight = Weight.MAIN)
        Spacer(Modifier.width(4.dp))
        LrIconButton(if (editing) LrIcons.Close else LrIcons.Sliders, if (editing) "Volver a los juegos" else "Configurar este juego", onEdit, tint = if (editing) Horizon.Flare else Horizon.Titanium)
        if (mine.isNotEmpty()) LrIconButton(LrIcons.Pulse, "Ver sus sesiones", { o.open(mine.first().id); o.go(Place.SESSIONS) }, tint = Horizon.Titanium)
    }
}

@Composable
private fun Adding(others: List<Game>, onAdd: (Game) -> Unit, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Horizon.Void.copy(alpha = 0.8f)).pointerInput(Unit) { detectTapGestures { onClose() } }, contentAlignment = Alignment.Center) {
        Slab(Modifier.width(440.dp).fillMaxHeight().padding(vertical = 18.dp).pointerInput(Unit) { detectTapGestures { } }) {
            Column(Modifier.padding(start = 22.dp, end = 10.dp, top = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Say("Agregar a la biblioteca", style = Type.title, modifier = Modifier.weight(1f)); LrIconButton(LrIcons.Close, "Cerrar", onClose, tint = Horizon.Titanium) }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(others, key = { it.pkg }) { g ->
                        Row(Modifier.fillMaxWidth().lrPressable(role = Role.Button) { onAdd(g) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            GameIcon(g.pkg, g.label, 36.dp); Spacer(Modifier.width(14.dp)); Say(g.label, lines = 1, modifier = Modifier.weight(1f)); Say("Agregar", style = Type.label, color = Horizon.Flare, modifier = Modifier.padding(end = 14.dp))
                        }
                    }
                }
            }
        }
    }
}
