package dev.absolutelr.mc.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.absolutelr.mc.R
import dev.absolutelr.mc.design.Hues

/** The colours of [Hues], as Compose wants them. */
object Ink {
    val black = Color(Hues.BLACK)
    val plate = Color(Hues.PLATE)
    val raised = Color(Hues.RAISED)
    val line = Color(Hues.LINE)
    val accent = Color(Hues.ACCENT)
    val accentDeep = Color(Hues.ACCENT_DEEP)
    val accentText = Color(Hues.ACCENT_TEXT)
    val copper = Color(Hues.COPPER)
    val ok = Color(Hues.OK)
    val warn = Color(Hues.WARN)
    val error = Color(Hues.ERROR)
    val text = Color(Hues.TEXT)
    val soft = Color(Hues.SOFT)
    val faint = Color(Hues.FAINT)
}

/** Archivo, an open typeface made for technical print. Wide for what is read from afar, normal width for the rest. */
object Type {
    private val text = FontFamily(Font(R.font.lz_text, FontWeight.Normal), Font(R.font.lz_strong, FontWeight.SemiBold))
    private val wide = FontFamily(Font(R.font.lz_title, FontWeight.SemiBold))
    private val widest = FontFamily(Font(R.font.lz_display, FontWeight.Medium))

    val display = TextStyle(fontFamily = widest, fontWeight = FontWeight.Medium, fontSize = 36.sp, lineHeight = 39.sp, letterSpacing = (-0.6).sp)
    val title = TextStyle(fontFamily = wide, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp)
    val head = TextStyle(fontFamily = wide, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp)
    val body = TextStyle(fontFamily = text, fontWeight = FontWeight.Normal, fontSize = 15.5.sp, lineHeight = 22.sp)
    val strong = body.copy(fontWeight = FontWeight.SemiBold)
    val small = TextStyle(fontFamily = text, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp)
    val tab = TextStyle(fontFamily = text, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, lineHeight = 14.sp)
    val number = TextStyle(fontFamily = widest, fontWeight = FontWeight.Medium, fontSize = 27.sp, lineHeight = 31.sp, letterSpacing = (-0.4).sp, fontFeatureSettings = "tnum")
}

/** The only distances used: everything lines up with everything. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 14.dp
    val l = 22.dp
    val xl = 34.dp
    val edge = 22.dp
}

/** Short, and only to show what changed. Nothing waits for an animation to end. */
object Motion {
    const val QUICK = 110
    const val SCREEN = 150
}

/** Soft corners and one cut at 45 degrees, like the foot of the mark. Only for the main action, so that it means something. */
class CutShape(private val radius: Dp = 12.dp, private val cut: Dp = 18.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { radius.toPx() }.coerceAtMost(size.minDimension / 2)
        val c = with(density) { cut.toPx() }.coerceAtMost(size.minDimension / 2)
        return Outline.Generic(
            Path().apply {
                moveTo(r, 0f); lineTo(size.width - r, 0f); quadraticTo(size.width, 0f, size.width, r)
                lineTo(size.width, size.height - c); lineTo(size.width - c, size.height)
                lineTo(r, size.height); quadraticTo(0f, size.height, 0f, size.height - r)
                lineTo(0f, r); quadraticTo(0f, 0f, r, 0f); close()
            },
        )
    }
}
