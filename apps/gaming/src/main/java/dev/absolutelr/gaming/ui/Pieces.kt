package dev.absolutelr.gaming.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.absolutelr.gaming.profile.Outcome
import dev.absolutelr.gaming.profile.Result
import dev.absolutelr.gaming.profile.Step

/** Where the content may go: past the rail, and away from the camera of the screen. */
val LocalEdges = staticCompositionLocalOf { PaddingValues(start = 100.dp, end = 28.dp, top = 16.dp, bottom = 14.dp) }

/** Who knows the icons of the games. */
class Icons(val now: (String) -> Bitmap?, val load: suspend (String) -> Bitmap?)
val LocalIcons = staticCompositionLocalOf { Icons({ null }, { null }) }

@Composable
fun GameIcon(pkg: String, label: String, size: Dp, modifier: Modifier = Modifier) {
    val source = LocalIcons.current
    var icon by remember(pkg) { mutableStateOf(source.now(pkg)) }
    LaunchedEffect(pkg) { if (icon == null) icon = source.load(pkg) }
    val b = icon
    Box(modifier.size(size).clip(CircleShape).background(Horizon.Coal), contentAlignment = Alignment.Center) {
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Say(label.take(1), style = Type.title, color = Horizon.Titanium)
    }
}

/** The mark of LR Gaming (tools/brand/gaming_mark.svg): a ring of light that something has just cut through. */
private object Geo {
    fun p(d: String): Path = PathParser().parsePathString(d).toPath()
    val ring = p("M70,256 A186,186 0 1,1 442,256 A186,186 0 1,1 70,256 Z M132,240 A146,146 0 1,0 424,240 A146,146 0 1,0 132,240 Z").apply { fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd }
    val gap = p("M2,351 Q243.3,382.7 510,167 Q191.9,240.5 2,351 Z")
    val blade = p("M6,350 Q224.5,327.9 506,168 Q199.5,259.4 6,350 Z")
}

@Composable
fun HoleMark(modifier: Modifier = Modifier) {
    val ring = remember { Brush.linearGradient(0f to Color(0xFFFFC9B8), 0.10f to Color(0xFFFF4A3C), 0.36f to Color(0xFFE0101E), 0.74f to Color(0xFF8A0713), 1f to Color(0xFF52040C), start = Offset(78f, 300f), end = Offset(420f, 150f)) }
    val blade = remember { Brush.horizontalGradient(0f to Color(0x008E0814), 0.14f to Color(0xFFD20F1C), 0.35f to Color(0xFFFFF4EE), 0.47f to Color(0xFFFF4A3C), 0.80f to Color(0xFFC40D1A), 1f to Color(0x008E0814), startX = 20f, endX = 492f) }
    Canvas(modifier) {
        val s = size.minDimension / 500f
        translate((size.width - 512f * s) / 2, (size.height - 512f * s) / 2) {
            scale(s, s, Offset.Zero) {
                drawCircle(Color.Black, 150f, Offset(272f, 244f))
                drawPath(Geo.ring, ring)
                drawPath(Geo.gap, Horizon.Void)
                drawPath(Geo.blade, blade)
            }
        }
    }
}

/** One change of a profile: lit if it can be done, dark if something is missing. After applying it, what really happened. */
@Composable
fun StepLine(step: Step, possible: Boolean, outcome: Outcome? = null, full: Boolean = false, modifier: Modifier = Modifier) {
    val good = outcome?.good ?: possible
    val waiting = outcome?.result == Result.REOPEN
    Row(modifier.padding(vertical = if (full) 6.dp else 3.dp), verticalAlignment = if (full) Alignment.Top else Alignment.CenterVertically) {
        Canvas(Modifier.padding(top = if (full) 4.dp else 0.dp).size(12.dp)) {
            val r = size.minDimension / 2 - 1.5.dp.toPx()
            if (good) { drawCircle(Horizon.Void, r); photon(center, r, 2.dp.toPx(), -50f) } else drawCircle(if (waiting) Horizon.Flare else Horizon.Dim, r, style = Stroke(1.2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 2.5.dp.toPx()))))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Say(step.title, style = if (full) Type.body else Type.small, color = if (good) Horizon.Ice else Horizon.Titanium, lines = 1)
            val note = when { outcome != null -> outcome.note; !possible -> "Falta: ${step.need.label.lowercase()}"; full -> null; else -> null }
            if (full) Say(step.effect, style = Type.small, color = Horizon.Titanium)
            if (note != null && (full || !good)) Say(note, style = Type.small, color = if (good) Horizon.Flare else Horizon.Dim, lines = if (full) 3 else 1)
        }
    }
}
