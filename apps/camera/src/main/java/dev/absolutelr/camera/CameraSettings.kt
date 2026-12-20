package dev.absolutelr.camera

import android.content.Context
import dev.absolutelr.camera.engine.ColorLook
import dev.absolutelr.camera.engine.LookSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PhotoResolution { STANDARD, MAXIMUM }
enum class CapturePriority { SPEED, QUALITY }
enum class PhotoAspect { R4_3, R16_9 }
enum class VideoQualityPref { HD, FHD, UHD }

data class CameraSettings(
    val resolution: PhotoResolution = PhotoResolution.STANDARD,
    val jpegQuality: Int = 95,
    val priority: CapturePriority = CapturePriority.QUALITY,
    val aspect: PhotoAspect = PhotoAspect.R4_3,
    val videoQuality: VideoQualityPref = VideoQualityPref.FHD,
    val videoFps: Int = 60,
    /** Electronic stabilization; at 4K it can force 30 fps, so it is off by default. */
    val videoStabilization: Boolean = false,
    val grid: Boolean = false,
    val shutterSound: Boolean = true,
    val mirrorFront: Boolean = true,
    val timerSeconds: Int = 0,
    val zebra: Boolean = true,
    val peaking: Boolean = false,
    val histogram: Boolean = true,
    val level: Boolean = true,
    /** LR Fusion: develop Foto/Noche/HDR/Detalle from RAW bursts (falls back automatically if the camera has no RAW). */
    val rawEngine: Boolean = true,
    val look: ColorLook = ColorLook.VIVID,
    val lookSaturation: Float = 0f,
    val lookContrast: Float = 0f,
    val lookTemperature: Float = 0f,
    val lookTint: Float = 0f,
) {
    val lookSettings: LookSettings get() = LookSettings(look, lookSaturation, lookContrast, lookTemperature, lookTint)
}

class CameraSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("lr_camera", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<CameraSettings> = _settings.asStateFlow()
    val current: CameraSettings get() = _settings.value

    fun update(change: (CameraSettings) -> CameraSettings) {
        val s = change(_settings.value)
        _settings.value = s
        prefs.edit()
            .putString("resolution", s.resolution.name)
            .putInt("jpeg", s.jpegQuality)
            .putString("priority", s.priority.name)
            .putString("aspect", s.aspect.name)
            .putString("video", s.videoQuality.name)
            .putInt("video_fps", s.videoFps)
            .putBoolean("video_stab", s.videoStabilization)
            .putBoolean("grid", s.grid)
            .putBoolean("sound", s.shutterSound)
            .putBoolean("mirror", s.mirrorFront)
            .putInt("timer", s.timerSeconds)
            .putBoolean("zebra", s.zebra)
            .putBoolean("peaking", s.peaking)
            .putBoolean("histogram", s.histogram)
            .putBoolean("level", s.level)
            .putBoolean("raw", s.rawEngine)
            .putString("look", s.look.name)
            .putFloat("look_sat", s.lookSaturation)
            .putFloat("look_con", s.lookContrast)
            .putFloat("look_temp", s.lookTemperature)
            .putFloat("look_tint", s.lookTint)
            .apply()
    }

    private fun load(): CameraSettings {
        val d = CameraSettings()
        return CameraSettings(
            resolution = enumOr(prefs.getString("resolution", null), d.resolution),
            jpegQuality = prefs.getInt("jpeg", d.jpegQuality).coerceIn(50, 100),
            priority = enumOr(prefs.getString("priority", null), d.priority),
            aspect = enumOr(prefs.getString("aspect", null), d.aspect),
            videoQuality = enumOr(prefs.getString("video", null), d.videoQuality),
            videoFps = prefs.getInt("video_fps", d.videoFps).let { if (it == 30) 30 else 60 },
            videoStabilization = prefs.getBoolean("video_stab", d.videoStabilization),
            grid = prefs.getBoolean("grid", d.grid),
            shutterSound = prefs.getBoolean("sound", d.shutterSound),
            mirrorFront = prefs.getBoolean("mirror", d.mirrorFront),
            timerSeconds = prefs.getInt("timer", d.timerSeconds),
            zebra = prefs.getBoolean("zebra", d.zebra),
            peaking = prefs.getBoolean("peaking", d.peaking),
            histogram = prefs.getBoolean("histogram", d.histogram),
            level = prefs.getBoolean("level", d.level),
            rawEngine = prefs.getBoolean("raw", d.rawEngine),
            look = enumOr(prefs.getString("look", null), d.look),
            lookSaturation = prefs.getFloat("look_sat", 0f).coerceIn(-1f, 1f),
            lookContrast = prefs.getFloat("look_con", 0f).coerceIn(-1f, 1f),
            lookTemperature = prefs.getFloat("look_temp", 0f).coerceIn(-1f, 1f),
            lookTint = prefs.getFloat("look_tint", 0f).coerceIn(-1f, 1f),
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
}
