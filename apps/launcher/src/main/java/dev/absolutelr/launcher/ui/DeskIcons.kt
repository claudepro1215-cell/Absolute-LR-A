package dev.absolutelr.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons

/** What the editor of the desktop and the icons of the floating column draw: the same grid, stroke and caps as [LrIcons]. */
internal object DeskIcons {
    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector = ImageVector.Builder("desk.$name", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.White), strokeLineWidth = 1.75f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block)
    }.build()

    private fun PathBuilder.line(vararg p: Float) { moveTo(p[0], p[1]); for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1]) }
    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) { moveTo(cx + r, cy); arcTo(r, r, 0f, true, true, cx - r, cy); arcTo(r, r, 0f, true, true, cx + r, cy); close() }
    private fun PathBuilder.box(l: Float, t: Float, r: Float, b: Float, k: Float) {
        moveTo(l + k, t); lineTo(r - k, t); arcTo(k, k, 0f, false, true, r, t + k); lineTo(r, b - k); arcTo(k, k, 0f, false, true, r - k, b)
        lineTo(l + k, b); arcTo(k, k, 0f, false, true, l, b - k); lineTo(l, t + k); arcTo(k, k, 0f, false, true, l + k, t); close()
    }

    // ---- tools
    val Undo by lazy { icon("undo") { line(8.5f, 5.5f, 4.5f, 9.5f, 8.5f, 13.5f); moveTo(4.5f, 9.5f); lineTo(14.5f, 9.5f); arcTo(4.75f, 4.75f, 0f, false, true, 14.5f, 19f); lineTo(9f, 19f) } }
    val Redo by lazy { icon("redo") { line(15.5f, 5.5f, 19.5f, 9.5f, 15.5f, 13.5f); moveTo(19.5f, 9.5f); lineTo(9.5f, 9.5f); arcTo(4.75f, 4.75f, 0f, false, false, 9.5f, 19f); lineTo(15f, 19f) } }
    val Lock by lazy { icon("lock") { box(5.5f, 10.5f, 18.5f, 20f, 2.2f); moveTo(8.2f, 10.5f); lineTo(8.2f, 7.8f); arcTo(3.8f, 3.8f, 0f, false, true, 15.8f, 7.8f); lineTo(15.8f, 10.5f) } }
    val Unlock by lazy { icon("unlock") { box(5.5f, 10.5f, 18.5f, 20f, 2.2f); moveTo(8.2f, 10.5f); lineTo(8.2f, 7.8f); arcTo(3.8f, 3.8f, 0f, false, true, 15.6f, 6.6f) } }
    val Minus by lazy { icon("minus") { line(5f, 12f, 19f, 12f) } }
    val Up by lazy { icon("up") { line(12f, 19f, 12f, 5f); line(6f, 11f, 12f, 5f, 18f, 11f) } }
    val Down by lazy { icon("down") { line(12f, 5f, 12f, 19f); line(6f, 13f, 12f, 19f, 18f, 13f) } }
    val Left by lazy { icon("left") { line(19f, 12f, 5f, 12f); line(11f, 6f, 5f, 12f, 11f, 18f) } }
    val Right by lazy { icon("right") { line(5f, 12f, 19f, 12f); line(13f, 6f, 19f, 12f, 13f, 18f) } }
    val Pencil by lazy { icon("pencil") { moveTo(5f, 19f); lineTo(6f, 15f); lineTo(15.8f, 5.2f); lineTo(18.8f, 8.2f); lineTo(9f, 18f); close(); line(13.6f, 7.4f, 16.6f, 10.4f) } }
    val All by lazy { icon("all") { box(4.5f, 4.5f, 19.5f, 19.5f, 3f); line(8.5f, 12.2f, 11.2f, 14.9f, 15.8f, 9.4f) } }
    val Margins by lazy { icon("margins") { box(3.8f, 3.8f, 20.2f, 20.2f, 3f); box(8f, 8f, 16f, 16f, 1.4f) } }
    val Flip by lazy { icon("flip") { box(4f, 4f, 20f, 20f, 3f); line(4f, 14.5f, 20f, 14.5f); line(9.8f, 9.8f, 12f, 7.6f, 14.2f, 9.8f) } }
    val AlignLeft by lazy { icon("alignleft") { line(4.5f, 4f, 4.5f, 20f); line(8.5f, 9f, 19.5f, 9f); line(8.5f, 15f, 15f, 15f) } }
    val AlignCenter by lazy { icon("aligncenter") { line(12f, 4f, 12f, 20f); line(6f, 9f, 18f, 9f); line(8.5f, 15f, 15.5f, 15f) } }
    val AlignRight by lazy { icon("alignright") { line(19.5f, 4f, 19.5f, 20f); line(4.5f, 9f, 15.5f, 9f); line(9f, 15f, 15.5f, 15f) } }
    val Handle by lazy { icon("handle") { line(6f, 9f, 18f, 9f); line(6f, 15f, 18f, 15f) } }

    // ---- drawings for an icon
    private val Phone by lazy { icon("phone") { moveTo(7.2f, 4.2f); lineTo(10f, 4.2f); lineTo(11.4f, 8.2f); lineTo(9.3f, 9.8f); arcTo(10.5f, 10.5f, 0f, false, false, 14.2f, 14.7f); lineTo(15.8f, 12.6f); lineTo(19.8f, 14f); lineTo(19.8f, 16.8f); arcTo(3f, 3f, 0f, false, true, 16.6f, 19.8f); arcTo(13.6f, 13.6f, 0f, false, true, 4.2f, 7.4f); arcTo(3f, 3f, 0f, false, true, 7.2f, 4.2f); close() } }
    private val Chat by lazy { icon("chat") { moveTo(7f, 4.8f); lineTo(17f, 4.8f); arcTo(3f, 3f, 0f, false, true, 20f, 7.8f); lineTo(20f, 13.4f); arcTo(3f, 3f, 0f, false, true, 17f, 16.4f); lineTo(11.4f, 16.4f); lineTo(7f, 20f); lineTo(7f, 16.4f); arcTo(3f, 3f, 0f, false, true, 4f, 13.4f); lineTo(4f, 7.8f); arcTo(3f, 3f, 0f, false, true, 7f, 4.8f); close() } }
    private val Mail by lazy { icon("mail") { box(3.8f, 5.8f, 20.2f, 18.2f, 2.4f); line(4.6f, 7.6f, 12f, 13f, 19.4f, 7.6f) } }
    private val Music by lazy { icon("music") { circle(7.4f, 17.2f, 2.4f); circle(16.6f, 15.4f, 2.4f); line(9.8f, 17.2f, 9.8f, 6.6f, 19f, 4.6f, 19f, 15.4f) } }
    private val Globe by lazy { icon("globe") { circle(12f, 12f, 8.3f); line(3.7f, 12f, 20.3f, 12f); moveTo(12f, 3.7f); arcTo(12f, 12f, 0f, false, true, 12f, 20.3f); arcTo(12f, 12f, 0f, false, true, 12f, 3.7f) } }
    private val Pin by lazy { icon("pin") { moveTo(12f, 20.5f); lineTo(6.9f, 13.6f); arcTo(6.4f, 6.4f, 0f, true, true, 17.1f, 13.6f); close(); circle(12f, 10f, 2.2f) } }
    private val Card by lazy { icon("card") { box(3.8f, 6f, 20.2f, 18f, 2.4f); line(3.8f, 10.2f, 20.2f, 10.2f); line(7.2f, 14.6f, 11f, 14.6f) } }
    private val Heart by lazy { icon("heart") { moveTo(12f, 19.6f); lineTo(5.2f, 12.6f); arcTo(4.1f, 4.1f, 0f, false, true, 11f, 6.9f); lineTo(12f, 8f); lineTo(13f, 6.9f); arcTo(4.1f, 4.1f, 0f, false, true, 18.8f, 12.6f); close() } }
    private val House by lazy { icon("house") { line(3.8f, 11.4f, 12f, 4.4f, 20.2f, 11.4f); line(6.2f, 9.6f, 6.2f, 19.6f, 17.8f, 19.6f, 17.8f, 9.6f); line(10f, 19.6f, 10f, 14.4f, 14f, 14.4f, 14f, 19.6f) } }
    private val Book by lazy { icon("book") { moveTo(12f, 6.8f); lineTo(9.6f, 5.4f); lineTo(4f, 5.4f); lineTo(4f, 17.8f); lineTo(9.6f, 17.8f); lineTo(12f, 19.4f); lineTo(14.4f, 17.8f); lineTo(20f, 17.8f); lineTo(20f, 5.4f); lineTo(14.4f, 5.4f); close(); line(12f, 6.8f, 12f, 19.4f) } }

    /** Name that is saved → name that is read, and the drawing. A saved name never changes. */
    val Drawings: Map<String, Pair<String, ImageVector>> by lazy {
        linkedMapOf(
            "hole" to ("Agujero negro" to LrIcons.Hole), "star" to ("Estrella" to LrIcons.Star), "phone" to ("Teléfono" to Phone), "chat" to ("Mensajes" to Chat), "mail" to ("Correo" to Mail),
            "globe" to ("Navegador" to Globe), "camera" to ("Cámara" to LrIcons.Camera), "image" to ("Fotos" to LrIcons.Image), "video" to ("Vídeo" to LrIcons.Video), "music" to ("Música" to Music),
            "gamepad" to ("Juegos" to LrIcons.Gamepad), "pin" to ("Mapa" to Pin), "card" to ("Pagos" to Card), "clock" to ("Reloj" to LrIcons.Clock), "alarm" to ("Alarma" to LrIcons.Alarm),
            "timer" to ("Cronómetro" to LrIcons.Timer), "folder" to ("Archivos" to LrIcons.Folder), "list" to ("Notas" to LrIcons.List), "book" to ("Libro" to Book), "search" to ("Buscar" to LrIcons.Search),
            "gear" to ("Ajustes" to LrIcons.Gear), "bolt" to ("Rayo" to LrIcons.Bolt), "pulse" to ("Pulso" to LrIcons.Pulse), "chip" to ("Chip" to LrIcons.Chip), "play" to ("Reproducir" to LrIcons.Play),
            "share" to ("Compartir" to LrIcons.Share), "person" to ("Persona" to LrIcons.Person), "heart" to ("Corazón" to Heart), "house" to ("Casa" to House), "grid" to ("Cuadrícula" to LrIcons.Grid),
        )
    }
}

private val Ring = Brush.verticalGradient(0f to Color(0xFFF5F6F8), 0.55f to Color(0xFFB4B9C3), 1f to Color(0xFF666B76))

/** One of the drawings as an icon: black, with a white ring around it, like the hole. */
@Composable
internal fun DrawnIcon(name: String, size: Dp, modifier: Modifier = Modifier) {
    val drawing = remember(name) { DeskIcons.Drawings[name]?.second ?: LrIcons.Hole }
    val shape = shapeFor(LocalIconShape.current, size)
    Box(modifier.size(size).clip(shape).background(Color(0xFF050506)).border(size * 0.03f, Ring, shape), contentAlignment = Alignment.Center) { LrIcon(drawing, tint = Space.Ice, size = size * 0.5f) }
}
