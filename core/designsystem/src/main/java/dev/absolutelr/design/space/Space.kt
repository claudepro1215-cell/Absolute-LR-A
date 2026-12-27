package dev.absolutelr.design.space

import android.provider.Settings
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import dev.absolutelr.design.R

/**
 * The colours of LR Optimizer: the dark of ABSOLUTE LR, by how deep it is, and the light of its hole, which here is cyan and turquoise. LR Launcher, LR System
 * and LR Gaming keep the ultramarine that they have, each one in a copy of its own.
 */
object Space {
    // the dark: the lower, the closer to the eye
    val Void = Color(0xFF010407)
    val Abyss = Color(0xFF02080C)
    val Deep = Color(0xFF06131A)
    val Marine = Color(0xFF0A1D26)
    val MarineHigh = Color(0xFF10333F)

    // the light. The first one only fills what is on or being touched
    val Ultramarine = Color(0xFF0A7588)
    val Beam = Color(0xFF2FCBD6)
    val Sky = Color(0xFF86EBE6)
    val Ice = Color(0xFFF0FBFC)

    // what is written
    val Titanium = Color(0xFFACC6CD)
    val Dim = Color(0xFF7F9BA4)
    val Line = Color(0x2466D3DC)
    val Amber = Color(0xFFFFC36B)
    val Mint = Color(0xFF9BE58F)
    val Red = Color(0xFFFF6B7A)
}

private val Saira = FontFamily(Font(R.font.saira_light, FontWeight.Light), Font(R.font.saira_regular, FontWeight.Normal), Font(R.font.saira_medium, FontWeight.Medium), Font(R.font.saira_semibold, FontWeight.SemiBold))

private val SpaceType = DefaultLrTypography.run {
    fun TextStyle.lr() = copy(fontFamily = Saira)
    copy(
        display = display.lr().copy(fontSize = 40.sp, lineHeight = 42.sp, letterSpacing = (-0.02).em, fontFeatureSettings = "tnum"),
        title = title.lr().copy(fontSize = 22.sp, lineHeight = 28.sp), headline = headline.lr().copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
        body = body.lr().copy(fontSize = 16.sp, lineHeight = 22.sp), label = label.lr().copy(fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.em),
        caption = caption.lr().copy(fontSize = 13.sp, lineHeight = 18.sp), numeric = numeric.lr(), numericLarge = numericLarge.lr(),
    )
}

private val SpaceColors = DarkLrColors.copy(
    background = Space.Abyss, surface = Space.Marine, surfaceRaised = Space.MarineHigh, outline = Space.Line, accent = Space.Beam, accentContainer = Space.Ultramarine,
    positive = Space.Mint, warning = Space.Amber, critical = Space.Red, textPrimary = Space.Ice, textSecondary = Space.Titanium, textTertiary = Space.Dim, scrim = Color(0xE6010407),
)

/** The person asked the phone for no animations: things change without moving. */
val LocalStillness = staticCompositionLocalOf { false }

@Composable
fun SpaceTheme(content: @Composable () -> Unit) {
    val c = LocalContext.current
    val still = remember(c) { Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    LrTheme(accent = Space.Beam, typography = SpaceType) {
        CompositionLocalProvider(LocalLrColors provides SpaceColors, LocalLrContentColor provides Space.Ice, LocalStillness provides still, content = content)
    }
}

/** Everything moves with one of these. They are springs, so a movement can be caught and turned round half way without a jump. */
object Gravity {
    /** Going into something and coming out of it. */
    fun fall(): SpringSpec<Float> = spring(dampingRatio = 0.92f, stiffness = 300f, visibilityThreshold = 0.0008f)
    /** A control that changes. */
    fun flick(): SpringSpec<Float> = spring(dampingRatio = 0.86f, stiffness = 900f)
    /** Light that comes and goes. */
    fun glow(): SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = 500f)
}
