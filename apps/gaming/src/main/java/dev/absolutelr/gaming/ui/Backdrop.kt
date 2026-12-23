package dev.absolutelr.gaming.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import dev.absolutelr.gaming.hole.HoleControl
import dev.absolutelr.gaming.hole.HoleQuality
import dev.absolutelr.gaming.hole.HoleView
import dev.absolutelr.gaming.hole.Mood
import dev.absolutelr.gaming.hole.Pose

/** The hole behind the interface, or its still version if the phone cannot draw it. */
@Composable
fun Backdrop(control: HoleControl, pose: Pose, mood: Mood, quality: HoleQuality, calm: Boolean) {
    var able by remember { mutableStateOf(true) }
    LaunchedEffect(pose, quality, calm) { control.aim(pose) }
    LaunchedEffect(mood, quality, calm) { control.feel(mood) }
    if (able) key(quality, calm) { AndroidView({ HoleView(it, control, quality, calm) { able = false } }, Modifier.fillMaxSize()) } else Still(pose)
}

@Composable
private fun Still(pose: Pose) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val r = maxHeight * pose.shadow
    val w = r * 432f / 101f
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width * pose.cx, size.height * pose.cy)
        drawRect(Horizon.Void)
        drawCircle(Brush.radialGradient(listOf(Horizon.Ultramarine.copy(alpha = 0.45f * pose.gain), Color.Transparent), c, size.height * pose.shadow * 4.6f), size.height * pose.shadow * 4.6f, c)
    }
    Box(Modifier.offset(maxWidth * pose.cx - w / 2, maxHeight * pose.cy - w / 2).size(w).graphicsLayer { alpha = pose.gain; rotationZ = -Math.toDegrees(pose.roll.toDouble()).toFloat() }) { HoleMark(Modifier.fillMaxSize()) }
}
