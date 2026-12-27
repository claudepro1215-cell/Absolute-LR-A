package dev.absolutelr.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * LR icon set: 24-unit grid, 1.75 stroke, round caps and joins, no fills except dots.
 * One visual language for every LR app; drawn white and tinted where used.
 */
object LrIcons {
    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder("lr.$name", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block,
            )
        }.build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx + r, cy)
        arcTo(r, r, 0f, true, true, cx - r, cy)
        arcTo(r, r, 0f, true, true, cx + r, cy)
        close()
    }

    private fun PathBuilder.roundRect(l: Float, t: Float, r: Float, b: Float, rad: Float) {
        moveTo(l + rad, t)
        lineTo(r - rad, t); arcTo(rad, rad, 0f, false, true, r, t + rad)
        lineTo(r, b - rad); arcTo(rad, rad, 0f, false, true, r - rad, b)
        lineTo(l + rad, b); arcTo(rad, rad, 0f, false, true, l, b - rad)
        lineTo(l, t + rad); arcTo(rad, rad, 0f, false, true, l + rad, t)
        close()
    }

    val Search by lazy { icon("search") { circle(10.5f, 10.5f, 6.5f); moveTo(15.4f, 15.4f); lineTo(20f, 20f) } }

    /** The one of LR Settings, as LR Optimizer draws it. */
    val Gear by lazy {
        icon("gear") {
            circle(12f, 12f, 3.2f); circle(12f, 12f, 6.8f)
            moveTo(12f, 2.8f); lineTo(12f, 5.2f); moveTo(12f, 18.8f); lineTo(12f, 21.2f); moveTo(2.8f, 12f); lineTo(5.2f, 12f); moveTo(18.8f, 12f); lineTo(21.2f, 12f)
            moveTo(5.5f, 5.5f); lineTo(7.2f, 7.2f); moveTo(16.8f, 16.8f); lineTo(18.5f, 18.5f); moveTo(5.5f, 18.5f); lineTo(7.2f, 16.8f); moveTo(16.8f, 7.2f); lineTo(18.5f, 5.5f)
        }
    }

    val Close by lazy { icon("close") { moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f); moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f) } }

    val Plus by lazy { icon("plus") { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) } }

    val Check by lazy { icon("check") { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f) } }

    val ChevronRight by lazy { icon("chevron") { moveTo(9.5f, 6f); lineTo(15.5f, 12f); lineTo(9.5f, 18f) } }

    val Sliders by lazy {
        icon("sliders") {
            moveTo(4f, 7f); lineTo(20f, 7f); moveTo(4f, 12f); lineTo(20f, 12f); moveTo(4f, 17f); lineTo(20f, 17f)
            circle(9f, 7f, 1.9f); circle(15f, 12f, 1.9f); circle(8f, 17f, 1.9f)
        }
    }

    val Folder by lazy {
        icon("folder") {
            moveTo(3.5f, 7f); lineTo(3.5f, 17.5f)
            arcTo(1.5f, 1.5f, 0f, false, false, 5f, 19f); lineTo(19f, 19f)
            arcTo(1.5f, 1.5f, 0f, false, false, 20.5f, 17.5f); lineTo(20.5f, 9f)
            arcTo(1.5f, 1.5f, 0f, false, false, 19f, 7.5f); lineTo(11.5f, 7.5f); lineTo(9.5f, 5f)
            lineTo(5f, 5f); arcTo(1.5f, 1.5f, 0f, false, false, 3.5f, 6.5f); close()
        }
    }

    val Grid by lazy {
        icon("grid") {
            roundRect(4f, 4f, 10.5f, 10.5f, 2f); roundRect(13.5f, 4f, 20f, 10.5f, 2f)
            roundRect(4f, 13.5f, 10.5f, 20f, 2f); roundRect(13.5f, 13.5f, 20f, 20f, 2f)
        }
    }

    val Image by lazy {
        icon("image") {
            roundRect(3.5f, 5f, 20.5f, 19f, 2.5f)
            moveTo(3.5f, 16f); lineTo(9f, 11f); lineTo(13.5f, 15f); lineTo(16f, 13f); lineTo(20.5f, 16.5f)
            circle(15.5f, 9f, 1.4f)
        }
    }

    val Info by lazy { icon("info") { circle(12f, 12f, 8.5f); moveTo(12f, 11f); lineTo(12f, 16.5f); moveTo(12f, 7.8f); lineTo(12f, 7.9f) } }

    val Bolt by lazy { icon("bolt") { moveTo(13f, 3f); lineTo(5.5f, 13.5f); lineTo(11.5f, 13.5f); lineTo(10.5f, 21f); lineTo(18.5f, 10f); lineTo(12.5f, 10f); close() } }

    val Thermometer by lazy {
        icon("thermo") {
            moveTo(10f, 14.2f); lineTo(10f, 5f); arcTo(2f, 2f, 0f, false, true, 14f, 5f); lineTo(14f, 14.2f)
            arcTo(4f, 4f, 0f, true, true, 10f, 14.2f); close()
            moveTo(12f, 10f); lineTo(12f, 16.5f)
        }
    }

    val Battery by lazy {
        icon("battery") {
            roundRect(3f, 7f, 18.5f, 17f, 2.5f)
            moveTo(21f, 10.5f); lineTo(21f, 13.5f)
            moveTo(6.5f, 10.5f); lineTo(6.5f, 13.5f); moveTo(10f, 10.5f); lineTo(10f, 13.5f)
        }
    }

    val Chip by lazy {
        icon("chip") {
            roundRect(6.5f, 6.5f, 17.5f, 17.5f, 2f)
            roundRect(9.5f, 9.5f, 14.5f, 14.5f, 1f)
            moveTo(9.5f, 3.5f); lineTo(9.5f, 6.5f); moveTo(14.5f, 3.5f); lineTo(14.5f, 6.5f)
            moveTo(9.5f, 17.5f); lineTo(9.5f, 20.5f); moveTo(14.5f, 17.5f); lineTo(14.5f, 20.5f)
            moveTo(3.5f, 9.5f); lineTo(6.5f, 9.5f); moveTo(3.5f, 14.5f); lineTo(6.5f, 14.5f)
            moveTo(17.5f, 9.5f); lineTo(20.5f, 9.5f); moveTo(17.5f, 14.5f); lineTo(20.5f, 14.5f)
        }
    }

    val Memory by lazy {
        icon("memory") {
            roundRect(3f, 7.5f, 21f, 15.5f, 1.5f)
            moveTo(7f, 10.5f); lineTo(7f, 12.5f); moveTo(11f, 10.5f); lineTo(11f, 12.5f)
            moveTo(15f, 10.5f); lineTo(15f, 12.5f)
            moveTo(6f, 15.5f); lineTo(6f, 18f); moveTo(12f, 15.5f); lineTo(12f, 18f); moveTo(18f, 15.5f); lineTo(18f, 18f)
        }
    }

    val Display by lazy {
        icon("display") {
            roundRect(6.5f, 2.5f, 17.5f, 21.5f, 2.5f)
            moveTo(10.5f, 18.5f); lineTo(13.5f, 18.5f)
        }
    }

    val Pulse by lazy { icon("pulse") { moveTo(3f, 12.5f); lineTo(7.5f, 12.5f); lineTo(10f, 6f); lineTo(14f, 18f); lineTo(16.5f, 12.5f); lineTo(21f, 12.5f) } }

    val Camera by lazy {
        icon("camera") {
            roundRect(3f, 7f, 21f, 19f, 2.5f)
            moveTo(8.5f, 7f); lineTo(10f, 4.5f); lineTo(14f, 4.5f); lineTo(15.5f, 7f)
            circle(12f, 13f, 3.5f)
        }
    }

    val Alarm by lazy {
        icon("alarm") {
            circle(12f, 13f, 7f)
            moveTo(12f, 9.5f); lineTo(12f, 13f); lineTo(14.5f, 14.5f)
            moveTo(4f, 6f); lineTo(6.5f, 3.5f); moveTo(20f, 6f); lineTo(17.5f, 3.5f)
        }
    }

    val FlashOff by lazy {
        icon("flashoff") {
            moveTo(13f, 3f); lineTo(5.5f, 13.5f); lineTo(11.5f, 13.5f); lineTo(10.5f, 21f); lineTo(18.5f, 10f); lineTo(12.5f, 10f); close()
            moveTo(3.5f, 3.5f); lineTo(20.5f, 20.5f)
        }
    }

    val Timer by lazy {
        icon("timer") {
            circle(12f, 13.5f, 7.5f)
            moveTo(12f, 13.5f); lineTo(12f, 9.5f)
            moveTo(9.5f, 3f); lineTo(14.5f, 3f)
            moveTo(18.5f, 6.5f); lineTo(19.8f, 5.2f)
        }
    }

    val GridLines by lazy {
        icon("gridlines") {
            roundRect(3.5f, 3.5f, 20.5f, 20.5f, 2.5f)
            moveTo(9.2f, 3.5f); lineTo(9.2f, 20.5f); moveTo(14.8f, 3.5f); lineTo(14.8f, 20.5f)
            moveTo(3.5f, 9.2f); lineTo(20.5f, 9.2f); moveTo(3.5f, 14.8f); lineTo(20.5f, 14.8f)
        }
    }

    val Rotate by lazy {
        icon("rotate") {
            moveTo(4.5f, 11f); arcTo(7.5f, 7.5f, 0f, false, true, 17.6f, 6.4f)
            moveTo(18f, 3f); lineTo(18f, 7f); lineTo(14f, 7f)
            moveTo(19.5f, 13f); arcTo(7.5f, 7.5f, 0f, false, true, 6.4f, 17.6f)
            moveTo(6f, 21f); lineTo(6f, 17f); lineTo(10f, 17f)
        }
    }

    val Play by lazy { icon("play") { moveTo(8f, 5.5f); lineTo(18.5f, 12f); lineTo(8f, 18.5f); close() } }

    val Pause by lazy { icon("pause") { moveTo(9f, 6f); lineTo(9f, 18f); moveTo(15f, 6f); lineTo(15f, 18f) } }

    val Share by lazy {
        icon("share") {
            circle(18f, 5.5f, 2.5f); circle(6f, 12f, 2.5f); circle(18f, 18.5f, 2.5f)
            moveTo(8.2f, 10.8f); lineTo(15.8f, 6.7f); moveTo(8.2f, 13.2f); lineTo(15.8f, 17.3f)
        }
    }

    val Trash by lazy {
        icon("trash") {
            moveTo(4.5f, 7f); lineTo(19.5f, 7f)
            moveTo(9.5f, 7f); lineTo(9.5f, 4.5f); lineTo(14.5f, 4.5f); lineTo(14.5f, 7f)
            moveTo(6.5f, 7f); lineTo(7.5f, 20f); lineTo(16.5f, 20f); lineTo(17.5f, 7f)
            moveTo(10.5f, 10.5f); lineTo(10.5f, 16.5f); moveTo(13.5f, 10.5f); lineTo(13.5f, 16.5f)
        }
    }

    val ChevronLeft by lazy { icon("chevronleft") { moveTo(14.5f, 6f); lineTo(8.5f, 12f); lineTo(14.5f, 18f) } }

    val Video by lazy {
        icon("video") {
            roundRect(3f, 7f, 15.5f, 17f, 2.5f)
            moveTo(15.5f, 10.5f); lineTo(21f, 7.5f); lineTo(21f, 16.5f); lineTo(15.5f, 13.5f)
        }
    }

    val List by lazy {
        icon("list") {
            circle(5f, 6.5f, 1.1f); circle(5f, 12f, 1.1f); circle(5f, 17.5f, 1.1f)
            moveTo(9.5f, 6.5f); lineTo(20f, 6.5f); moveTo(9.5f, 12f); lineTo(20f, 12f); moveTo(9.5f, 17.5f); lineTo(20f, 17.5f)
        }
    }

    val Star by lazy {
        icon("star") {
            for (i in 0 until 10) {
                val r = if (i % 2 == 0) 8.8f else 4.1f
                val a = Math.toRadians(-90.0 + i * 36.0)
                val x = 12f + r * kotlin.math.cos(a).toFloat(); val y = 12.4f + r * kotlin.math.sin(a).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }

    val Clock by lazy { icon("clock") { circle(12f, 12f, 8.3f); moveTo(12f, 7.2f); lineTo(12f, 12.3f); lineTo(15.4f, 14.2f) } }

    val Gamepad by lazy {
        icon("gamepad") {
            roundRect(3f, 7.5f, 21f, 17f, 4.7f)
            moveTo(8f, 10.4f); lineTo(8f, 14.1f); moveTo(6.15f, 12.25f); lineTo(9.85f, 12.25f)
            circle(15f, 13.4f, 0.55f); circle(17.4f, 11.1f, 0.55f)
        }
    }

    /** The black hole of the house: shadow, and the disk that crosses in front. */
    val Hole by lazy {
        icon("hole") {
            circle(12f, 12f, 4.4f)
            moveTo(2.6f, 12.4f); curveTo(5.5f, 15.6f, 18.5f, 15.6f, 21.4f, 12.4f)
            moveTo(5.6f, 9.4f); curveTo(7.6f, 4.8f, 16.4f, 4.8f, 18.4f, 9.4f)
        }
    }

    val Person by lazy { icon("person") { circle(12f, 5.2f, 1.9f); moveTo(5f, 9f); lineTo(19f, 9f); moveTo(12f, 9f); lineTo(12f, 14f); lineTo(8.6f, 20.4f); moveTo(12f, 14f); lineTo(15.4f, 20.4f) } }
}
