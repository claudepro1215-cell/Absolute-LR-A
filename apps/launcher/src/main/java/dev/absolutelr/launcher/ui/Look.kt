package dev.absolutelr.launcher.ui

import android.provider.Settings
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import dev.absolutelr.design.DarkLrColors
import dev.absolutelr.design.DefaultLrTypography
import dev.absolutelr.design.LocalLrColors
import dev.absolutelr.design.LocalLrContentColor
import dev.absolutelr.design.LrTheme
import dev.absolutelr.design.LrTypography
import dev.absolutelr.launcher.R
import dev.absolutelr.launcher.data.AccentPreset
import dev.absolutelr.launcher.data.FontChoice
import dev.absolutelr.launcher.data.IconPicks
import dev.absolutelr.launcher.data.IconShape
import dev.absolutelr.launcher.data.IconSide
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.MotionSpeed

/** Spring presets scaled by the user's motion setting. Near-critical damping: fast, no visible bounce. */
@Immutable
data class MotionSpeedSpec(val scale: Float) {
    val reduced: Boolean get() = scale == 0f
    fun <T> panel(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = 560f * maxOf(scale, 0.01f))

    /** The box between home and open. It ends when what is left cannot be seen, not one hundredth before with a jump. */
    fun travel(): SpringSpec<Float> = spring(dampingRatio = 0.95f, stiffness = 640f * maxOf(scale, 0.01f), visibilityThreshold = 0.0008f)
    fun <T> quick(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = if (reduced) 100_000f else 1500f * scale)
    fun <T> soft(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = if (reduced) 100_000f else 380f * scale)

    companion object {
        val NORMAL = MotionSpeedSpec(1f)
        fun of(m: MotionSpeed) = MotionSpeedSpec(m.stiffnessScale)
    }
}

val LocalMotion = staticCompositionLocalOf { MotionSpeedSpec.NORMAL }
val LocalIconShape = staticCompositionLocalOf { IconShape.CIRCLE }

/** The icons that the person changed. */
val LocalIconPicks = staticCompositionLocalOf { IconPicks() }

/** How app rows are laid out (home favourites list and A–Z drawer). */
@Immutable
data class ListStyle(val iconRight: Boolean = false, val rowPad: Dp = 9.dp)

val LocalListStyle = staticCompositionLocalOf { ListStyle() }

/** What a panel is made of: how solid, and whether touches answer with a vibration. */
@Immutable
data class Feel(val solid: Boolean = false, val haptics: Boolean = true)

val LocalFeel = staticCompositionLocalOf { Feel() }

/** The colours of ABSOLUTE LR in the launcher: silver light, the grey of the matter that it lights, and black, which on this screen is a pixel turned off. */
object Space {
    val Void = Color(0xFF000000)
    val Abyss = Color(0xFF050506)
    val Slate = Color(0xFF111216)
    val SlateHigh = Color(0xFF1F2126)
    val Steel = Color(0xFF3C4049)
    val Ice = Color(0xFFF5F6F8)
    val Titanium = Color(0xFFBEC2CA)
    val Dim = Color(0xFF90959F)
    val Line = Color(0x26DDE1E8)
}

private val SpaceColors = DarkLrColors.copy(
    background = Space.Abyss, surface = Space.Slate, surfaceRaised = Space.SlateHigh, outline = Space.Line,
    accentContainer = Space.Steel, warning = Color(0xFFFFC36B), critical = Color(0xFFFF6B7A), textPrimary = Space.Ice, textSecondary = Space.Titanium, textTertiary = Space.Dim, scrim = Color(0xE6000000),
)

/** Same roles, further apart: nothing written in a tone that has to be guessed. */
private val ContrastColors = SpaceColors.copy(
    background = Color.Black, surface = Color(0xFF0A0A0C), surfaceRaised = Color(0xFF2E3138), outline = Color(0x99DDE1E8),
    textPrimary = Color.White, textSecondary = Color(0xFFECEEF2), textTertiary = Color(0xFFD5D8DE),
)

/**
 * The cards of LR Gaming and LR Optimizer keep the colours that they had when the rest of the launcher turned to silver: the design of the one of LR Gaming
 * has its own course and is not touched from here.
 */
private val CardColors = DarkLrColors.copy(
    background = Color(0xFF050819), surface = Color(0xFF0B1238), surfaceRaised = Color(0xFF141E58), outline = Color(0x248FA2FF),
    accentContainer = Color(0xFF2A35FF), warning = Color(0xFFFFC36B), critical = Color(0xFFFF6B7A), textPrimary = Color(0xFFF2F5FF), textSecondary = Color(0xFFB4BEDC), textTertiary = Color(0xFF8A96BD), scrim = Color(0xE602030B),
)
private val CardContrastColors = CardColors.copy(
    background = Color.Black, surface = Color(0xFF070B22), surfaceRaised = Color(0xFF1B2670), outline = Color(0x99B9C6FF),
    textPrimary = Color.White, textSecondary = Color(0xFFE6EBFF), textTertiary = Color(0xFFCDD6F6),
)
internal val LocalCardColors = staticCompositionLocalOf { CardColors }

