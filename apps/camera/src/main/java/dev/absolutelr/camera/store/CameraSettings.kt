package dev.absolutelr.camera.store

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PhotoAspect(val label: String) { R4_3("4:3"), R16_9("16:9"), R1_1("1:1") }
enum class VideoSize(val label: String, val width: Int, val height: Int) { HD("720p", 1280, 720), FHD("1080p", 1920, 1080), UHD("4K", 3840, 2160), UHD8K("8K", 7680, 4320) }

/** What wins when the camera cannot give both. */
enum class ViewfinderPriority(val label: String, val hint: String) {
    AUTO("Auto", "Se mide en tu teléfono y se elige"),
    SMOOTH("Fluidez", "Más cuadros por segundo; el disparo tarda un poco más"),
    INSTANT("Disparo", "Guarda siempre los últimos RAW para disparar sin espera"),
}

/**
 * What can be chosen. How a photo is taken and developed is not here on purpose: frames, exposure, noise, sharpness, HDR and colour are
 * decided by the scene (see ShotPlanner and cpp/fusion). What stays is taste, the file, and tools.
 */
data class CameraSettings(
    // photo
    val aspect: PhotoAspect = PhotoAspect.R4_3,
    /** The photo keeps the movement around it. It is part of the photo, not a mode apart. */
    val live: Boolean = false,
    val liveSeconds: Int = 3,
    val timerSeconds: Int = 0,
    val mirrorFront: Boolean = true,
    /** Four times the pixels, only in the photos whose burst proves that there is detail to fill them. */
    val dense: Boolean = false,
    // file
    val jpegQuality: Int = 96,
    val ultraHdr: Boolean = true,
    /** Display P3 instead of sRGB. */
    val wideColour: Boolean = false,
    // taste, −1..1, on top of the automatic rendering
    val saturation: Float = 0f,
    val contrast: Float = 0f,
    val temperature: Float = 0f,
    // video
    val videoSize: VideoSize = VideoSize.UHD,
    val videoFps: Int = 60,
    val videoStabilization: Boolean = false,
    val videoHdr: Boolean = false,
    val videoHevc: Boolean = true,
    // advanced
    val viewfinder: ViewfinderPriority = ViewfinderPriority.AUTO,
    val keepRawCopy: Boolean = true,
    /** Keep a one-frame version of the last photos to compare in the gallery. */
    val keepBefore: Boolean = true,
    /** Leave a piece of the RAW burst of every photo, and each stage of its development, in Downloads. Not stored: it takes 20 MB per photo, so it ends with the app. */
    val rawSample: Boolean = false,
    // interface
    val grid: Boolean = false,
    val level: Boolean = true,
    val histogram: Boolean = false,
    val zebra: Boolean = false,
    val peaking: Boolean = false,
    val haptics: Boolean = true,
    val shutterSound: Boolean = true,
    val introEveryTime: Boolean = false,
)

/** Settings in SharedPreferences, observable. Unknown or damaged values fall back to the default. */
class CameraSettingsStore(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("lr_camera_2", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<CameraSettings> = _settings.asStateFlow()
    val current: CameraSettings get() = _settings.value

    var introSeen: Boolean
        get() = prefs.getBoolean("intro_seen", false)
        set(v) = prefs.edit().putBoolean("intro_seen", v).apply()

    fun update(change: (CameraSettings) -> CameraSettings) {
        val s = change(_settings.value)
        _settings.value = s
        prefs.edit().apply {
            putString("aspect", s.aspect.name); putInt("jpeg", s.jpegQuality); putBoolean("ultra_hdr", s.ultraHdr); putBoolean("wide", s.wideColour)
            putBoolean("mirror", s.mirrorFront); putInt("timer", s.timerSeconds); putBoolean("sound", s.shutterSound); putBoolean("dense", s.dense)
            putBoolean("live", s.live); putInt("live_s", s.liveSeconds)
            putFloat("sat", s.saturation); putFloat("con", s.contrast); putFloat("temp", s.temperature); putBoolean("taste_v3", true)
            putString("video", s.videoSize.name); putInt("video_fps", s.videoFps); putBoolean("video_stab", s.videoStabilization)
            putBoolean("video_hdr", s.videoHdr); putBoolean("video_hevc", s.videoHevc)
            putString("viewfinder", s.viewfinder.name); putBoolean("raw_copy", s.keepRawCopy); putBoolean("before", s.keepBefore)
            putBoolean("grid", s.grid); putBoolean("level", s.level); putBoolean("histogram", s.histogram)
            putBoolean("zebra", s.zebra); putBoolean("peaking", s.peaking); putBoolean("haptics", s.haptics)
            putBoolean("intro", s.introEveryTime)
        }.apply()
    }

    private fun load(): CameraSettings {
        val d = CameraSettings()
        val p = prefs
        // before version 2 these three only applied to one of the colour profiles: whoever moved them there did not ask for them everywhere
        fun taste(key: String) = if (p.getBoolean("taste_v3", false)) p.getFloat(key, 0f).coerceIn(-1f, 1f) else 0f
        return CameraSettings(
            aspect = p.enum("aspect", d.aspect), jpegQuality = p.getInt("jpeg", d.jpegQuality).coerceIn(70, 100),
            ultraHdr = p.getBoolean("ultra_hdr", d.ultraHdr), wideColour = p.getBoolean("wide", d.wideColour), mirrorFront = p.getBoolean("mirror", d.mirrorFront),
            timerSeconds = p.getInt("timer", d.timerSeconds).coerceIn(0, 10), shutterSound = p.getBoolean("sound", d.shutterSound), dense = p.getBoolean("dense", d.dense),
            live = p.getBoolean("live", d.live), liveSeconds = p.getInt("live_s", d.liveSeconds).coerceIn(2, 3),
            saturation = taste("sat"), contrast = taste("con"), temperature = taste("temp"),
            videoSize = p.enum("video", d.videoSize), videoFps = if (p.getInt("video_fps", d.videoFps) == 30) 30 else 60,
            videoStabilization = p.getBoolean("video_stab", d.videoStabilization), videoHdr = p.getBoolean("video_hdr", d.videoHdr),
            videoHevc = p.getBoolean("video_hevc", d.videoHevc), viewfinder = p.enum("viewfinder", d.viewfinder),
            keepRawCopy = p.getBoolean("raw_copy", d.keepRawCopy), keepBefore = p.getBoolean("before", d.keepBefore), grid = p.getBoolean("grid", d.grid), level = p.getBoolean("level", d.level),
            histogram = p.getBoolean("histogram", d.histogram), zebra = p.getBoolean("zebra", d.zebra), peaking = p.getBoolean("peaking", d.peaking),
            haptics = p.getBoolean("haptics", d.haptics), introEveryTime = p.getBoolean("intro", d.introEveryTime),
        )
    }

    private inline fun <reified E : Enum<E>> SharedPreferences.enum(key: String, default: E): E =
        getString(key, null)?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
}
