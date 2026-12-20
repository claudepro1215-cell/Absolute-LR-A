package dev.absolutelr.launcher.ui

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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import dev.absolutelr.design.DefaultLrTypography
import dev.absolutelr.design.LrTheme
import dev.absolutelr.design.LrTypography
import dev.absolutelr.launcher.data.FontChoice
import dev.absolutelr.launcher.data.IconShape
import dev.absolutelr.launcher.data.LauncherSettings
import dev.absolutelr.launcher.data.MotionSpeed

/** Spring presets scaled by the user's motion setting. Near-critical damping: fast, no visible bounce. */
@Immutable
data class MotionSpeedSpec(val scale: Float) {
    val reduced: Boolean get() = scale == 0f
    fun <T> panel(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = 560f * maxOf(scale, 0.01f))
    fun <T> quick(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = if (reduced) 100_000f else 1500f * scale)
    fun <T> soft(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = if (reduced) 100_000f else 380f * scale)

    companion object {
        val NORMAL = MotionSpeedSpec(1f)
        fun of(m: MotionSpeed) = MotionSpeedSpec(m.stiffnessScale)
    }
}

val LocalMotion = staticCompositionLocalOf { MotionSpeedSpec.NORMAL }
val LocalIconShape = staticCompositionLocalOf { IconShape.CIRCLE }

/** How app rows are laid out (home favourites list and A–Z drawer). */
@Immutable
data class ListStyle(val iconRight: Boolean = true, val rowPad: Dp = 12.dp)

val LocalListStyle = staticCompositionLocalOf { ListStyle() }

/** Compose shape matching the icon silhouette (folder plates, placeholders, pressed states). */
fun shapeFor(shape: IconShape, size: Dp): Shape = when (shape) {
    IconShape.CIRCLE -> CircleShape
    IconShape.ROUNDED -> RoundedCornerShape(size * 0.18f)
    IconShape.TEARDROP -> RoundedCornerShape(topStart = size / 2, topEnd = size / 2, bottomStart = size / 2, bottomEnd = size * 0.16f)
    IconShape.SYSTEM -> RoundedCornerShape(size * 0.25f)
    IconShape.LR -> RoundedCornerShape(size * 0.30f)
}

private fun TextStyle.scaled(scale: Float, family: FontFamily?): TextStyle {
    fun TextUnit.s() = if (isSpecified) this * scale else this
    return copy(fontSize = fontSize.s(), lineHeight = lineHeight.s(), fontFamily = family ?: fontFamily)
}

fun typographyFor(scale: Float, font: FontChoice): LrTypography {
    val fam = when (font) {
        FontChoice.SYSTEM -> null
        FontChoice.MONO -> FontFamily.Monospace
        FontChoice.SERIF -> FontFamily.Serif
    }
    if (scale == 1f && fam == null) return DefaultLrTypography
    val t = DefaultLrTypography
    return LrTypography(
        display = t.display.scaled(scale, fam), title = t.title.scaled(scale, fam), headline = t.headline.scaled(scale, fam),
        body = t.body.scaled(scale, fam), label = t.label.scaled(scale, fam), caption = t.caption.scaled(scale, fam),
        numeric = t.numeric.scaled(scale, fam), numericLarge = t.numericLarge.scaled(scale, fam),
    )
}

/** Applies the look settings (accent, type, icon shape, motion) to everything below. */
@Composable
fun LauncherTheme(settings: LauncherSettings, content: @Composable () -> Unit) {
    val type = remember(settings.textScale, settings.font) { typographyFor(settings.textScale, settings.font) }
    val motion = remember(settings.motion) { MotionSpeedSpec.of(settings.motion) }
    LrTheme(accent = Color(settings.accent.argb), typography = type) {
        val list = remember(settings.iconSide, settings.rowSpacing) {
            ListStyle(settings.iconSide == dev.absolutelr.launcher.data.IconSide.RIGHT, settings.rowSpacing.padDp.dp)
        }
        CompositionLocalProvider(
            LocalMotion provides motion, LocalIconShape provides settings.iconShape, LocalListStyle provides list, content = content,
        )
    }
}
