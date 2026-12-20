package dev.absolutelr.camera.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import dev.absolutelr.camera.engine.ColorLook
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.absolutelr.camera.CameraSettings
import dev.absolutelr.camera.CameraUiState
import dev.absolutelr.camera.CapturePriority
import dev.absolutelr.camera.PhotoAspect
import dev.absolutelr.camera.PhotoResolution
import dev.absolutelr.camera.VideoQualityPref
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrSegmented
import dev.absolutelr.design.LrSettingRow
import dev.absolutelr.design.LrSheet
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrSwitch
import dev.absolutelr.design.LrText
import java.util.Locale

@Composable
internal fun SettingsSheet(
    visible: Boolean,
    state: CameraUiState,
    settings: CameraSettings,
    onDismiss: () -> Unit,
    onChange: (needsRebind: Boolean, change: (CameraSettings) -> CameraSettings) -> Unit,
    onProbeHighRes: () -> Unit = {},
) {
    LrSheet(visible = visible, onDismiss = onDismiss) {
        Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
            LrText("Ajustes", style = Lr.type.headline)
            Spacer(Modifier.height(LrSpacing.xs))

            val caps = state.rawCaps
            LrSettingRow(
                "Motor de foto",
                detail = when {
                    caps == null && state.rawProbed -> "Esta cámara no entrega RAW a apps: se usa el procesado del sistema"
                    settings.rawEngine -> "LR Fusion revela ráfagas RAW del sensor (Foto, Noche, HDR, Detalle)"
                    else -> "JPEG procesado por el sistema"
                },
            ) {
                LrSegmented(
                    listOf(true to "LR Fusion", false to "Sistema"),
                    settings.rawEngine,
                    { v -> onChange(true) { it.copy(rawEngine = v) } },
                )
            }
            LrText("Perfil de color", style = Lr.type.body, modifier = Modifier.padding(top = LrSpacing.s))
            LrText(lookDescription(settings.look), style = Lr.type.caption, color = Lr.colors.textTertiary)
            Spacer(Modifier.height(LrSpacing.s))
            LrSegmented(
                ColorLook.entries.map { it to it.label },
                settings.look,
                { v -> onChange(false) { it.copy(look = v) } },
                Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(LrSpacing.s))
            if (settings.look == ColorLook.CUSTOM) {
                LookSlider("Saturación", settings.lookSaturation) { v -> onChange(false) { it.copy(lookSaturation = v) } }
                LookSlider("Contraste", settings.lookContrast) { v -> onChange(false) { it.copy(lookContrast = v) } }
                LookSlider("Temperatura", settings.lookTemperature) { v -> onChange(false) { it.copy(lookTemperature = v) } }
                LookSlider("Tono (verde ↔ magenta)", settings.lookTint) { v -> onChange(false) { it.copy(lookTint = v) } }
            }

            val res = state.photoResolution
            val current = if (res != null) {
                String.format(Locale.ROOT, "Ahora: %d × %d · %.1f MP", res.width, res.height, res.width.toLong() * res.height / 1e6)
            } else {
                "Se muestra al abrir el modo foto"
            }
            LrSettingRow("Resolución de foto", detail = current) {
                LrSegmented(
                    listOf(PhotoResolution.STANDARD to "Estándar", PhotoResolution.MAXIMUM to "Máxima"),
                    settings.resolution,
                    { v -> onChange(true) { it.copy(resolution = v) } },
                )
            }
            LrSettingRow("Formato") {
                LrSegmented(
                    listOf(PhotoAspect.R4_3 to "4:3", PhotoAspect.R16_9 to "16:9"),
                    settings.aspect,
                    { v -> onChange(true) { it.copy(aspect = v) } },
                )
            }
            LrSettingRow("Calidad JPEG") {
                LrSegmented(listOf(85 to "85", 95 to "95", 100 to "100"), settings.jpegQuality, { v -> onChange(true) { it.copy(jpegQuality = v) } })
            }
            LrSettingRow("Prioridad", detail = "Velocidad reduce el retardo del obturador") {
                LrSegmented(
                    listOf(CapturePriority.SPEED to "Velocidad", CapturePriority.QUALITY to "Calidad"),
                    settings.priority,
                    { v -> onChange(true) { it.copy(priority = v) } },
                )
            }
            val qualities = state.videoQualities.ifEmpty { listOf(VideoQualityPref.HD, VideoQualityPref.FHD, VideoQualityPref.UHD) }
            LrSettingRow("Video", detail = if (state.videoQualities.isEmpty()) "Se confirma al abrir el modo video" else null) {
                LrSegmented(
                    qualities.map { it to it.label() },
                    settings.videoQuality,
                    { v -> onChange(true) { it.copy(videoQuality = v) } },
                )
            }
            LrSettingRow("Cuadros por segundo", detail = "60 fps en 4K si la cámara lo admite; el valor real se ve arriba en el visor") {
                LrSegmented(listOf(30 to "30", 60 to "60"), settings.videoFps, { v -> onChange(true) { it.copy(videoFps = v) } })
            }
            LrSettingRow("Estabilización de video", detail = "Puede limitar 4K a 30 fps") {
                LrSwitch(settings.videoStabilization, { v -> onChange(true) { it.copy(videoStabilization = v) } })
            }
            LrSettingRow("Sonido del obturador") {
                LrSwitch(settings.shutterSound, { v -> onChange(false) { it.copy(shutterSound = v) } })
            }
            LrSettingRow("Espejar cámara frontal", detail = "Guarda la selfie como se ve en pantalla") {
                LrSwitch(settings.mirrorFront, { v -> onChange(false) { it.copy(mirrorFront = v) } })
            }
            LrSettingRow("Cuadrícula") {
                LrSwitch(settings.grid, { v -> onChange(false) { it.copy(grid = v) } })
            }
            LrSettingRow("Nivel", detail = "Línea de horizonte con el sensor de gravedad") {
                LrSwitch(settings.level, { v -> onChange(false) { it.copy(level = v) } })
            }
            LrText("Asistentes del modo Pro", style = Lr.type.label, color = Lr.colors.textSecondary, modifier = Modifier.padding(top = LrSpacing.m))
            LrSettingRow("Histograma") {
                LrSwitch(settings.histogram, { v -> onChange(false) { it.copy(histogram = v) } })
            }
            LrSettingRow("Zebra", detail = "Rayas sobre las luces quemadas") {
                LrSwitch(settings.zebra, { v -> onChange(false) { it.copy(zebra = v) } })
            }
            LrSettingRow("Focus peaking", detail = "Resalta en cian los bordes en foco") {
                LrSwitch(settings.peaking, { v -> onChange(false) { it.copy(peaking = v) } })
            }
            LrText("Sensor (diagnóstico)", style = Lr.type.label, color = Lr.colors.textSecondary, modifier = Modifier.padding(top = LrSpacing.m))
            LrText(sensorReport(state), style = Lr.type.caption, color = Lr.colors.textTertiary)
            Spacer(Modifier.height(LrSpacing.s))
            dev.absolutelr.design.LrButton(
                if (state.hiResRunning) "Probando…" else "Probar 50 / 200 MP",
                onProbeHighRes,
                style = dev.absolutelr.design.LrButtonStyle.Secondary,
            )
            state.hiResReport?.let { LrText(it, style = Lr.type.caption, color = Lr.colors.textSecondary, modifier = Modifier.padding(top = LrSpacing.s)) }
            Spacer(Modifier.height(LrSpacing.s))
            LrText(
                "Noche y HDR fusionan varios cuadros reales con un motor propio (sin IA). " +
                    "Detalle usa la mayor resolución que el sistema le da a una app independiente; el valor real se muestra sin interpolar.",
                style = Lr.type.caption,
                color = Lr.colors.textTertiary,
                modifier = Modifier.padding(bottom = LrSpacing.s),
            )
        }
    }
}

