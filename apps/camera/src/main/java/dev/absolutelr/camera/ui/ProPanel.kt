package dev.absolutelr.camera.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.absolutelr.camera.CameraUiState
import dev.absolutelr.camera.ProSettings
import dev.absolutelr.camera.WbPreset
import dev.absolutelr.camera.gallery.shutterLabel
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrMotion
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

private enum class ProParam(val short: String) { ISO("ISO"), SHUTTER("S"), EV("EV"), WB("WB"), FOCUS("MF") }

private val IsoStops = listOf(50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800)
private val ShutterStops: List<Long> = listOf(8000, 4000, 2000, 1000, 500, 250, 125, 60, 30, 15, 8, 4, 2).map { 1_000_000_000L / it } +
    listOf(1_000_000_000L, 2_000_000_000L, 4_000_000_000L, 8_000_000_000L)

/**
 * LR Pro controls: a chip per parameter, and a ruler for the selected one.
 * Every option comes from the camera's own reported ranges; "A" returns a parameter to auto.
 */
@Composable
internal fun ProPanel(state: CameraUiState, iconRotation: Float, onChange: ((ProSettings) -> ProSettings) -> Unit) {
    val caps = state.proCaps
    val pro = state.pro
    var open by remember { mutableStateOf<ProParam?>(null) }

    val isoOptions = remember(caps.isoRange) { caps.isoRange?.let { r -> IsoStops.filter { it in r } }.orEmpty() }
    val shutterOptions = remember(caps.shutterRangeNs) { caps.shutterRangeNs?.let { r -> ShutterStops.filter { it in r } }.orEmpty() }
    val evOptions = remember(caps.evRange) { caps.evRange.toList() }
    val focusSteps = 24

    Column(Modifier.fillMaxWidth().padding(bottom = LrSpacing.m), horizontalAlignment = Alignment.CenterHorizontally) {
        when (open) {
            ProParam.ISO -> Ruler(
                labels = listOf("A") + isoOptions.map { it.toString() },
                index = pro.iso?.let { isoOptions.indexOf(it) + 1 } ?: 0,
                onIndex = { i -> onChange { it.copy(iso = if (i == 0) null else isoOptions[i - 1]) } },
            )
            ProParam.SHUTTER -> Ruler(
                labels = listOf("A") + shutterOptions.map { shutterLabel(it / 1e9) },
                index = pro.shutterNs?.let { shutterOptions.indexOf(it) + 1 } ?: 0,
                onIndex = { i -> onChange { it.copy(shutterNs = if (i == 0) null else shutterOptions[i - 1]) } },
            )
            ProParam.EV -> Ruler(
                labels = evOptions.map { String.format(Locale.ROOT, "%+.1f", it * caps.evStep) },
                index = evOptions.indexOf(pro.ev).coerceAtLeast(0),
                onIndex = { i -> onChange { it.copy(ev = evOptions[i]) } },
            )
            ProParam.WB -> Ruler(
                labels = WbPreset.entries.map { it.label },
                index = pro.wb.ordinal,
                onIndex = { i -> onChange { it.copy(wb = WbPreset.entries[i]) } },
            )
            ProParam.FOCUS -> Ruler(
                labels = listOf("AF") + (0..focusSteps).map { s -> distanceLabel(caps.minFocusDiopters * s / focusSteps) },
                index = pro.focusDiopters?.let { d -> (d / caps.minFocusDiopters.coerceAtLeast(0.01f) * focusSteps).roundToInt() + 1 } ?: 0,
                onIndex = { i -> onChange { it.copy(focusDiopters = if (i == 0) null else caps.minFocusDiopters * (i - 1) / focusSteps) } },
            )
            null -> Unit
        }
        if (open != null) Spacer(Modifier.height(LrSpacing.s))

        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = LrSpacing.m),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val manual = caps.manualSensor
            ProChip("ISO", pro.iso?.toString() ?: "A", open == ProParam.ISO, enabled = manual && isoOptions.isNotEmpty(), iconRotation) {
                open = if (open == ProParam.ISO) null else ProParam.ISO
            }
            ProChip("S", pro.shutterNs?.let { shutterLabel(it / 1e9) } ?: "A", open == ProParam.SHUTTER, enabled = manual && shutterOptions.isNotEmpty(), iconRotation) {
                open = if (open == ProParam.SHUTTER) null else ProParam.SHUTTER
            }
            val manualExposure = pro.iso != null || pro.shutterNs != null
            ProChip("EV", String.format(Locale.ROOT, "%+.1f", pro.ev * caps.evStep), open == ProParam.EV, enabled = !manualExposure && evOptions.size > 1, iconRotation) {
                open = if (open == ProParam.EV) null else ProParam.EV
            }
            ProChip("WB", pro.wb.label, open == ProParam.WB, enabled = true, iconRotation) {
                open = if (open == ProParam.WB) null else ProParam.WB
            }
            ProChip("MF", pro.focusDiopters?.let { distanceLabel(it) } ?: "AF", open == ProParam.FOCUS, enabled = caps.minFocusDiopters > 0f, iconRotation) {
                open = if (open == ProParam.FOCUS) null else ProParam.FOCUS
            }
            ProChip("RAW", if (pro.raw) "ON" else "OFF", pro.raw, enabled = caps.rawSupported, iconRotation) {
                onChange { it.copy(raw = !it.raw) }
            }
        }
        if (!caps.manualSensor) {
            LrText(
                "Esta cámara no expone control manual de ISO y obturación a apps independientes.",
                style = Lr.type.caption,
                color = Lr.colors.textTertiary,
                modifier = Modifier.padding(top = LrSpacing.xs),
            )
        }
    }
}

