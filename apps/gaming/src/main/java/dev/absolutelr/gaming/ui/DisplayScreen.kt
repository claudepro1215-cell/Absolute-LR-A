package dev.absolutelr.gaming.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrShapes
import dev.absolutelr.gaming.data.Reach
import dev.absolutelr.gaming.data.VividConfig
import dev.absolutelr.gaming.profile.Change
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Result
import dev.absolutelr.gaming.vivid.Paint
import kotlin.math.roundToInt

/** How the screen looks while playing. The colours are the ones of the panel: nothing is painted over the game. */
@Composable
fun DisplayScreen(ui: Ui, o: Orders) {
    val v = ui.settings.vivid
    val paint = ui.paint
    val linked = Need.LINK in ui.allowed.have
    LaunchedEffect(linked) { if (paint == null && linked) o.colours() }
    Row(Modifier.fillMaxSize().padding(LocalEdges.current)) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Say("Display / Vivid", style = Type.place, lines = 1)
            Spacer(Modifier.height(6.dp))
            val possible = linked && paint != Paint.NONE
            Toggle("Vivid", v.on, { on -> o.vivid { it.copy(on = on) } }, detail = when { !linked -> "Colores más intensos en toda la pantalla. Necesita Shizuku"; paint == Paint.NONE -> Paint.NONE.about; v.on -> if (v.reach == Reach.GAME) "Se enciende al empezar a jugar y vuelve solo al terminar" else "Encendido en todo el teléfono"; else -> "Colores más intensos en toda la pantalla, sin oscurecerla" }, enabled = possible || v.on)
            if (paint?.dial != false) {
                var level by remember(v.level) { mutableFloatStateOf(v.level / 100f) }
                Group("Intensidad, ${(level * 100).roundToInt()} %", null) { Slide(level, { level = (it * 20).roundToInt() / 20f }, "Intensidad de Vivid", range = VividConfig.LEAST / 100f..1f, onDone = { o.vivid { it.copy(level = (level * 100).roundToInt()) } }) }
            }
            Group("Cuándo", if (v.reach == Reach.ALWAYS) "Después de reiniciar el teléfono, LR lo vuelve a comprobar cuando arranque Shizuku" else null) { Choice(Reach.entries.map { it to it.label }, v.reach, { r -> o.vivid { it.copy(reach = r) } }) }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Act(if (ui.trying) "Mirá la pantalla" else "Probar 6 segundos", o::tryVivid, enabled = possible && !ui.trying, weight = Weight.MAIN)
                Spacer(Modifier.width(12.dp))
                Say("Después vuelve a como estaba.", style = Type.small, color = Horizon.Titanium)
            }
            Head("Con qué se hace")
            Say(paint?.title ?: if (linked) "Preguntándole al teléfono" else "Se sabe cuando esté Shizuku", color = Horizon.Ice)
            Say(when (paint) { Paint.SCHEME -> "${paint.about} Para elegir la intensidad, entrá una vez a Ajustes de HyperOS › Pantalla › Esquema de colores › Ajustes avanzados y mové algo: desde ahí LR puede usar esos deslizadores."; null -> "LR usa los controles de color del propio panel: saturación y contraste, en vez de dibujar un filtro encima."; else -> paint.about }, style = Type.small, color = Horizon.Titanium)
            if (paint == Paint.EXPERT) Toggle("Usar el esquema Saturado en vez de los deslizadores", v.simple, { on -> o.vivid { it.copy(simple = on) } }, detail = "El que trae Xiaomi, sin intensidad")

            Head("Frecuencia de pantalla")
            Say("Tu pantalla puede ir a ${ui.rates.joinToString(", ")} Hz. Ahora está a ${ui.vitals.hz.value?.roundToInt() ?: "—"} Hz.")
            ui.answers[Change.REFRESH]?.let { (r, note) -> Say("La última vez que un modo pidió otra: ${note.replaceFirstChar(Char::lowercase)}.", style = Type.small, color = if (r == Result.DONE) Horizon.Titanium else Horizon.Warm) }
            Say("Cada modo pide la suya, y en Game Profiles se puede elegir otra para un juego. HyperOS tiene su propia lista por app y puede no hacer caso: por eso siempre se comprueba cuál quedó.", style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(30.dp))
        Column(Modifier.weight(0.92f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            val strength = if (paint == Paint.SCHEME || v.simple) 0.5f else v.level / 100f
            Box(Modifier.fillMaxWidth().weight(1f, fill = false).height(250.dp).border(1.dp, Horizon.Line, LrShapes.large).clip(LrShapes.large)) {
                Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Vista previa: a la izquierda, los colores de siempre; a la derecha, con Vivid" }) {
                    val half = size.width / 2
                    clipRect(right = half) { scene(null) }
                    clipRect(left = half) { scene(ColorMatrix().apply { setToSaturation(1f + 0.9f * strength) }) }
                    drawLine(Horizon.Ice, Offset(half, 0f), Offset(half, size.height), 1.5.dp.toPx())
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) { Say("Como está", style = Type.small, color = Horizon.Titanium, modifier = Modifier.weight(1f)); Say("Con Vivid, aproximado", style = Type.small, color = Horizon.Titanium) }
            Say("Es un dibujo: el resultado exacto depende del panel. Para verlo de verdad, usá «Probar».", style = Type.small, color = Horizon.Dim, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** A landscape made of the colours that games have the most: sky, leaves, earth, lava, skin. */
private fun DrawScope.scene(m: ColorMatrix?) {
    fun c(hex: Long): Color {
        val k = Color(hex); if (m == null) return k
        val v = m.values
        fun row(i: Int) = (v[i] * k.red + v[i + 1] * k.green + v[i + 2] * k.blue + v[i + 4] / 255f).coerceIn(0f, 1f)
        return Color(row(0), row(5), row(10))
    }
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(0f to c(0xFF4E78B8), 0.55f to c(0xFFE0A884), 0.62f to c(0xFFE8C49A)))
    drawCircle(Brush.radialGradient(listOf(c(0xFFFFE2B0), c(0x00FFD9A0)), Offset(w * 0.5f, h * 0.50f), h * 0.34f), h * 0.34f, Offset(w * 0.5f, h * 0.50f))
    fun hill(y: Float, a: Float, f: Float, p: Float, color: Color) {
        val path = Path().apply { moveTo(0f, h); lineTo(0f, y * h); var x = 0f; while (x <= w) { lineTo(x, (y + a * kotlin.math.sin(x / w * f + p)) * h); x += 6f }; lineTo(w, h); close() }
        drawPath(path, color)
    }
    hill(0.60f, 0.07f, 7f, 0.4f, c(0xFF7A6A92)); hill(0.68f, 0.05f, 9f, 2.1f, c(0xFF5E8A63)); hill(0.78f, 0.04f, 6f, 1.0f, c(0xFF3F7348)); hill(0.90f, 0.03f, 8f, 3.0f, c(0xFF6B4A35))
    for (i in 0..7) { val x = w * (0.06f + i * 0.125f); val y = h * (0.80f + 0.02f * (i % 3)); drawRect(c(0xFF5A3E2C), Offset(x - 2f, y - h * 0.03f), Size(4f, h * 0.05f)); drawCircle(c(if (i % 2 == 0) 0xFF4F9A54 else 0xFF7FAE4A), h * 0.045f, Offset(x, y - h * 0.06f)) }
    listOf(0xFFC4483C, 0xFFD88A3A, 0xFFD6C04A, 0xFF4F9E5E, 0xFF4A7FC0, 0xFF8A5AB0, 0xFFD6A48C, 0xFF8C8C8C).let { l -> val s = w / 2 / l.size; for (side in 0..1) l.forEachIndexed { i, k -> drawRect(c(k), Offset(side * w / 2 + i * s, h * 0.94f), Size(s + 1f, h * 0.06f)) } }
}
