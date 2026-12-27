package dev.absolutelr.design.space

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** What LrIcons does not have: the same grid of 24, the same line. */
object SpaceIcons {
    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector = ImageVector.Builder("lr.space.$name", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.White), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block)
    }.build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) { moveTo(cx + r, cy); arcTo(r, r, 0f, true, true, cx - r, cy); arcTo(r, r, 0f, true, true, cx + r, cy); close() }

    val Sun by lazy {
        icon("sun") {
            circle(12f, 12f, 4.2f)
            moveTo(12f, 2.8f); lineTo(12f, 4.6f); moveTo(12f, 19.4f); lineTo(12f, 21.2f); moveTo(2.8f, 12f); lineTo(4.6f, 12f); moveTo(19.4f, 12f); lineTo(21.2f, 12f)
            moveTo(5.5f, 5.5f); lineTo(6.8f, 6.8f); moveTo(17.2f, 17.2f); lineTo(18.5f, 18.5f); moveTo(5.5f, 18.5f); lineTo(6.8f, 17.2f); moveTo(17.2f, 6.8f); lineTo(18.5f, 5.5f)
        }
    }
    val Speaker by lazy {
        icon("speaker") {
            moveTo(3.5f, 9.6f); lineTo(6.8f, 9.6f); lineTo(11f, 5.8f); lineTo(11f, 18.2f); lineTo(6.8f, 14.4f); lineTo(3.5f, 14.4f); close()
            moveTo(14.4f, 9.4f); arcTo(3.8f, 3.8f, 0f, false, true, 14.4f, 14.6f)
            moveTo(17f, 6.8f); arcTo(7.4f, 7.4f, 0f, false, true, 17f, 17.2f)
        }
    }
    val Waves by lazy {
        icon("waves") {
            moveTo(2.8f, 9.4f); arcTo(13f, 13f, 0f, false, true, 21.2f, 9.4f)
            moveTo(6f, 13f); arcTo(8.4f, 8.4f, 0f, false, true, 18f, 13f)
            moveTo(9.2f, 16.4f); arcTo(4f, 4f, 0f, false, true, 14.8f, 16.4f)
            moveTo(12f, 19.6f); lineTo(12f, 19.7f)
        }
    }
    val Cell by lazy {
        icon("cell") {
            moveTo(8.4f, 5f); lineTo(15.6f, 5f); arcTo(1.6f, 1.6f, 0f, false, true, 17.2f, 6.6f); lineTo(17.2f, 19.4f); arcTo(1.6f, 1.6f, 0f, false, true, 15.6f, 21f)
            lineTo(8.4f, 21f); arcTo(1.6f, 1.6f, 0f, false, true, 6.8f, 19.4f); lineTo(6.8f, 6.6f); arcTo(1.6f, 1.6f, 0f, false, true, 8.4f, 5f); close()
            moveTo(10.4f, 2.8f); lineTo(13.6f, 2.8f); moveTo(10f, 17f); lineTo(14f, 17f); moveTo(10f, 13.6f); lineTo(14f, 13.6f)
        }
    }
    val Squares by lazy {
        icon("squares") {
            fun PathBuilder.box(x: Float, y: Float) { moveTo(x, y); lineTo(x + 6.4f, y); lineTo(x + 6.4f, y + 6.4f); lineTo(x, y + 6.4f); close() }
            box(4f, 4f); box(13.6f, 4f); box(4f, 13.6f); circle(16.8f, 16.8f, 3.4f)
        }
    }
    val Shield by lazy {
        icon("shield") {
            moveTo(12f, 3f); lineTo(19f, 5.8f); lineTo(19f, 11.4f); curveTo(19f, 16f, 16f, 19.4f, 12f, 21f); curveTo(8f, 19.4f, 5f, 16f, 5f, 11.4f); lineTo(5f, 5.8f); close()
            moveTo(9f, 12f); lineTo(11.2f, 14.2f); lineTo(15.2f, 9.8f)
        }
    }
    val Handset by lazy {
        icon("handset") {
            moveTo(8.6f, 2.8f); lineTo(15.4f, 2.8f); arcTo(1.8f, 1.8f, 0f, false, true, 17.2f, 4.6f); lineTo(17.2f, 19.4f); arcTo(1.8f, 1.8f, 0f, false, true, 15.4f, 21.2f)
            lineTo(8.6f, 21.2f); arcTo(1.8f, 1.8f, 0f, false, true, 6.8f, 19.4f); lineTo(6.8f, 4.6f); arcTo(1.8f, 1.8f, 0f, false, true, 8.6f, 2.8f); close()
            moveTo(11f, 18.4f); lineTo(13f, 18.4f)
        }
    }
    /** It leaves LR. */
    val Out by lazy { icon("out") { moveTo(8f, 16f); lineTo(16f, 8f); moveTo(9.4f, 8f); lineTo(16f, 8f); lineTo(16f, 14.6f) } }
    val Back by lazy { icon("back") { moveTo(14.5f, 5.5f); lineTo(8f, 12f); lineTo(14.5f, 18.5f) } }
    val Undo by lazy { icon("undo") { moveTo(8.4f, 5.4f); lineTo(4.4f, 9.4f); lineTo(8.4f, 13.4f); moveTo(4.6f, 9.4f); lineTo(14.2f, 9.4f); arcTo(4.7f, 4.7f, 0f, false, true, 14.2f, 18.8f); lineTo(9.6f, 18.8f) } }
    val Trail by lazy { icon("trail") { circle(12f, 12f, 8.6f); moveTo(12f, 7.2f); lineTo(12f, 12.3f); lineTo(15.6f, 14.2f) } }
    val Look by lazy { icon("look") { circle(10.6f, 10.6f, 6.4f); moveTo(15.4f, 15.4f); lineTo(20f, 20f) } }
    val Map by lazy { icon("map") { circle(12f, 12f, 2.6f); moveTo(12f, 3f); lineTo(12f, 6.4f); moveTo(12f, 17.6f); lineTo(12f, 21f); moveTo(3f, 12f); lineTo(6.4f, 12f); moveTo(17.6f, 12f); lineTo(21f, 12f); circle(12f, 12f, 6.6f) } }
    val Play by lazy { icon("play") { moveTo(9f, 6.4f); lineTo(17.6f, 12f); lineTo(9f, 17.6f); close() } }
    val Gear by lazy {
        icon("gear") {
            circle(12f, 12f, 3.2f); circle(12f, 12f, 6.8f)
            moveTo(12f, 2.8f); lineTo(12f, 5.2f); moveTo(12f, 18.8f); lineTo(12f, 21.2f); moveTo(2.8f, 12f); lineTo(5.2f, 12f); moveTo(18.8f, 12f); lineTo(21.2f, 12f)
            moveTo(5.5f, 5.5f); lineTo(7.2f, 7.2f); moveTo(16.8f, 16.8f); lineTo(18.5f, 18.5f); moveTo(5.5f, 18.5f); lineTo(7.2f, 16.8f); moveTo(16.8f, 7.2f); lineTo(18.5f, 5.5f)
        }
    }
    /** What draws: light that goes in white and comes out in parts. */
    val Prism by lazy { icon("prism") { moveTo(12f, 4.4f); lineTo(19.4f, 17.6f); lineTo(4.6f, 17.6f); close(); moveTo(2.8f, 13.4f); lineTo(8.6f, 10.8f); moveTo(15.2f, 10.4f); lineTo(21.2f, 9f); moveTo(16.4f, 12.6f); lineTo(21.2f, 12.6f) } }
    val Wave by lazy { icon("wave") { moveTo(2.8f, 12f); curveTo(5f, 5.4f, 7.6f, 5.4f, 9.8f, 12f); curveTo(12f, 18.6f, 14.4f, 18.6f, 16.4f, 12f); curveTo(17.8f, 7.6f, 19.6f, 7.2f, 21.2f, 10.4f) } }
    val Disk by lazy {
        icon("disk") {
            moveTo(4.4f, 6.4f); curveTo(4.4f, 3.4f, 19.6f, 3.4f, 19.6f, 6.4f); curveTo(19.6f, 9.4f, 4.4f, 9.4f, 4.4f, 6.4f); close()
            moveTo(4.4f, 6.4f); lineTo(4.4f, 17.6f); curveTo(4.4f, 20.6f, 19.6f, 20.6f, 19.6f, 17.6f); lineTo(19.6f, 6.4f); moveTo(4.4f, 12f); curveTo(4.4f, 15f, 19.6f, 15f, 19.6f, 12f)
        }
    }
    val Loop by lazy { icon("loop") { moveTo(19.6f, 12f); arcTo(7.6f, 7.6f, 0f, false, true, 6f, 16.7f); moveTo(4.4f, 12f); arcTo(7.6f, 7.6f, 0f, false, true, 18f, 7.3f); moveTo(18.4f, 3.6f); lineTo(18.2f, 7.6f); lineTo(14.4f, 7.4f); moveTo(5.6f, 20.4f); lineTo(5.8f, 16.4f); lineTo(9.6f, 16.6f) } }
    val Scales by lazy { icon("scales") { moveTo(4.4f, 19.6f); lineTo(4.4f, 12.4f); moveTo(8.6f, 19.6f); lineTo(8.6f, 8.6f); moveTo(15.4f, 19.6f); lineTo(15.4f, 6.4f); moveTo(19.6f, 19.6f); lineTo(19.6f, 3.6f); moveTo(12f, 3.6f); lineTo(12f, 5.4f); moveTo(12f, 9f); lineTo(12f, 10.8f); moveTo(12f, 14.4f); lineTo(12f, 16.2f) } }
    val Lock by lazy { icon("lock") { moveTo(6.4f, 10.8f); lineTo(17.6f, 10.8f); lineTo(17.6f, 19.8f); lineTo(6.4f, 19.8f); close(); moveTo(8.6f, 10.8f); lineTo(8.6f, 8f); arcTo(3.4f, 3.4f, 0f, false, true, 15.4f, 8f); lineTo(15.4f, 10.8f) } }
    val Press by lazy { icon("press") { moveTo(4.6f, 12f); lineTo(19.4f, 12f); moveTo(12f, 3f); lineTo(12f, 8.8f); moveTo(9.3f, 6.2f); lineTo(12f, 8.9f); lineTo(14.7f, 6.2f); moveTo(12f, 21f); lineTo(12f, 15.2f); moveTo(9.3f, 17.8f); lineTo(12f, 15.1f); lineTo(14.7f, 17.8f) } }
    val Down by lazy { icon("down") { moveTo(6f, 9.4f); lineTo(12f, 15.4f); lineTo(18f, 9.4f) } }
}
