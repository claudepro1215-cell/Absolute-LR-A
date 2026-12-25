package dev.absolutelr.mc.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.absolutelr.mc.core.JvmProfile
import dev.absolutelr.mc.core.LaunchPlanner
import dev.absolutelr.mc.core.Loader
import dev.absolutelr.mc.core.Renderer
import dev.absolutelr.mc.core.SurfaceMode
import dev.absolutelr.mc.core.VulkanDriver
import dev.absolutelr.mc.describe
import dev.absolutelr.mc.design.Glyphs

val rendererNames = mapOf(
    null to "Automático", Renderer.VULKAN to "Vulkan del juego", Renderer.MOBILEGLUES to "MobileGlues", Renderer.ZINK to "Zink", Renderer.NG_GL4ES to "NG-GL4ES", Renderer.GL4ES to "GL4ES",
)

private fun rendererNote(r: Renderer?, version: String) = when (r) {
    null -> "Usa " + rendererNames[LaunchPlanner.defaultRenderer(version, true)] + " en esta versión."
    Renderer.VULKAN -> "Sin traducción. Existe desde la 26.2."
    Renderer.MOBILEGLUES -> "Traduce OpenGL a OpenGL ES."
    Renderer.ZINK -> "Traduce OpenGL a Vulkan."
    Renderer.NG_GL4ES -> "Traduce OpenGL a OpenGL ES. Otra implementación, por si MobileGlues falla."
    Renderer.GL4ES -> "Para versiones viejas, hasta la 1.16."
}

/** The performance profile of an instance and the care of its files. */
@Composable
fun InstanceScreen(s: State, launcher: Launcher, nav: Nav) {
    val i = s.selected ?: return
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> -> if (uris.isNotEmpty()) launcher.import(i, "resourcepacks", uris) }
    var sure by remember { mutableStateOf(false) }
    val suggested = remember(i.id) { launcher.suggestedHeap(i) }
    // The slider moves here and is saved when the finger is lifted.
    var scale by remember(i.scalePercent) { mutableIntStateOf(i.scalePercent) }
    var heap by remember(i.heapMb, suggested) { mutableIntStateOf(i.heapMb ?: suggested) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding), Arrangement.spacedBy(Space.xl)) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
            Head(i.name, i.describe(), nav::back)
            s.work?.let { WorkPanel(it, Modifier.fillMaxWidth(), launcher::cancel) }
        }
        Section("Perfil de rendimiento", "Lo que cambia cuánto trabaja el teléfono.") {
            Slider("Resolución", "$scale %", scale.toFloat(), 40f..100f, 5f, "100 % es la de la pantalla. Bajarla le saca trabajo a la GPU.", onDone = { launcher.change(i.copy(scalePercent = it.toInt())) }) { scale = it.toInt() }
            Slider("Memoria de Java", "$heap MB", heap.toFloat(), 768f..6144f, 256f, if (i.heapMb == null) "Calculada para este teléfono. Más no es más rápido: le saca lugar al driver." else "Elegida por vos. La sugerida es $suggested MB.", onDone = { launcher.change(i.copy(heapMb = it.toInt())) }) { heap = it.toInt() }
            if (i.heapMb != null) Btn("Volver a la sugerida", glyph = Glyphs.RESTORE) { launcher.change(i.copy(heapMb = null)) }
        }
        Section("Imagen") {
            val renderers = rendererNames.keys.filter { it != Renderer.VULKAN || LaunchPlanner.hasVulkan(i.gameVersion) }
            Choice("Renderizador", renderers.map { it to rendererNames.getValue(it) }, i.renderer, rendererNote(i.renderer, i.gameVersion)) { launcher.change(i.copy(renderer = it)) }
            Choice("Driver Vulkan", listOf(VulkanDriver.SYSTEM to "Del teléfono", VulkanDriver.TURNIP to "Turnip"), i.driver, "Turnip es el driver abierto para GPU Adreno. Conviene probarlo si un shader cierra el juego.") { launcher.change(i.copy(driver = it)) }
        }
        Section("En prueba", "Cambios que todavía no demostraron ser mejores en tu teléfono. Jugá tres sesiones con cada opción y comparalas en Rendimiento.") {
            Choice("Salida de imagen", listOf(SurfaceMode.TEXTURE to "De referencia", SurfaceMode.SURFACE to "Directa"), i.surface, if (i.surface == SurfaceMode.SURFACE) "El cuadro va directo a la pantalla, sin pasar por el dibujo de Android." else "La que usa Fold Craft Launcher.") { launcher.change(i.copy(surface = it)) }
            Choice("Java", listOf(JvmProfile.REFERENCE to "De referencia", JvmProfile.LOW_PAUSE to "Pausas cortas"), i.jvm, if (i.jvm == JvmProfile.REFERENCE) "Los valores propios de Java." else "Recolector ZGC: menos tirones a cambio de más CPU. Desde la 1.20.5.") { launcher.change(i.copy(jvm = it)) }
        }
        Column {
            Txt("Contenido", Type.title)
            if (i.loader == Loader.FABRIC) {
                Line("Mods", "${s.mods.size}", Glyphs.MODS) { nav.go(Route.MODS) }
                Line("Shaders", s.shaders.firstOrNull { it.enabled }?.name ?: "Apagados", Glyphs.SHADERS) { nav.go(Route.SHADERS) }
            }
            Line("Agregar resource packs", "Archivos .zip", Glyphs.ADD) { picker.launch(arrayOf("*/*")) }
            Line("Revisar y reparar archivos", "Compara cada uno con el de Mojang", Glyphs.REPAIR) { launcher.installSelected(repair = true); nav.section(Route.HOME) }
        }
        Btn(if (sure) "Tocá otra vez: se borran también sus mundos" else "Borrar instancia", Modifier.fillMaxWidth(), Glyphs.TRASH, Tone.DANGER, s.work == null) { if (sure) { launcher.delete(i); nav.section(Route.HOME) } else sure = true }
    }
}
