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
    Box(modifier.size(size).clip(CircleShape).background(Horizon.Marine), contentAlignment = Alignment.Center) {
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Say(label.take(1), style = Type.title, color = Horizon.Titanium)
    }
}

private object Geo {
    fun p(d: String): Path = PathParser().parsePathString(d).toPath()
    val far = p("M40,262 A216,30 0 0,1 472,262")
    val near = p("M40,262 A216,30 0 0,0 472,262")
    val top = p("M122,262 C122,150 186,116 256,116 C326,116 390,150 390,262")
    val bottom = p("M150,268 C156,352 204,378 256,378 C308,378 356,352 362,268")
}

/** The black hole of ABSOLUTE LR, same geometry (tools/brand/absolute_mark.svg), lit in ultramarine. */
@Composable
fun HoleMark(modifier: Modifier = Modifier) {
    val disk = remember { Brush.horizontalGradient(0f to Color(0x002A35FF), 0.16f to Color(0xB32A35FF), 0.36f to Color(0xFF8FC6FF), 0.46f to Color.White, 0.62f to Color(0xFF55A8FF), 0.84f to Color(0x992A35FF), 1f to Color(0x002A35FF), startX = 40f, endX = 472f) }
    val halo = remember { Brush.horizontalGradient(0f to Color(0x002A35FF), 0.10f to Color(0x8C2A35FF), 0.34f to Color(0xFFD6EAFF), 0.66f to Color(0xFF4560FF), 0.90f to Color(0x802A35FF), 1f to Color(0x002A35FF), startX = 120f, endX = 392f) }
    Canvas(modifier) {
        val s = size.minDimension / 432f // the mark fills 432 of its 512 units
        translate((size.width - 512f * s) / 2, (size.height - 512f * s) / 2) {
            scale(s, s, Offset.Zero) {
                val c = Offset(256f, 256f)
                drawPath(Geo.far, disk, 0.6f, Stroke(5f))
                drawPath(Geo.top, halo, style = Stroke(17f, cap = StrokeCap.Round))
                drawPath(Geo.bottom, halo, 0.7f, Stroke(8f, cap = StrokeCap.Round))
                drawCircle(Color(0xFF7CA6FF), 104f, c, style = Stroke(5f))
                drawCircle(Horizon.Void, 101f, c)
                drawPath(Geo.near, disk, style = Stroke(17f, cap = StrokeCap.Round))
            }
        }
    }
}

/** One change of a profile: lit if it can be done, dark if something is missing. After applying it, what really happened. */
@Composable
fun StepLine(step: Step, possible: Boolean, outcome: Outcome? = null, full: Boolean = false, modifier: Modifier = Modifier) {
    val good = outcome?.let { it.result == Result.DONE } ?: possible
    val waiting = outcome?.result == Result.REOPEN
    Row(modifier.padding(vertical = if (full) 6.dp else 3.dp), verticalAlignment = if (full) Alignment.Top else Alignment.CenterVertically) {
        Canvas(Modifier.padding(top = if (full) 4.dp else 0.dp).size(12.dp)) {
            val r = size.minDimension / 2 - 1.5.dp.toPx()
            if (good) { drawCircle(Horizon.Void, r); photon(center, r, 2.dp.toPx(), -50f) } else drawCircle(if (waiting) Horizon.Electric else Horizon.Dim, r, style = Stroke(1.2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 2.5.dp.toPx()))))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Say(step.title, style = if (full) Type.body else Type.small, color = if (good) Horizon.Ice else Horizon.Titanium, lines = 1)
            val note = when { outcome != null -> outcome.note; !possible -> "Falta: ${step.need.label.lowercase()}"; full -> null; else -> null }
            if (full) Say(step.effect, style = Type.small, color = Horizon.Titanium)
            if (note != null && (full || !good)) Say(note, style = Type.small, color = if (good) Horizon.Electric else Horizon.Dim, lines = if (full) 3 else 1)
        }
    }
}
