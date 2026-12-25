package dev.absolutelr.mc.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.absolutelr.mc.core.Loader
import dev.absolutelr.mc.core.Pack
import dev.absolutelr.mc.describe
import dev.absolutelr.mc.design.Glyphs

val screenPadding = PaddingValues(start = Space.edge, end = Space.edge, top = 10.dp, bottom = Space.xl)

/** Every instance. Touching one makes it the one on the first screen. */
@Composable
fun LibraryScreen(s: State, launcher: Launcher, nav: Nav) = LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding) {
    item { Head("Biblioteca", if (s.instances.isEmpty()) "" else if (s.instances.size == 1) "1 instancia" else "${s.instances.size} instancias") { Btn("Nueva", glyph = Glyphs.ADD) { nav.go(Route.NEW) } } }
    if (s.instances.isEmpty()) item { Txt("Una instancia es un Minecraft aparte, con su versión, sus mundos y sus mods. Creá la primera con Nueva.", color = Ink.soft) }
    items(s.instances, key = { it.id }) { i ->
        val played = if (i.lastPlayed == 0L) "Sin jugar todavía" else "Jugada el " + java.text.SimpleDateFormat("d 'de' MMMM", java.util.Locale("es")).format(java.util.Date(i.lastPlayed))
        Line(i.name, i.describe() + "\n" + played, selected = i.id == s.selected?.id, onClick = { launcher.select(i); nav.section(Route.HOME) })
    }
}

/** The versions of Mojang and what goes with the chosen one. */
@Composable
fun NewScreen(s: State, launcher: Launcher, nav: Nav) {
    LaunchedEffect(Unit) { launcher.loadVersions() }
    var version by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("") }
    var fabric by rememberSaveable { mutableStateOf(false) }
    var pack by rememberSaveable { mutableStateOf(false) }
    val all = s.manifest?.versions.orEmpty()
    val shown = remember(all, s.settings.showSnapshots, filter) { all.filter { (it.type == "release" || (s.settings.showSnapshots && it.type == "snapshot")) && it.id.contains(filter.trim(), ignoreCase = true) } }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(start = Space.edge, end = Space.edge, top = 10.dp, bottom = Space.m)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                    Head("Nueva instancia", back = nav::back)
                    Choice("Mods", listOf(false to "Sin mods", true to "Fabric"), fabric, if (fabric) "Fabric carga mods como Sodium e Iris. Forge y NeoForge todavía no están." else "El juego tal como lo publica Mojang.") { fabric = it; if (!it) pack = false }
                    if (fabric) Switch("Sodium e Iris", pack, "Se bajan de Modrinth para esta versión. Iris permite usar shaders.") { pack = it }
                    Field(name, version?.let { "Nombre: Minecraft $it" } ?: "Nombre", onChange = { name = it.take(40) })
                    Txt("Versión", Type.head, modifier = Modifier.padding(top = Space.s))
                    Field(filter, "Buscar, por ejemplo 1.21", onChange = { filter = it.take(20) })
                    Switch("Mostrar snapshots", s.settings.showSnapshots) { launcher.change(s.settings.copy(showSnapshots = it)) }
                }
            }
            if (all.isNotEmpty() && shown.isEmpty()) item { Txt("Ninguna versión se llama así.", color = Ink.soft, modifier = Modifier.padding(vertical = Space.m)) }
            items(shown, key = { it.id }) { v -> Line(v.id, value = v.releaseTime.take(10), selected = v.id == version, onClick = { version = v.id }) }
        }
        // Always in sight: the list is long and the choice is made far from the top.
        val at = Modifier.fillMaxWidth().padding(horizontal = Space.edge, vertical = 10.dp)
        s.work?.let { WorkPanel(it, at, launcher::cancel) } ?: MainButton(version?.let { "Crear con la $it" } ?: "Elegí una versión", at, enabled = version != null) {
            version?.let { launcher.create(name.ifBlank { "Minecraft $it" }, it, fabric, pack) { nav.section(Route.HOME) } }
        }
    }
}

// ---- Mods and shaders ----

