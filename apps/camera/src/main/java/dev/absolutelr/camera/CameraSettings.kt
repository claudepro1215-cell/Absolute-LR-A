package dev.absolutelr.camera

import android.content.Context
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
    val grid: Boolean = false,
    val shutterSound: Boolean = true,
    val mirrorFront: Boolean = true,
    val timerSeconds: Int = 0,
    val zebra: Boolean = true,
    val peaking: Boolean = false,
    val histogram: Boolean = true,
    val level: Boolean = true,
)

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
            .putBoolean("grid", s.grid)
            .putBoolean("sound", s.shutterSound)
            .putBoolean("mirror", s.mirrorFront)
            .putInt("timer", s.timerSeconds)
            .putBoolean("zebra", s.zebra)
            .putBoolean("peaking", s.peaking)
            .putBoolean("histogram", s.histogram)
            .putBoolean("level", s.level)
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
            grid = prefs.getBoolean("grid", d.grid),
            shutterSound = prefs.getBoolean("sound", d.shutterSound),
            mirrorFront = prefs.getBoolean("mirror", d.mirrorFront),
            timerSeconds = prefs.getInt("timer", d.timerSeconds),
            zebra = prefs.getBoolean("zebra", d.zebra),
            peaking = prefs.getBoolean("peaking", d.peaking),
            histogram = prefs.getBoolean("histogram", d.histogram),
            level = prefs.getBoolean("level", d.level),
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
}
