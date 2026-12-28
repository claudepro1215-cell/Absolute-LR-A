package dev.absolutelr.gaming.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** What the shared set of LR does not have. Same grid and same stroke. */
object Glyphs {
    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector = ImageVector.Builder("lrg.$name", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.White), strokeLineWidth = 1.75f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block)
    }.build()

    private fun PathBuilder.circle(x: Float, y: Float, r: Float) { moveTo(x + r, y); arcTo(r, r, 0f, true, true, x - r, y); arcTo(r, r, 0f, true, true, x + r, y); close() }
    private fun PathBuilder.rect(l: Float, t: Float, r: Float, b: Float, q: Float) {
        moveTo(l + q, t); lineTo(r - q, t); arcTo(q, q, 0f, false, true, r, t + q); lineTo(r, b - q); arcTo(q, q, 0f, false, true, r - q, b); lineTo(l + q, b); arcTo(q, q, 0f, false, true, l, b - q); lineTo(l, t + q); arcTo(q, q, 0f, false, true, l + q, t); close()
    }
    private fun PathBuilder.line(a: Float, b: Float, c: Float, d: Float) { moveTo(a, b); lineTo(c, d) }

    /** The hole itself: its core, and the disk that crosses in front. */
    val Hole by lazy { icon("hole") { circle(12f, 12f, 4.6f); moveTo(2.5f, 12.6f); curveTo(4f, 16.4f, 20f, 16.4f, 21.5f, 12.6f); moveTo(5.2f, 9.6f); curveTo(6.6f, 4.6f, 17.4f, 4.6f, 18.8f, 9.6f) } }
    /** Something that falls around a body: a path, and where it is going. */
    val Orbit by lazy { icon("orbit") { circle(9.4f, 14.2f, 3.5f); moveTo(20.8f, 3.2f); curveTo(21.2f, 12.4f, 17.6f, 20.8f, 9.6f, 21f); curveTo(5.2f, 21.1f, 2.4f, 17.8f, 2.8f, 13.6f); curveTo(3.2f, 9.8f, 6f, 7.4f, 9.4f, 7.4f) } }
    val Moon by lazy { icon("moon") { moveTo(19.5f, 14.2f); arcTo(8f, 8f, 0f, true, true, 9.8f, 4.5f); arcTo(6.6f, 6.6f, 0f, false, false, 19.5f, 14.2f); close() } }
    val Sun by lazy { icon("sun") { circle(12f, 12f, 3.8f); line(12f, 2.8f, 12f, 4.8f); line(12f, 19.2f, 12f, 21.2f); line(2.8f, 12f, 4.8f, 12f); line(19.2f, 12f, 21.2f, 12f); line(5.5f, 5.5f, 6.9f, 6.9f); line(17.1f, 17.1f, 18.5f, 18.5f); line(18.5f, 5.5f, 17.1f, 6.9f); line(6.9f, 17.1f, 5.5f, 18.5f) } }
    val Landscape by lazy { icon("landscape") { rect(3f, 7f, 21f, 17f, 2f); line(6.2f, 10.6f, 6.2f, 13.4f) } }
    val NoTouch by lazy { icon("notouch") { rect(3f, 6f, 21f, 18f, 2f); circle(12f, 12f, 2.2f); line(8f, 16f, 16f, 8f) } }
    val Edges by lazy { icon("edges") { line(4f, 5f, 4f, 19f); line(20f, 5f, 20f, 19f); line(8.5f, 12f, 11f, 9.5f); line(8.5f, 12f, 11f, 14.5f); line(15.5f, 12f, 13f, 9.5f); line(15.5f, 12f, 13f, 14.5f) } }
    val Shot by lazy { icon("shot") { moveTo(4f, 8.5f); lineTo(4f, 6f); arcTo(2f, 2f, 0f, false, true, 6f, 4f); lineTo(8.5f, 4f); moveTo(15.5f, 4f); lineTo(18f, 4f); arcTo(2f, 2f, 0f, false, true, 20f, 6f); lineTo(20f, 8.5f); moveTo(20f, 15.5f); lineTo(20f, 18f); arcTo(2f, 2f, 0f, false, true, 18f, 20f); lineTo(15.5f, 20f); moveTo(8.5f, 20f); lineTo(6f, 20f); arcTo(2f, 2f, 0f, false, true, 4f, 18f); lineTo(4f, 15.5f); circle(12f, 12f, 3.2f) } }
    val Record by lazy { icon("record") { circle(12f, 12f, 8.5f); circle(12f, 12f, 3f) } }
    val Hud by lazy { icon("hud") { rect(3f, 5f, 21f, 19f, 2.4f); line(6.5f, 9f, 11f, 9f); line(6.5f, 12.4f, 9f, 12.4f); moveTo(12.5f, 15.4f); lineTo(14.5f, 12.4f); lineTo(16f, 14f); lineTo(18f, 10.6f) } }
    val Dot by lazy { icon("dot") { circle(12f, 12f, 1.4f); line(12f, 3.5f, 12f, 7f); line(12f, 17f, 12f, 20.5f); line(3.5f, 12f, 7f, 12f); line(17f, 12f, 20.5f, 12f) } }
    val Eye by lazy { icon("eye") { moveTo(2.8f, 12f); curveTo(6.5f, 5.4f, 17.5f, 5.4f, 21.2f, 12f); curveTo(17.5f, 18.6f, 6.5f, 18.6f, 2.8f, 12f); close(); circle(12f, 12f, 2.8f) } }
    val Library by lazy { icon("library") { rect(3.5f, 5f, 8.5f, 19f, 1.6f); rect(11f, 5f, 16f, 19f, 1.6f); line(18.6f, 6f, 20.6f, 18.6f) } }
    val Lab by lazy { icon("lab") { moveTo(4f, 17f); arcTo(9f, 9f, 0f, true, true, 20f, 17f); line(12f, 14f, 15.6f, 9.4f); circle(12f, 14.6f, 1.1f) } }
    val Shield by lazy { icon("shield") { moveTo(12f, 3.2f); lineTo(19f, 6f); lineTo(19f, 11.4f); curveTo(19f, 16f, 15.8f, 19.2f, 12f, 20.8f); curveTo(8.2f, 19.2f, 5f, 16f, 5f, 11.4f); lineTo(5f, 6f); close() } }
    val Compare by lazy { icon("compare") { moveTo(3.5f, 8f); lineTo(8f, 8f); lineTo(11f, 12f); lineTo(20.5f, 12f); moveTo(3.5f, 16f); lineTo(9f, 16f); lineTo(13f, 6.5f); lineTo(20.5f, 6.5f) } }
    val Pencil by lazy { icon("pencil") { moveTo(5f, 19f); lineTo(5.8f, 15.4f); lineTo(16f, 5.2f); lineTo(18.8f, 8f); lineTo(8.6f, 18.2f); close() } }
    /** The four modes. */
    val Balance by lazy { icon("balance") { line(12f, 4f, 12f, 20f); line(8.5f, 20f, 15.5f, 20f); line(4.5f, 7f, 19.5f, 7f); moveTo(4.5f, 7f); lineTo(2.4f, 13f); lineTo(6.6f, 13f); close(); moveTo(19.5f, 7f); lineTo(17.4f, 13f); lineTo(21.6f, 13f); close() } }
    val Even by lazy { icon("even") { moveTo(2.8f, 12f); curveTo(4.6f, 6f, 6.6f, 6f, 8.4f, 12f); curveTo(10.2f, 18f, 12.2f, 18f, 14f, 12f); curveTo(15.8f, 6f, 17.8f, 6f, 19.6f, 12f); line(2.8f, 20f, 21.2f, 20f) } }
    val Rise by lazy { icon("rise") { moveTo(5.5f, 12f); lineTo(12f, 5.5f); lineTo(18.5f, 12f); moveTo(5.5f, 18.5f); lineTo(12f, 12f); lineTo(18.5f, 18.5f) } }
    val Burst by lazy { icon("burst") { circle(12f, 12f, 3f); line(12f, 2.6f, 12f, 6f); line(12f, 18f, 12f, 21.4f); line(2.6f, 12f, 6f, 12f); line(18f, 12f, 21.4f, 12f); line(5.4f, 5.4f, 7.7f, 7.7f); line(16.3f, 16.3f, 18.6f, 18.6f); line(18.6f, 5.4f, 16.3f, 7.7f); line(7.7f, 16.3f, 5.4f, 18.6f) } }
    val Leaf by lazy { icon("leaf") { moveTo(5f, 19f); curveTo(4f, 9f, 10f, 4.6f, 19.4f, 4.6f); curveTo(19.8f, 14.6f, 14.4f, 19.6f, 7.4f, 17.4f); moveTo(5f, 19f); curveTo(7.6f, 14.6f, 10.4f, 12f, 14f, 10f) } }
    fun of(p: dev.absolutelr.gaming.profile.Profile): ImageVector = when (p.id) { "balanced" -> Balance; "steady" -> Even; "max" -> Rise; "extreme" -> Burst; "saving" -> Leaf; else -> dev.absolutelr.design.LrIcons.Sliders }
    val Stop by lazy { icon("stop") { rect(6.5f, 6.5f, 17.5f, 17.5f, 2f) } }
}
