package dev.absolutelr.gaming.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.absolutelr.design.DarkLrColors
import dev.absolutelr.design.LocalLrColors
import dev.absolutelr.design.LocalLrContentColor
import dev.absolutelr.design.LrTheme
import dev.absolutelr.design.LrTypography
import dev.absolutelr.gaming.R

/**
 * The colours of LR Gaming: a black that is really black, and one light, the red one of what is about to fall. Red is what is on and what can be touched. What
 * is wrong cannot be red too: it is amber, the only other colour, and it always comes with a word. Nothing else has colour.
 */
object Horizon {
    val Void = Color(0xFF030102)
    val Abyss = Color(0xFF080405)
    val Coal = Color(0xFF14090B)
    val CoalHigh = Color(0xFF291014)
    val Crimson = Color(0xFFC80E1B)
    val Rose = Color(0xFFFFA39B)
    val Flare = Color(0xFFFF4A44)
    val Ice = Color(0xFFFBF4F2)
    val Titanium = Color(0xFFC4B4B2)
    val Dim = Color(0xFF937F7E)
    val Line = Color(0x26FF8F86)
    val Warm = Color(0xFFFFCB7D)
    val Alarm = Color(0xFFFFA22E)

    val colors = DarkLrColors.copy(
        background = Abyss, surface = Coal, surfaceRaised = CoalHigh, outline = Line, accent = Flare, accentContainer = Crimson,
        textPrimary = Ice, textSecondary = Titanium, textTertiary = Dim, positive = Flare, warning = Warm, critical = Alarm, scrim = Color(0xE6030102),
    )
}

private val Saira = FontFamily(Font(R.font.saira_light, FontWeight.Light), Font(R.font.saira_regular, FontWeight.Normal), Font(R.font.saira_medium, FontWeight.Medium))
/** Only for names of places inside the app: wide letters, like the disk seen from the side. */
private val Michroma = FontFamily(Font(R.font.michroma, FontWeight.Normal))

object Type {
    val wordmark = TextStyle(fontFamily = Michroma, fontSize = 13.sp, letterSpacing = 0.06.em)
    val place = TextStyle(fontFamily = Michroma, fontSize = 19.sp, lineHeight = 26.sp)
    val name = TextStyle(fontFamily = Saira, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.005).em)
    val title = TextStyle(fontFamily = Saira, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 22.sp)
    val body = TextStyle(fontFamily = Saira, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp)
    val label = TextStyle(fontFamily = Saira, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp)
    val small = TextStyle(fontFamily = Saira, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 17.sp)
    val huge = TextStyle(fontFamily = Saira, fontWeight = FontWeight.Light, fontSize = 72.sp, lineHeight = 72.sp)
    val big = TextStyle(fontFamily = Saira, fontWeight = FontWeight.Light, fontSize = 34.sp, lineHeight = 38.sp)
    val figure = TextStyle(fontFamily = Saira, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 22.sp)
}

private val Typography = LrTypography(display = Type.huge, title = Type.name, headline = Type.title, body = Type.body, label = Type.label, caption = Type.small, numeric = Type.figure, numericLarge = Type.big)

/** True when the person prefers no travel: things change in place. */
val LocalCalm = staticCompositionLocalOf { false }

@Composable
fun HorizonTheme(calm: Boolean = false, content: @Composable () -> Unit) = LrTheme(accent = Horizon.Flare, typography = Typography) {
    CompositionLocalProvider(LocalLrColors provides Horizon.colors, LocalLrContentColor provides Horizon.Ice, LocalCalm provides calm, content = content)
}

// Widths of the digits of Saira, in thousandths of the size: the face has no tabular figures of its own.
private val Digits = mapOf(
    FontWeight.Light to intArrayOf(581, 322, 524, 512, 555, 530, 564, 483, 588, 564),
    FontWeight.Normal to intArrayOf(581, 330, 528, 517, 558, 534, 569, 488, 590, 569),
    FontWeight.Medium to intArrayOf(578, 334, 528, 518, 560, 534, 573, 489, 590, 573),
)

/** Gives every digit the same width, by spacing: a number that changes does not push what is next to it. */
fun figures(text: String, weight: FontWeight? = FontWeight.Medium): AnnotatedString {
    val w = Digits[weight] ?: Digits.getValue(FontWeight.Medium)
    val cell = 574
    fun half(c: Char?) = if (c != null && c in '0'..'9') (cell - w[c - '0']) / 2 else 0
    return buildAnnotatedString {
        text.forEachIndexed { i, c ->
            val extra = half(c) + half(text.getOrNull(i + 1))
            if (extra != 0) withStyle(SpanStyle(letterSpacing = (extra / 1000f).em)) { append(c) } else append(c)
        }
    }
}
