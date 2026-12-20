package dev.absolutelr.design

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalLrColors = staticCompositionLocalOf { DarkLrColors }
val LocalLrTypography = staticCompositionLocalOf { DefaultLrTypography }

/** Default colour for [LrText] when none is given. Set by surfaces. */
val LocalLrContentColor = compositionLocalOf { DarkLrColors.textPrimary }

@Composable
fun LrTheme(content: @Composable () -> Unit) {
    val colors = DarkLrColors
    CompositionLocalProvider(
        LocalLrColors provides colors,
        LocalLrTypography provides DefaultLrTypography,
        LocalLrContentColor provides colors.textPrimary,
        LocalTextSelectionColors provides TextSelectionColors(
            handleColor = colors.accent,
            backgroundColor = colors.accent.copy(alpha = 0.3f),
        ),
        content = content,
    )
}

/** Short accessors: `Lr.colors.accent`, `Lr.type.body`. */
object Lr {
    val colors: LrColors
        @Composable @ReadOnlyComposable get() = LocalLrColors.current
    val type: LrTypography
        @Composable @ReadOnlyComposable get() = LocalLrTypography.current
}

internal fun Color.orIfUnspecified(fallback: Color) = if (this == Color.Unspecified) fallback else this
