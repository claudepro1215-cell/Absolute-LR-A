package dev.absolutelr.system.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.LrIcons
import dev.absolutelr.system.data.Tile

/** The controls of the phone, in the drawing of LrIcons: 24 units, 1.75 stroke, round ends. */
object Glyphs {
    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector = ImageVector.Builder("lrs.$name", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.White), strokeLineWidth = 1.75f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block)
    }.build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx + r, cy); arcTo(r, r, 0f, true, true, cx - r, cy); arcTo(r, r, 0f, true, true, cx + r, cy); close()
    }
    private fun PathBuilder.box(l: Float, t: Float, r: Float, b: Float, k: Float) {
        moveTo(l + k, t); lineTo(r - k, t); arcTo(k, k, 0f, false, true, r, t + k); lineTo(r, b - k); arcTo(k, k, 0f, false, true, r - k, b)
        lineTo(l + k, b); arcTo(k, k, 0f, false, true, l, b - k); lineTo(l, t + k); arcTo(k, k, 0f, false, true, l + k, t); close()
    }
    private fun PathBuilder.line(vararg p: Float) { moveTo(p[0], p[1]); for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1]) }

    val Wifi by lazy {
        icon("wifi") {
            moveTo(3f, 9.6f); curveTo(8.2f, 4.8f, 15.8f, 4.8f, 21f, 9.6f)
            moveTo(6.2f, 13.1f); curveTo(9.6f, 10f, 14.4f, 10f, 17.8f, 13.1f)
            moveTo(9.3f, 16.4f); curveTo(10.9f, 15f, 13.1f, 15f, 14.7f, 16.4f)
            moveTo(12f, 19.3f); lineTo(12f, 19.4f)
        }
    }
    val Data by lazy { icon("data") { line(8f, 19.5f, 8f, 4.8f); line(4.4f, 8.4f, 8f, 4.8f, 11.6f, 8.4f); line(16f, 4.5f, 16f, 19.2f); line(12.4f, 15.6f, 16f, 19.2f, 19.6f, 15.6f) } }
    val Bluetooth by lazy { icon("bluetooth") { line(6.8f, 7.6f, 17f, 16.4f, 12f, 20.8f, 12f, 3.2f, 17f, 7.6f, 6.8f, 16.4f) } }
    val Torch by lazy {
        icon("torch") {
            line(7f, 3.5f, 17f, 3.5f, 17f, 6.4f); curveTo(17f, 8.4f, 14.6f, 9f, 14.6f, 11.2f); lineTo(14.6f, 19f); arcTo(1.5f, 1.5f, 0f, false, true, 13.1f, 20.5f); lineTo(10.9f, 20.5f)
            arcTo(1.5f, 1.5f, 0f, false, true, 9.4f, 19f); lineTo(9.4f, 11.2f); curveTo(9.4f, 9f, 7f, 8.4f, 7f, 6.4f); lineTo(7f, 3.5f)
            line(7f, 6.4f, 17f, 6.4f); line(12f, 12.4f, 12f, 14.6f)
        }
    }
    val Location by lazy { icon("location") { moveTo(12f, 21f); curveTo(8.4f, 16.6f, 5.6f, 13.4f, 5.6f, 9.7f); arcTo(6.4f, 6.4f, 0f, false, true, 18.4f, 9.7f); curveTo(18.4f, 13.4f, 15.6f, 16.6f, 12f, 21f); close(); circle(12f, 9.7f, 2.3f) } }
    val Moon by lazy { icon("moon") { moveTo(19.6f, 14.6f); arcTo(8f, 8f, 0f, true, true, 9.4f, 4.4f); arcTo(6.4f, 6.4f, 0f, false, false, 19.6f, 14.6f); close() } }
    val Bell by lazy {
        icon("bell") {
            moveTo(6.3f, 16.6f); lineTo(6.3f, 11f); arcTo(5.7f, 5.7f, 0f, false, true, 17.7f, 11f); lineTo(17.7f, 16.6f); lineTo(19.2f, 18f); lineTo(4.8f, 18f); close()
            moveTo(10.2f, 20.8f); lineTo(13.8f, 20.8f)
        }
    }
    val Mute by lazy {
        icon("mute") {
            moveTo(6.3f, 9.6f); lineTo(6.3f, 16.6f); lineTo(4.8f, 18f); lineTo(14.6f, 18f)
            moveTo(9f, 6.2f); arcTo(5.7f, 5.7f, 0f, false, true, 17.7f, 11f); lineTo(17.7f, 14.6f)
            line(4f, 4.4f, 20f, 20.4f); line(10.2f, 20.8f, 13.8f, 20.8f)
        }
    }
    val Buzz by lazy { icon("buzz") { box(8f, 4.5f, 16f, 19.5f, 2f); line(5f, 9f, 5f, 15f); line(19f, 9f, 19f, 15f); line(2.4f, 10.6f, 2.4f, 13.4f); line(21.6f, 10.6f, 21.6f, 13.4f) } }
    val Saver by lazy { icon("saver") { box(3.4f, 7.4f, 18.6f, 16.6f, 2.4f); line(21f, 10.8f, 21f, 13.2f); line(11f, 9.9f, 11f, 14.1f); line(8.9f, 12f, 13.1f, 12f) } }
    /** The performance mode of HyperOS: two arrow heads going up. */
    val Performance by lazy { icon("performance") { line(5.6f, 12f, 12f, 5.6f, 18.4f, 12f); line(5.6f, 18.6f, 12f, 12.2f, 18.4f, 18.6f) } }
    val Broom by lazy { icon("broom") { line(4f, 7f, 14f, 7f); line(4f, 12f, 11f, 12f); line(4f, 17f, 9f, 17f); line(14.4f, 13.4f, 20f, 19f); line(20f, 13.4f, 14.4f, 19f) } }
    val Panel by lazy { icon("panel") { box(4f, 4f, 10.4f, 10.4f, 2f); box(13.6f, 4f, 20f, 10.4f, 2f); box(4f, 13.6f, 10.4f, 20f, 2f); box(13.6f, 13.6f, 20f, 20f, 2f) } }
    val Plane by lazy {
        icon("plane") {
            moveTo(12f, 3f); curveTo(13.2f, 3f, 13.7f, 4.4f, 13.7f, 6f); lineTo(13.7f, 9.4f); lineTo(20.6f, 13.6f); lineTo(20.6f, 15.4f); lineTo(13.7f, 13.4f); lineTo(13.7f, 17.6f); lineTo(16f, 19.4f)
            lineTo(16f, 20.8f); lineTo(12f, 19.8f); lineTo(8f, 20.8f); lineTo(8f, 19.4f); lineTo(10.3f, 17.6f); lineTo(10.3f, 13.4f); lineTo(3.4f, 15.4f); lineTo(3.4f, 13.6f); lineTo(10.3f, 9.4f)
            lineTo(10.3f, 6f); curveTo(10.3f, 4.4f, 10.8f, 3f, 12f, 3f); close()
        }
    }
    val Nfc by lazy { icon("nfc") { box(3.6f, 3.6f, 20.4f, 20.4f, 4f); line(8.2f, 16.4f, 8.2f, 7.6f, 15.8f, 16.4f, 15.8f, 7.6f) } }
    val Dark by lazy { icon("dark") { circle(12f, 12f, 8.3f); moveTo(12f, 3.7f); lineTo(12f, 20.3f); moveTo(12f, 7f); arcTo(5f, 5f, 0f, false, true, 12f, 17f) } }
    val Hotspot by lazy {
        icon("hotspot") {
            circle(12f, 13f, 1.6f)
            moveTo(8.6f, 16.4f); arcTo(4.8f, 4.8f, 0f, true, true, 15.4f, 16.4f)
            moveTo(6f, 19f); arcTo(8.5f, 8.5f, 0f, true, true, 18f, 19f)
        }
    }
    val Shot by lazy { icon("shot") { line(4f, 8.4f, 4f, 4f, 8.4f, 4f); line(15.6f, 4f, 20f, 4f, 20f, 8.4f); line(20f, 15.6f, 20f, 20f, 15.6f, 20f); line(8.4f, 20f, 4f, 20f, 4f, 15.6f); circle(12f, 12f, 3f) } }
    val Record by lazy { icon("record") { circle(12f, 12f, 8.3f); circle(12f, 12f, 3.2f) } }
    val Lock by lazy { icon("lock") { box(5.4f, 10.6f, 18.6f, 20.4f, 2.4f); moveTo(8.3f, 10.4f); lineTo(8.3f, 7.4f); arcTo(3.7f, 3.7f, 0f, false, true, 15.7f, 7.4f); lineTo(15.7f, 10.4f); line(12f, 14.4f, 12f, 16.6f) } }
    val Sun by lazy {
        icon("sun") {
            circle(12f, 12f, 3.7f)
            line(12f, 3f, 12f, 4.6f); line(12f, 19.4f, 12f, 21f); line(3f, 12f, 4.6f, 12f); line(19.4f, 12f, 21f, 12f)
            line(5.7f, 5.7f, 6.8f, 6.8f); line(17.2f, 17.2f, 18.3f, 18.3f); line(5.7f, 18.3f, 6.8f, 17.2f); line(17.2f, 6.8f, 18.3f, 5.7f)
        }
    }
    val Volume by lazy {
        icon("volume") {
            line(3.8f, 9.6f, 7f, 9.6f, 11.6f, 5.6f, 11.6f, 18.4f, 7f, 14.4f, 3.8f, 14.4f); close()
            moveTo(15f, 9.2f); curveTo(16.6f, 10.8f, 16.6f, 13.2f, 15f, 14.8f); moveTo(17.8f, 6.6f); curveTo(20.8f, 9.6f, 20.8f, 14.4f, 17.8f, 17.4f)
        }
    }
    val Next by lazy { icon("next") { line(6f, 6f, 15.4f, 12f, 6f, 18f); close(); line(18.4f, 6f, 18.4f, 18f) } }
    val Previous by lazy { icon("previous") { line(18f, 6f, 8.6f, 12f, 18f, 18f); close(); line(5.6f, 6f, 5.6f, 18f) } }
    val Gear by lazy {
        icon("gear") {
            line(12f, 2.9f, 19.9f, 7.45f, 19.9f, 16.55f, 12f, 21.1f, 4.1f, 16.55f, 4.1f, 7.45f); close(); circle(12f, 12f, 3.2f)
        }
    }
    /** The mark of LR Optimizer: an open ring around another one. */
    val Optimizer by lazy { icon("optimizer") { moveTo(5.6f, 18.4f); arcTo(9f, 9f, 0f, true, true, 19.8f, 7.5f); circle(12f, 12f, 4.6f) } }
    /** Back to the panel that HyperOS has. */
    val Original by lazy { icon("original") { box(5f, 3.6f, 19f, 20.4f, 2.6f); line(12f, 7.4f, 12f, 14.8f); line(8.8f, 11.8f, 12f, 15f, 15.2f, 11.8f) } }

    fun of(t: Tile, detail: String = ""): ImageVector = when (t) {
        Tile.BLUETOOTH -> Bluetooth; Tile.TORCH -> Torch; Tile.LOCATION -> Location; Tile.ROTATION -> LrIcons.Rotate; Tile.QUIET -> Moon
        Tile.SOUND -> if (detail == "Silencio") Mute else if (detail == "Vibrar") Buzz else Bell
        Tile.SAVER -> Saver; Tile.PERFORMANCE -> Performance; Tile.PLANE -> Plane; Tile.NFC -> Nfc; Tile.DARK -> Dark; Tile.HOTSPOT -> Hotspot; Tile.SHOT -> Shot; Tile.LOCK -> Lock
        Tile.GAMING -> LrIcons.Gamepad; Tile.CENTER -> LrIcons.Pulse; Tile.OPTIMIZER -> Optimizer; Tile.SETTINGS -> Gear; Tile.RECORD -> Record
    }
}
