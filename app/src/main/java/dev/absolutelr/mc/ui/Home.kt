package dev.absolutelr.mc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.absolutelr.mc.core.Loader
import dev.absolutelr.mc.core.controls.Layout
import dev.absolutelr.mc.describe
import dev.absolutelr.mc.design.Glyphs

/**
 * One instance, ready to play, over the mark at full size. The mark is not decoration: while something is being installed, its
 * diagonal fills with the real progress.
 */
@Composable
fun HomeScreen(s: State, launcher: Launcher, nav: Nav, wide: Boolean, play: () -> Unit) {
    val i = s.selected
    val hero = @Composable { modifier: Modifier ->
        Box(modifier.clipToBounds()) {
            Mark(
                Modifier.align(Alignment.TopEnd).offset(if (wide) 40.dp else 88.dp, if (wide) (-30).dp else 26.dp).size(if (wide) 300.dp else 330.dp),
                l = Color(0xFF10172A), z = Ink.accent, fold = Ink.accentDeep, progress = s.work?.fraction ?: 0f, empty = Color(0xFF151D3D),
            )
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
                Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Mark(Modifier.size(30.dp))
                    Txt("LZ Launcher", Type.head)
                }
                Gap(if (wide) 26.dp else 176.dp)
                Txt(i?.name ?: "Minecraft Java en tu teléfono", if (wide) Type.display.copy(fontSize = Type.display.fontSize * 0.84f, lineHeight = Type.display.lineHeight * 0.84f) else Type.display, lines = 2)
                Gap(4.dp)
                Txt(i?.describe() ?: "Elegí una versión y se baja de los servidores de Mojang.", color = Ink.soft)
                Gap(if (wide) 16.dp else 24.dp)
                val full = Modifier.fillMaxWidth()
                val work = s.work
                when {
                    work != null -> WorkPanel(work, full, launcher::cancel)
                    i == null -> MainButton("Crear instancia", full, Glyphs.ADD) { nav.go(Route.NEW) }
                    !s.installed -> MainButton("Instalar", full, Glyphs.IMPORT) { launcher.installSelected() }
                    else -> MainButton(if (s.player == null) "Jugar la demo" else "Jugar", full, Glyphs.PLAY, onClick = play)
                }
                if (i != null && s.player == null) { Gap(12.dp); Txt("Sin cuenta se abre la demo oficial de Mojang. Para el juego completo, entrá con la cuenta que lo compró.", Type.small, Ink.faint) }
            }
        }
    }
    val rest = @Composable { modifier: Modifier ->
        Column(modifier) {
            if (i != null) {
                s.sessions.firstOrNull { it.meta.instance.id == i.id && it.frames != null }?.let { r ->
                    Row(Modifier.fillMaxWidth().press { nav.section(Route.MEASURE) }.padding(bottom = 14.dp), Arrangement.spacedBy(14.dp)) {
                        Figure("%.0f".format(r.frames!!.averageFps), "FPS en la última sesión", Modifier.weight(1.15f))
                        Figure("%.0f".format(r.frames!!.low1Fps), "FPS en el 1 % más lento", Modifier.weight(1.15f))
                        Figure(r.peakMemoryMb?.let { "%.1f".format(it / 1024.0) } ?: "–", "GB de memoria", Modifier.weight(0.9f))
                    }
                }
                Line("Ajustes de la instancia", "Imagen, memoria y archivos", Glyphs.SETTINGS, "${i.scalePercent} %") { nav.go(Route.INSTANCE) }
                if (i.loader == Loader.FABRIC) {
                    Line("Shaders", s.shaders.firstOrNull { it.enabled }?.name ?: if (s.shaders.isEmpty()) "Ninguno instalado" else "Apagados", Glyphs.SHADERS) { nav.go(Route.SHADERS) }
                    Line("Mods", if (s.mods.isEmpty()) "Ninguno instalado" else "${s.mods.count { it.enabled }} encendidos de ${s.mods.size}", Glyphs.MODS) { nav.go(Route.MODS) }
                }
                Line("Controles", s.book.current.let { it.name + ", " + it.summary() }, Glyphs.CONTROLS) { nav.section(Route.CONTROLS) }
                val others = s.instances.filter { it.id != i.id }
                if (others.isNotEmpty()) {
                    Gap(Space.l); Txt("Cambiar de instancia", Type.head); Gap(4.dp)
                    for (o in others.take(4)) Line(o.name, o.describe()) { launcher.select(o) }
                    if (others.size > 4) Line("Ver las ${s.instances.size}") { nav.section(Route.LIBRARY) }
                }
            }
        }
    }
    val scroll = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
    if (wide) Row(scroll.padding(start = Space.edge, end = Space.edge, top = 6.dp, bottom = Space.l), Arrangement.spacedBy(Space.xl)) { hero(Modifier.weight(1.1f)); if (i != null) rest(Modifier.weight(1f).padding(top = 14.dp)) }
    else Column(scroll) { hero(Modifier.fillMaxWidth().padding(start = Space.edge, top = 8.dp).padding(end = Space.edge)); rest(Modifier.padding(horizontal = Space.edge, vertical = Space.l)) }
}

/** A profile in three words. */
fun Layout.summary(): String = when (move) {
    dev.absolutelr.mc.core.controls.MoveStyle.DPAD -> "flechas"
    dev.absolutelr.mc.core.controls.MoveStyle.STICK -> "joystick fijo"
    dev.absolutelr.mc.core.controls.MoveStyle.FREE_STICK -> "joystick libre"
} + if (aim == dev.absolutelr.mc.core.controls.Aim.TAP) " y tocar" else " y mira"
