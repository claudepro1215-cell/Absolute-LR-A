package dev.absolutelr.design

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The five identity colours. Everything else is derived from them. */
object LrPalette {
    val Graphite = Color(0xFF080B10)
    val Titanium = Color(0xFF18212B)
    val Cyan = Color(0xFF56CFE1)
    val DeepBlue = Color(0xFF173B57)
    val ColdWhite = Color(0xFFEAF3F8)
}

/**
 * Semantic roles. Components use these, never the raw palette, so a future light
 * theme or per-app accent changes one table.
 *
 * Cyan is reserved for: focus, the active/selected state, and "estimated" data.
 * It is never a large fill.
 */
@Immutable
data class LrColors(
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val outline: Color,
    val accent: Color,
    val accentContainer: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val positive: Color,
    val warning: Color,
    val critical: Color,
    val scrim: Color,
)

val DarkLrColors = LrColors(
    background = LrPalette.Graphite,
    surface = LrPalette.Titanium,
    surfaceRaised = Color(0xFF202B37),
    outline = Color(0x1FEAF3F8),          // cold white @ 12 %
    accent = LrPalette.Cyan,
    accentContainer = LrPalette.DeepBlue,
    textPrimary = LrPalette.ColdWhite,
    textSecondary = Color(0xB3EAF3F8),    // 70 %
    textTertiary = Color(0x73EAF3F8),     // 45 %
    positive = Color(0xFF7BD3A7),
    warning = Color(0xFFE8B65A),
    critical = Color(0xFFF07167),
    scrim = Color(0xE6080B10),            // graphite @ 90 %
)

/** 4 dp grid. */
object LrSpacing {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp
}

object LrShapes {
    val small = RoundedCornerShape(10.dp)
    val medium = RoundedCornerShape(16.dp)
    val large = RoundedCornerShape(24.dp)
    val pill = RoundedCornerShape(percent = 50)
}

/**
 * Motion. Springs close to critical damping: fast, no visible overshoot.
 * Stiffness values are a starting point; they get tuned against Perfetto traces
 * on the device, not by eye on a screenshot.
 */
object LrMotion {
    /** Panels, drawer, sheets: follows the finger, settles in ~250 ms. */
    fun <T> panel(): SpringSpec<T> = spring(dampingRatio = 0.92f, stiffness = 520f)

    /** Small state changes: toggles, tags, press feedback. */
    fun <T> quick(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 1400f)

    /** Content fading in after data arrives. */
    const val FADE_MS = 160

    /** Scale applied while a pressable element is held. */
    const val PRESS_SCALE = 0.96f
}

/** LR Center: control, precision, stability. Emerald family on a green-tinted graphite. */
object LrCenterPalette {
    val Ground = Color(0xFF0B1411)
    val Surface = Color(0xFF111C18)
    val Emerald = Color(0xFF0F7A55)
    val Jade = Color(0xFF2FA37A)
    val Mint = Color(0xFF9FE3C3)
    val ColdWhite = Color(0xFFEAF3F8)
}

/** LR Gaming: performance, speed. Amber leads, dark violet supports, on near-black. */
object LrGamingPalette {
    val Ground = Color(0xFF100B17)
    val Surface = Color(0xFF17101F)
    val Amber = Color(0xFFF2A03A)
    val Ember = Color(0xFFE37A22)
    val Violet = Color(0xFF6E4FD0)
    val Night = Color(0xFF2A1A4D)
}