private fun distanceLabel(diopters: Float): String = when {
    diopters <= 0.001f -> "∞"
    1f / diopters >= 1f -> String.format(Locale.ROOT, "%.1f m", 1f / diopters)
    else -> "${(100f / diopters).roundToInt()} cm"
}

@Composable
private fun ProChip(title: String, value: String, selected: Boolean, enabled: Boolean, rotation: Float, onClick: () -> Unit) {
    val border by animateColorAsState(if (selected) Lr.colors.accent else Color.White.copy(alpha = 0.1f), LrMotion.quick(), label = "chipBorder")
    Column(
        Modifier
            .clip(LrShapes.small)
            .background(Color(0x99080B10))
            .border(1.dp, border, LrShapes.small)
            .lrPressable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .graphicsLayer { rotationZ = rotation; alpha = if (enabled) 1f else 0.4f },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LrText(title, style = Lr.type.caption, color = Lr.colors.textTertiary)
        LrText(value, style = Lr.type.numeric, color = if (selected) Lr.colors.accent else Lr.colors.textPrimary)
    }
}

/** Horizontal dial: drag to move between discrete values, with tick marks. */
@Composable
private fun Ruler(labels: List<String>, index: Int, onIndex: (Int) -> Unit) {
    if (labels.isEmpty()) return
    val current by rememberUpdatedState(index)
    val callback by rememberUpdatedState(onIndex)
    var pos by remember { mutableFloatStateOf(index.toFloat()) }
    if (abs(pos - index) >= 1f) pos = index.toFloat()
    val accent = Lr.colors.accent
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        LrText(labels.getOrElse(index) { "" }, style = Lr.type.title, color = accent)
        Box(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .pointerInput(labels.size) {
                    val stepPx = 22.dp.toPx()
                    detectHorizontalDragGestures(onDragEnd = { pos = current.toFloat() }) { change, dx ->
                        change.consume()
                        pos = (pos - dx / stepPx).coerceIn(0f, (labels.size - 1).toFloat())
                        val i = pos.roundToInt()
                        if (i != current) callback(i)
                    }
                },
        ) {
            Canvas(Modifier.fillMaxWidth().height(34.dp)) {
                val step = 22.dp.toPx()
                val cx = size.width / 2
                for (i in labels.indices) {
                    val x = cx + (i - pos) * step
                    if (x < -step || x > size.width + step) continue
                    val major = i == 0 || i % 3 == 0
                    val fade = 1f - (abs(x - cx) / (size.width / 2)).coerceIn(0f, 1f)
                    val h = if (major) 16.dp.toPx() else 9.dp.toPx()
                    drawLine(
                        Color.White.copy(alpha = 0.25f + 0.6f * fade),
                        Offset(x, size.height - h), Offset(x, size.height), 1.5.dp.toPx(),
                    )
                }
                drawLine(accent, Offset(cx, 0f), Offset(cx, size.height), 2.dp.toPx())
            }
        }
    }
}

// ===================================================================== level sensor

internal class Tilt(val roll: Float, val snap: Float, val flat: Boolean) {
    val deviation: Float get() = roll - snap
}

/** Device roll from TYPE_GRAVITY, smoothed. Null if the sensor is missing. */
@Composable
internal fun rememberTilt(): Tilt? {
    val context = LocalContext.current
    var tilt by remember { mutableStateOf<Tilt?>(null) }
    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
        var smooth = Float.NaN
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                val roll = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
                smooth = if (smooth.isNaN() || abs(roll - smooth) > 90f) roll else smooth + (roll - smooth) * 0.2f
                val snap = (smooth / 90f).roundToInt() * 90f
                tilt = Tilt(smooth, snap, flat = abs(z) > 8.3f)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(listener) }
    }
    return tilt
}
