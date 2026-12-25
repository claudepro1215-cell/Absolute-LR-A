package dev.absolutelr.mc.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.absolutelr.mc.controls.ControlsActivity
import dev.absolutelr.mc.core.controls.Act
import dev.absolutelr.mc.core.controls.Layout
import dev.absolutelr.mc.core.controls.LayoutFile
import dev.absolutelr.mc.core.controls.MoveStyle
import dev.absolutelr.mc.core.controls.Placer
import dev.absolutelr.mc.core.controls.Screen
import dev.absolutelr.mc.design.Glyphs
import kotlin.math.max
import kotlin.math.min

/** The profiles, seen as they will be on the screen, and what can be done with the one in use. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlsScreen(s: State, launcher: Launcher) {
    val context = LocalContext.current
    val current = s.book.current
    var sure by remember(current.id) { mutableStateOf(false) }
    val screen = remember { context.resources.displayMetrics.let { Screen(max(it.widthPixels, it.heightPixels), min(it.widthPixels, it.heightPixels), it.density) } }
    fun open(l: Layout) = context.startActivity(ControlsActivity.intent(context, l))
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? -> if (u != null) launcher.importControls(u, screen, ::open) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u: Uri? -> if (u != null) launcher.exportControls(current, u) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                Head("Controles", current.name + ", " + current.summary())
                Preview(current, screen, Modifier.widthIn(max = 560.dp).fillMaxWidth().press(label = "Editar") { open(current) })
                MainButton("Editar y probar", Modifier.widthIn(max = 560.dp).fillMaxWidth(), Glyphs.EDIT) { open(current) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Btn("Duplicar", glyph = Glyphs.COPY) { launcher.controls { it.saveAs(current, current.name + " copia") } }
                    if (!current.fixed) Btn("Restaurar", glyph = Glyphs.RESTORE) { launcher.controls { it.restore(current.id) } }
                    Btn("Exportar", glyph = Glyphs.SHARE) { exporter.launch(current.name.replace(Regex("[^\\p{L}0-9 _-]"), "") + "." + LayoutFile.EXTENSION) }
                    if (s.book.canDelete(current.id)) Btn(if (sure) "Tocá otra vez" else "Borrar", glyph = Glyphs.TRASH, tone = Tone.DANGER) { if (sure) launcher.controls { it.delete(current.id) } else sure = true }
                }
                Txt("Perfiles", Type.title, modifier = Modifier.padding(top = Space.m))
            }
        }
        items(s.book.layouts, key = { it.id }) { l ->
            Line(l.name, if (l.base.id == l.id) l.base.about else "Basado en ${l.base.title.lowercase()}, ${l.summary()}", selected = l.id == current.id, value = if (l.fixed) "Fijo" else "") { launcher.controls { it.use(l.id) } }
        }
        item {
            Section("Traer de otro lado", "Un perfil de LZ Launcher, o el archivo options.txt de tu Minecraft Bedrock. Android no deja que una app lea la carpeta de otra: copialo primero a Descargas con un administrador de archivos o una computadora. Está en Android/data/com.mojang.minecraftpe/files/games/com.mojang/minecraftpe.", Modifier.padding(top = Space.xl)) {
                Btn("Elegir archivo", glyph = Glyphs.IMPORT, enabled = s.work == null) { importer.launch(arrayOf("*/*")) }
            }
        }
    }
}

/** The arrangement on a small screen with the proportions of this phone. */
@Composable
fun Preview(l: Layout, screen: Screen, modifier: Modifier) = Canvas(modifier.aspectRatio(screen.width.toFloat() / screen.height).clip(RoundedCornerShape(14.dp)).background(Ink.plate)) {
    val small = Screen(size.width.toInt(), size.height.toInt(), screen.density * size.width / screen.width)
    val line = Stroke(1.dp.toPx())
    drawLine(Ink.line, Offset(0f, size.height * 0.58f), Offset(size.width, size.height * 0.58f), 1.dp.toPx())
    val bar = Size(size.height * 0.92f, size.height * 0.105f)
    drawRect(Ink.line, Offset((size.width - bar.width) / 2, size.height - bar.height), bar, style = line)
    val face = Color(0xFF222C47); val rim = Color(0xFF46526F)
    fun plate(x: Float, y: Float, r: Float) {
        val at = Offset(x - r, y - r); val side = Size(r * 2, r * 2); val round = CornerRadius(r * 0.32f)
        drawRoundRect(face, at, side, round); drawRoundRect(rim, at, side, round, line)
    }
    fun glyph(d: String, x: Float, y: Float, r: Float) { val g = r * 1.12f; drawPath(Glyphs.path(d, x - g / 2, y - g / 2, g).asComposePath(), Ink.text, style = Stroke(max(1f, r * 0.13f))) }
    for (i in l.items) {
        if (!i.visible || !i.act.shows(true)) continue
        val x = Placer.x(i, l, small); val y = Placer.y(i, l, small); val r = Placer.radius(i, l, small)
        if (i.act != Act.MOVE) { plate(x, y, r); glyph(Glyphs.of(i.act), x, y, r); continue }
        if (l.move == MoveStyle.DPAD) {
            val t = r * 2 / 3
            for ((n, d) in listOf("M5 15L12 8L19 15", "M5 9L12 16L19 9", "M15 5L8 12L15 19", "M9 5L16 12L9 19", "M12 5L19 12L12 19L5 12Z").withIndex()) {
                val cx = x + when (n) { 2 -> -t; 3 -> t; else -> 0f }; val cy = y + when (n) { 0 -> -t; 1 -> t; else -> 0f }
                plate(cx, cy, t * 0.46f); glyph(d, cx, cy, t * 0.42f)
            }
        } else { drawCircle(face, r, Offset(x, y)); drawCircle(rim, r, Offset(x, y), style = line); drawCircle(Ink.accent, r * 0.42f, Offset(x, y)) }
    }
}