@Composable
private fun rememberPick(launcher: Launcher, s: State, folder: String): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> -> s.selected?.let { if (uris.isNotEmpty()) launcher.import(it, folder, uris) } }
    return { picker.launch(arrayOf("*/*")) }
}

@Composable
private fun PackLine(p: Pack, on: Boolean, about: String, launcher: Launcher, onClick: () -> Unit) {
    var sure by remember(p.file) { mutableStateOf(false) }
    Line(
        p.name, if (sure) "Tocá otra vez el tacho para borrarlo" else about, detailColor = if (sure) Ink.error else Ink.soft,
        end = {
            IconBtn(Glyphs.TRASH, "Borrar ${p.name}", color = if (sure) Ink.error else Ink.faint) { if (sure) launcher.deletePack(p) else sure = true }
            SwitchMark(on)
        },
        onClick = onClick,
    )
}

@Composable
fun ModsScreen(s: State, launcher: Launcher, nav: Nav) {
    val pick = rememberPick(launcher, s, "mods")
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                Head("Mods", s.selected?.name.orEmpty(), nav::back)
                s.work?.let { WorkPanel(it, Modifier.fillMaxWidth(), launcher::cancel) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Btn("Agregar", glyph = Glyphs.ADD, enabled = s.work == null, onClick = pick)
                    Btn("Sodium e Iris", glyph = Glyphs.IMPORT, enabled = s.work == null) { launcher.addPerformancePackToSelected() }
                }
                Txt("Un mod apagado queda guardado y Fabric no lo carga. El botón de Sodium e Iris los instala o los actualiza.", Type.small, Ink.faint)
            }
        }
        if (s.mods.isEmpty()) item { Txt("Todavía no hay mods.", color = Ink.soft, modifier = Modifier.padding(top = Space.m)) }
        items(s.mods, key = { it.file.path }) { p -> PackLine(p, p.enabled, "%.1f MB".format(p.sizeMb), launcher) { launcher.setMod(p, !p.enabled) } }
    }
}

@Composable
fun ShadersScreen(s: State, launcher: Launcher, nav: Nav) {
    val pick = rememberPick(launcher, s, "shaderpacks")
    val i = s.selected
    val iris = s.mods.any { it.enabled && it.name.startsWith("iris", ignoreCase = true) }
    // What the last sessions proved about each pack: that Iris turned it off, or that it was played with.
    val seen = remember(s.sessions, i?.id) {
        s.sessions.filter { it.meta.instance.id == i?.id }.mapNotNull { r -> r.meta.packs.firstOrNull { it.startsWith("shader: ") }?.let { it.removePrefix("shader: ").removeSuffix(".zip") to r } }.distinctBy { it.first }.toMap()
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                Head("Shaders", i?.name.orEmpty(), nav::back)
                s.work?.let { WorkPanel(it, Modifier.fillMaxWidth(), launcher::cancel) }
                if (i?.loader == Loader.FABRIC && !iris) Plate {
                    Txt("Falta Iris", Type.strong, Ink.warn)
                    Txt("Es el mod que dibuja los shaders. Sin él los packs no hacen nada.", Type.small, Ink.soft)
                    Btn("Instalar Sodium e Iris", glyph = Glyphs.IMPORT, enabled = s.work == null) { launcher.addPerformancePackToSelected() }
                }
                Btn("Agregar un pack", glyph = Glyphs.ADD, enabled = s.work == null, onClick = pick)
            }
        }
        if (s.shaders.isEmpty()) item { Txt("Todavía no hay packs. Se agregan como archivo .zip, sin descomprimir.", color = Ink.soft, modifier = Modifier.padding(top = Space.m)) }
        items(s.shaders, key = { it.file.path }) { p ->
            val r = seen[p.name]
            val about = when {
                r == null -> "Sin probar en esta instancia"
                r.meta.shaderProblem != null -> "Iris lo apagó la última vez: ${r.meta.shaderProblem}"
                "worldJoined" in r.meta.milestones && r.frames != null -> "Jugado: ${"%.0f".format(r.frames!!.averageFps)} FPS de promedio"
                else -> "Se cargó, pero no se llegó a entrar a un mundo"
            }
            PackLine(p, p.enabled, about, launcher) { launcher.useShader(if (p.enabled) null else p) }
        }
    }
}