private fun VideoQualityPref.label() = when (this) {
    VideoQualityPref.HD -> "720p"
    VideoQualityPref.FHD -> "1080p"
    VideoQualityPref.UHD -> "4K"
}

/** What this lens really gives an independent app. Read from Camera2; nothing estimated. */
private fun sensorReport(state: CameraUiState): String {
    val oem = "Procesado Xiaomi para apps (extensiones): " + (state.oemExtensions.joinToString().ifEmpty { "ninguno" })
    val c = state.rawCaps ?: return (if (state.rawProbed) "Sin RAW_SENSOR para apps en esta cámara." else "Se lee al abrir la cámara.") + "\n" + oem
    val cfa = listOf("RGGB", "GRBG", "GBRG", "BGGR").getOrElse(c.cfa) { "?" }
    val maxRes = c.maxResolutionRaw
    val uhr = when {
        c.ultraHighResolution && maxRes != null ->
            String.format(Locale.ROOT, "anunciada: RAW máximo %d×%d (%.1f MP)", maxRes.width, maxRes.height, maxRes.width * maxRes.height / 1e6)
        c.ultraHighResolution -> "anunciada, sin tamaños RAW máximos"
        else -> "no anunciada a apps (sin SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)"
    }
    return String.format(
        Locale.ROOT,
        "RAW %d×%d (%.1f MP) · CFA %s · nivel de blanco %d\nISO %d–%d · mapa de sombreado: %s\nGanancia digital del ISP: %s\nUltra alta resolución: %s\n%s",
        c.rawSize.width, c.rawSize.height, c.rawMegapixels, cfa, c.white, c.isoRange.lower, c.isoRange.upper,
        if (c.lensShadingMap) "sí" else "no",
        c.postRawBoostRange?.let { "${it.lower / 100.0}× – ${it.upper / 100.0}× (LR Fusion la compensa)" } ?: "no publicada",
        uhr, oem,
    )
}

