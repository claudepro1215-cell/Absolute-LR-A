package dev.absolutelr.camera.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.absolutelr.camera.CameraUi
import dev.absolutelr.camera.capture.ProSettings
import dev.absolutelr.camera.capture.ShotPlanner
import dev.absolutelr.camera.capture.WbPreset
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private enum class ProItem(val label: String) { ISO("ISO"), SHUTTER("TIEMPO"), EV("EV"), WB("BLANCO"), FOCUS("FOCO"), RAW("RAW") }

/** Logarithmic scale: every step of the slider changes the light by the same factor. */
object LogScale {
    fun toUnit(v: Double, min: Double, max: Double) = (ln(v / min) / ln(max / min)).toFloat().coerceIn(0f, 1f)
    fun fromUnit(u: Float, min: Double, max: Double) = min * (max / min).pow(u.toDouble())

    /** Photographic values in thirds of a stop. */
    fun snapIso(v: Double): Int { val s = (ln(v / 100) / ln(2.0) * 3).roundToInt(); return (100 * 2.0.pow(s / 3.0)).let { x -> val q = if (x < 100) 1 else if (x < 1000) 10 else 100; (x / q).roundToInt() * q } }
    fun snapTime(ns: Double): Long { val s = (ln(ns / 1e9) / ln(2.0) * 3).roundToInt(); return (1e9 * 2.0.pow(s / 3.0)).roundToLong() }
}

/**
 * Manual controls. The row shows what the camera is really using at this moment; touching a value opens its scale and
 * touching "Auto" gives it back to the camera.
 */
@Composable
fun ProPanel(ui: CameraUi, actions: CameraActions, modifier: Modifier = Modifier) {
    var item by remember { mutableStateOf<ProItem?>(null) }
    val lens = ui.engine.lens
    val p = ui.pro
    val e = ui.engine
    Column(modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(LrShapes.large).background(Color(0xCC0B0E13)).border(1.dp, Color(0x1FF1F5F8), LrShapes.large).padding(horizontal = 8.dp, vertical = 8.dp)) {
        AnimatedContent(item, transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(90)) }, label = "pro") { open ->
            if (open != null && lens != null) Column(Modifier.padding(horizontal = 8.dp)) {
                when (open) {
                    ProItem.ISO -> {
                        val lo = lens.isoRange.first.coerceAtLeast(20).toDouble()
                        val hi = lens.isoRange.last.toDouble()
                        Scale(LogScale.toUnit((p.iso ?: e.iso ?: 100).toDouble(), lo, hi), p.iso == null, { u -> actions.pro { it.copy(iso = LogScale.snapIso(LogScale.fromUnit(u, lo, hi)).coerceIn(lens.isoRange)) } }) { actions.pro { it.copy(iso = null) } }
                    }
                    ProItem.SHUTTER -> {
                        val lo = lens.exposureRange.first.coerceAtLeast(50_000).toDouble()
                        val hi = lens.exposureRange.last.coerceAtMost(8_000_000_000).toDouble()
                        Scale(LogScale.toUnit((p.shutterNs ?: e.exposureNs ?: 10_000_000L).toDouble(), lo, hi), p.shutterNs == null, { u -> actions.pro { it.copy(shutterNs = LogScale.snapTime(LogScale.fromUnit(u, lo, hi)).coerceIn(lens.exposureRange)) } }) { actions.pro { it.copy(shutterNs = null) } }
                    }
                    ProItem.EV -> if (p.manualExposure) Hint("Con ISO o tiempo manual, la exposición la decidís vos.") else Scale((ui.evStops + 3f) / 6f, abs(ui.evStops) < 0.01f, { u -> actions.ev(u * 6f - 3f) }, auto = "0") { actions.ev(0f) }
                    ProItem.WB -> RingChips(WbPreset.entries.map { it to it.label }, p.wb, { v -> actions.pro { it.copy(wb = v) } }, Modifier.padding(vertical = 5.dp))
                    ProItem.FOCUS -> if (lens.minFocusDiopters <= 0f) Hint("Esta cámara tiene foco fijo.") else Scale((p.focusDiopters ?: e.focusDiopters ?: 0f) / lens.minFocusDiopters, p.focusDiopters == null, { u -> actions.pro { it.copy(focusDiopters = u * lens.minFocusDiopters) } }) { actions.pro { it.copy(focusDiopters = null) } }
                    ProItem.RAW -> Column(Modifier.padding(vertical = 4.dp)) {
                        RingChips(listOf(false to "Solo JPEG", true to "JPEG + DNG"), p.dng, { v -> actions.pro { it.copy(dng = v) } })
                        Hint("El DNG es el cuadro de referencia tal como salió del sensor, para revelar en otra app.")
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (i in ProItem.entries) {
                val manual = when (i) { ProItem.ISO -> p.iso != null; ProItem.SHUTTER -> p.shutterNs != null; ProItem.EV -> abs(ui.evStops) > 0.01f; ProItem.WB -> p.wb != WbPreset.AUTO; ProItem.FOCUS -> p.focusDiopters != null; ProItem.RAW -> p.dng }
                val value = when (i) {
                    ProItem.ISO -> "${p.iso ?: e.iso ?: "–"}"
                    ProItem.SHUTTER -> (p.shutterNs ?: e.exposureNs)?.let { ShotPlanner.label(it).removeSuffix(" s") + if (it >= 300_000_000L) " s" else "" } ?: "–"
                    ProItem.EV -> String.format(Locale("es", "AR"), "%+.1f", ui.evStops)
                    ProItem.WB -> p.wb.label
                    ProItem.FOCUS -> (p.focusDiopters ?: e.focusDiopters)?.let { d -> if (d < 0.05f) "∞" else if (d > 1f) "${(100 / d).roundToInt()} cm" else String.format(Locale("es", "AR"), "%.1f m", 1 / d) } ?: "–"
                    ProItem.RAW -> if (p.dng) "DNG" else "JPEG"
                }
                Column(
                    Modifier.weight(1f).heightIn(min = 46.dp).clip(LrShapes.medium).background(if (item == i) Color(0x24FFFFFF) else Color.Transparent).lrPressable(role = Role.Tab) { item = if (item == i) null else i }.padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LrText(i.label, style = Lr.type.caption.copy(fontSize = Lr.type.caption.fontSize * 0.82f), color = Lr.colors.textTertiary, maxLines = 1)
                    LrText(value, style = Lr.type.label.copy(fontFeatureSettings = "tnum"), color = if (manual) Hole.Cyan else Hole.Cold, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun Scale(unit: Float, isAuto: Boolean, onChange: (Float) -> Unit, auto: String = "Auto", onAuto: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HoleSlider(unit.coerceIn(0f, 1f), 0f..1f, onChange, Modifier.weight(1f))
        RingChips(listOf(true to auto), isAuto, { onAuto() })
    }
}

@Composable
private fun Hint(t: String) = Box(Modifier.padding(vertical = 8.dp)) { LrText(t, style = Lr.type.caption, color = Lr.colors.textTertiary) }

/** Kept here so the preview on the build server and the phone show the same example. */
internal val proExample = ProSettings(iso = 200, shutterNs = 4_000_000)
