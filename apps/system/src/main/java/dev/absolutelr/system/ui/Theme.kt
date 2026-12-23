package dev.absolutelr.system.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.absolutelr.design.DarkLrColors
import dev.absolutelr.design.DefaultLrTypography
import dev.absolutelr.design.LocalLrColors
import dev.absolutelr.design.LocalLrContentColor
import dev.absolutelr.design.LrTheme
import dev.absolutelr.system.R
import dev.absolutelr.system.data.Accent

/** The light of the hole and the dark around it: the same colours as LR Launcher and LR Gaming. */
object Space {
    val Void = Color(0xFF02030B)
    val Abyss = Color(0xFF050819)
    val Marine = Color(0xFF0B1238)
    val MarineHigh = Color(0xFF141E58)
    val Ultramarine = Color(0xFF2A35FF)
    val Sky = Color(0xFF8FC6FF)
    val Ice = Color(0xFFF2F5FF)
    val Titanium = Color(0xFFB4BEDC)
    val Dim = Color(0xFF8A96BD)
    val Line = Color(0x248FA2FF)
    val Amber = Color(0xFFFFC36B)
    val Mint = Color(0xFF7BE0B8)
}

private val Saira = FontFamily(Font(R.font.lr_light, FontWeight.Light), Font(R.font.lr_regular, FontWeight.Normal), Font(R.font.lr_medium, FontWeight.Medium), Font(R.font.lr_semibold, FontWeight.SemiBold))

private val Type = DefaultLrTypography.run {
    fun TextStyle.lr() = copy(fontFamily = Saira)
    copy(
        display = display.lr().copy(fontSize = 58.sp, lineHeight = 60.sp, letterSpacing = (-0.03).em), title = title.lr(), headline = headline.lr(), body = body.lr(), label = label.lr(), caption = caption.lr(),
        numeric = numeric.lr(), numericLarge = numericLarge.lr(),
    )
}

/** For what is written or drawn over something dark in the colour chosen: a deep blue would not be read there. */
fun Accent.onDark(): Color = when (this) { Accent.ULTRAMARINE -> Color(0xFF8C97FF); Accent.MARINE -> Color(0xFF8FB4FF); Accent.ICE -> Space.Sky; Accent.VIOLET -> Color(0xFFB09CFF) }

@Composable
fun SystemTheme(accent: Accent, content: @Composable () -> Unit) {
    val colors = DarkLrColors.copy(
        background = Space.Abyss, surface = Space.Marine, surfaceRaised = Space.MarineHigh, outline = Space.Line, accent = accent.onDark(), accentContainer = Color(accent.argb),
        positive = Space.Mint, warning = Space.Amber, critical = Color(0xFFFF6B7A), textPrimary = Space.Ice, textSecondary = Space.Titanium, textTertiary = Space.Dim, scrim = Color(0xE602030B),
    )
    LrTheme(typography = Type) {
        CompositionLocalProvider(LocalLrColors provides colors, LocalLrContentColor provides colors.textPrimary, content = content)
    }
}
