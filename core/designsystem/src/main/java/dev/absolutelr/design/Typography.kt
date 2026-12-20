package dev.absolutelr.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Type scale. Uses the system sans for now (Roboto on LineageOS); a bundled
 * family can replace [Family] in one place once one is chosen and licensed.
 *
 * [numeric] uses tabular figures so changing values (MHz, °C, mA) do not
 * make the row jitter sideways every refresh.
 */
@Immutable
data class LrTypography(
    val display: TextStyle,
    val title: TextStyle,
    val headline: TextStyle,
    val body: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    val numeric: TextStyle,
    val numericLarge: TextStyle,
)

private val Family = FontFamily.Default

val DefaultLrTypography = LrTypography(
    display = TextStyle(fontFamily = Family, fontWeight = FontWeight.Light, fontSize = 64.sp, lineHeight = 68.sp, letterSpacing = (-0.02).em),
    title = TextStyle(fontFamily = Family, fontWeight = FontWeight.Medium, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.01).em),
    headline = TextStyle(fontFamily = Family, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    body = TextStyle(fontFamily = Family, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    label = TextStyle(fontFamily = Family, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.02.em),
    caption = TextStyle(fontFamily = Family, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    numeric = TextStyle(fontFamily = Family, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp, fontFeatureSettings = "tnum"),
    numericLarge = TextStyle(fontFamily = Family, fontWeight = FontWeight.Light, fontSize = 34.sp, lineHeight = 40.sp, fontFeatureSettings = "tnum"),
)
