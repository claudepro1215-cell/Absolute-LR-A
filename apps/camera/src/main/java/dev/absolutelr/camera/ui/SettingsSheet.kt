package dev.absolutelr.camera.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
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
) {
    LrSheet(visible = visible, onDismiss = onDismiss) {
        Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
            LrText("Ajustes", style = Lr.type.headline)
            Spacer(Modifier.height(LrSpacing.xs))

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