/** Compose shape matching the icon silhouette (folder plates, placeholders, pressed states). */
fun shapeFor(shape: IconShape, size: Dp): Shape = when (shape) {
    IconShape.CIRCLE -> CircleShape
    IconShape.ROUNDED -> RoundedCornerShape(size * 0.18f)
    IconShape.TEARDROP -> RoundedCornerShape(topStart = size / 2, topEnd = size / 2, bottomStart = size / 2, bottomEnd = size * 0.16f)
    IconShape.SYSTEM -> RoundedCornerShape(size * 0.25f)
    IconShape.LR -> RoundedCornerShape(size * 0.30f)
}

private val Saira = FontFamily(
    Font(R.font.lr_light, FontWeight.Light), Font(R.font.lr_regular, FontWeight.Normal), Font(R.font.lr_medium, FontWeight.Medium),
    Font(R.font.lr_semibold, FontWeight.SemiBold), Font(R.font.lr_bold, FontWeight.Bold),
)
private val Nunito = FontFamily(
    Font(R.font.round_light, FontWeight.Light), Font(R.font.round_medium, FontWeight.Normal), Font(R.font.round_medium, FontWeight.Medium),
    Font(R.font.round_semibold, FontWeight.SemiBold), Font(R.font.round_bold, FontWeight.Bold),
)
private val Atkinson = FontFamily(Font(R.font.readable_regular, FontWeight.Normal), Font(R.font.readable_bold, FontWeight.Bold))

private fun familyOf(font: FontChoice): FontFamily? = when (font) {
    FontChoice.LR -> Saira
    FontChoice.ROUND -> Nunito
    FontChoice.READABLE -> Atkinson
    FontChoice.SYSTEM -> null
    FontChoice.MONO -> FontFamily.Monospace
    FontChoice.SERIF -> FontFamily.Serif
}

/** One step heavier; the lightest go straight to a weight that is read without effort. */
private fun FontWeight?.heavier(): FontWeight = when {
    this == null || weight <= 400 -> FontWeight.Medium
    weight <= 500 -> FontWeight.Bold
    else -> FontWeight.Bold
}

private fun TextStyle.scaled(scale: Float, family: FontFamily?, bold: Boolean): TextStyle {
    fun TextUnit.s() = if (isSpecified) this * scale else this
    return copy(fontSize = fontSize.s(), lineHeight = lineHeight.s(), fontFamily = family ?: fontFamily, fontWeight = if (bold) fontWeight.heavier() else fontWeight)
}

fun typographyFor(scale: Float, font: FontChoice, bold: Boolean = false): LrTypography {
    val fam = familyOf(font)
    if (scale == 1f && fam == null && !bold) return DefaultLrTypography
    val t = DefaultLrTypography
    return LrTypography(
        display = t.display.scaled(scale, fam, bold), title = t.title.scaled(scale, fam, bold), headline = t.headline.scaled(scale, fam, bold),
        body = t.body.scaled(scale, fam, bold), label = t.label.scaled(scale, fam, bold), caption = t.caption.scaled(scale, fam, bold),
        numeric = t.numeric.scaled(scale, fam, bold), numericLarge = t.numericLarge.scaled(scale, fam, bold),
    )
}

/** Android's "Quitar animaciones" counts as asking for less movement, whatever the launcher's own setting says. */
@Composable
private fun systemWantsCalm(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember { runCatching { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false) }
}

/** Applies the look settings (accent, type, icon shape, motion) to everything below. */
@Composable
fun LauncherTheme(settings: LauncherSettings, content: @Composable () -> Unit) {
    val type = remember(settings.textScale, settings.font, settings.boldText) { typographyFor(settings.textScale, settings.font, settings.boldText) }
    val calm = systemWantsCalm()
    val motion = remember(settings.motion, calm) { MotionSpeedSpec.of(if (calm) MotionSpeed.REDUCED else settings.motion) }
    val accent = Color(settings.accent.argb)
    val colors = remember(accent, settings.highContrast) { (if (settings.highContrast) ContrastColors else SpaceColors).copy(accent = accent) }
    val cards = remember(settings.accent, settings.highContrast) {
        (if (settings.highContrast) CardContrastColors else CardColors).copy(accent = Color((if (settings.accent == AccentPreset.SILVER) AccentPreset.ELECTRIC else settings.accent).argb))
    }
    val list = remember(settings.iconSide, settings.rowPadDp) { ListStyle(settings.iconSide == IconSide.RIGHT, settings.rowPadDp.dp) }
    val feel = remember(settings.lessTransparency, settings.haptics) { Feel(settings.lessTransparency, settings.haptics) }
    LrTheme(accent = accent, typography = type) {
        CompositionLocalProvider(
            LocalLrColors provides colors, LocalCardColors provides cards, LocalLrContentColor provides colors.textPrimary,
            LocalMotion provides motion, LocalIconShape provides settings.iconShape, LocalIconPicks provides settings.icons, LocalListStyle provides list, LocalFeel provides feel,
            content = content,
        )
    }
}