@Composable
private fun LookSlider(title: String, value: Float, onChange: (Float) -> Unit) {
    val accent = Lr.colors.accent
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        LrText(title, style = Lr.type.caption, color = Lr.colors.textSecondary, modifier = Modifier.width(140.dp))
        Canvas(
            Modifier
                .weight(1f)
                .height(28.dp)
                .pointerInput(Unit) {
                    detectTapGestures { p -> change(((p.x / size.width) * 2f - 1f).coerceIn(-1f, 1f)) }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { ch, dx ->
                        ch.consume()
                        change((current + dx / size.width * 2f).coerceIn(-1f, 1f))
                    }
                },
        ) {
            val y = size.height / 2
            drawLine(Color.White.copy(alpha = 0.18f), Offset(0f, y), Offset(size.width, y), 3.dp.toPx(), StrokeCap.Round)
            val x = (value + 1f) / 2f * size.width
            drawLine(accent, Offset(size.width / 2, y), Offset(x, y), 3.dp.toPx(), StrokeCap.Round)
            drawCircle(Color.White, 8.dp.toPx(), Offset(x, y))
        }
        LrText(String.format(Locale.ROOT, "%+.0f", value * 100), style = Lr.type.numeric, modifier = Modifier.width(44.dp))
    }
}

private fun lookDescription(l: ColorLook) = when (l) {
    ColorLook.NATURAL -> "Colores equilibrados y fieles, contraste suave"
    ColorLook.VIVID -> "Colores intensos y profundos, cielos y verdes más ricos, piel protegida"
    ColorLook.DYNAMIC -> "Más contraste y contraste local, sombras y luces trabajadas"
    ColorLook.CUSTOM -> "Saturación, contraste, temperatura y tono a mano"
}
