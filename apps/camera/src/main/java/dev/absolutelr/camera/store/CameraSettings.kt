package dev.absolutelr.camera.store

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Colour rendering. [native] is the value of lrf::Look. */
enum class Look(val label: String, val native: Int, val hint: String) {
    NATURAL("Natural", 0, "Los colores y el contraste de la escena, sin empujar ninguno"),
    VIVID("Vivid", 1, "Colores y contraste intensos, con la piel y las luces cuidadas"),
    AUTO("Auto", 5, "Se adapta: más color en paisajes y plantas, calma con personas y con poca luz"),
    PRO("Pro", 6, "La menor intervención: curva suave, sin contraste local ni reglas por zonas. Puede guardar el RAW"),
    DYNAMIC("Dinámico", 2, "Más contraste local y profundidad"),
    CUSTOM("A medida", 3, "Tus propios valores"),
    /** Not a taste: the colour measured, for the Realistic engine. */
    REAL("Realista", 7, "El color y la luz medidos por el sensor, sin acentos");

    companion object {
        /** What can be chosen by hand. */
        val choices = entries.filter { it != REAL }
    }
}

/** Who develops the photo, and with what aim. Each one is a different pipeline, not a filter (see docs/MODOS.md). */
enum class PhotoEngine(val label: String, val hint: String) {
    ORIGINAL("Original", "El procesamiento del teléfono, sin tocarlo, tal como lo entrega a otras apps"),
    REALIST("Realista", "Lo que había: color medido, luz de la escena, textura auténtica. Nada resaltado"),
    MAX("Máxima", "Toda la información posible: más cuadros y más tiempo, sumando la foto del teléfono. Tarda más"),
    FUSION("Fusión", "La foto del teléfono y la de LR, detalle por detalle: de cada zona queda lo más fiable"),
    LR("A medida", "LR Fusion con tus perfiles de color y procesamiento");

    /** Our pipeline develops it. */
    val ours: Boolean get() = this != ORIGINAL
    /** Wants the phone's photo next to the RAW burst. */
    val both: Boolean get() = this == FUSION || this == MAX

    /** The settings it works with. Only [LR] listens to the sliders: the others are what their name says, always. */
    fun settle(s: CameraSettings): CameraSettings = when (this) {
        REALIST -> s.copy(look = Look.REAL, denoise = 0.85f, sharpen = 0.85f, clarity = 0f, hdr = 0.3f, regions = false, saturation = 0f, contrast = 0f, temperature = 0f, tint = 0f, rawWithPro = false)
        MAX, FUSION -> s.withProfile(Profile.BALANCED).copy(look = Look.NATURAL, regions = true, hdrBrackets = true, saturation = 0f, contrast = 0f, temperature = 0f, tint = 0f, rawWithPro = false)
            .let { if (this == MAX) it.copy(nightMaxSeconds = maxOf(it.nightMaxSeconds, 6)) else it }
        else -> s
    }

    companion object {
        /** By the name it was stored with; the first versions called [ORIGINAL] "PHONE". */
        fun of(name: String?): PhotoEngine? = if (name == "PHONE") ORIGINAL else entries.firstOrNull { it.name == name }
    }
}

enum class PhotoAspect(val label: String) { R4_3("4:3"), R16_9("16:9"), R1_1("1:1") }
enum class VideoSize(val label: String, val width: Int, val height: Int) { HD("720p", 1280, 720), FHD("1080p", 1920, 1080), UHD("4K", 3840, 2160), UHD8K("8K", 7680, 4320) }

/** When LRNet develops instead of the classic detail stage. */
enum class AiMode(val label: String, val hint: String) {
    AUTO("Auto", "Solo cuando hay poca luz, que es donde gana"),
    ALWAYS("Siempre", "En todas las fotos de resolución normal"),
    OFF("Nunca", "Procesamiento clásico"),
}

/** What wins when the camera cannot give both. */
enum class ViewfinderPriority(val label: String, val hint: String) {
    AUTO("Auto", "Se mide en tu teléfono y se elige"),
    SMOOTH("Fluidez", "Más cuadros por segundo; el disparo tarda un poco más"),
    INSTANT("Disparo", "Guarda siempre los últimos RAW para disparar sin espera"),
}

/** One-tap processing profiles: normal users pick one, the sliders below it show what it does. */
enum class Profile(val label: String, val hint: String, val denoise: Float, val sharpen: Float, val clarity: Float, val hdr: Float) {
    BALANCED("Equilibrado", "Natural, con detalle y sin marcas de procesamiento", 1.0f, 1.0f, 0.0f, 0.65f),
    DETAIL("Detalle", "Conserva más textura; deja un poco de grano fino", 0.7f, 1.2f, 0.05f, 0.6f),
    CLEAN("Limpio", "Superficies suaves y muy poco ruido", 1.35f, 0.9f, 0.0f, 0.7f),
    PURE("Puro", "Lo mínimo: sin contraste local ni reglas por zonas", 0.6f, 0.7f, 0.0f, 0.25f),
}

data class CameraSettings(
    // photo
    val aspect: PhotoAspect = PhotoAspect.R4_3,
    val jpegQuality: Int = 96,
    val ultraHdr: Boolean = true,
    val mirrorFront: Boolean = true,
    val timerSeconds: Int = 0,
    val shutterSound: Boolean = true,
    /** The photo comes from our engine or from the phone's own processor. */
    val engine: PhotoEngine = PhotoEngine.LR,
    // processing
    val profile: Profile = Profile.BALANCED,
    val denoise: Float = Profile.BALANCED.denoise,
    val sharpen: Float = Profile.BALANCED.sharpen,
    val clarity: Float = Profile.BALANCED.clarity,
    val hdr: Float = Profile.BALANCED.hdr,
    val hdrBrackets: Boolean = true,
    val regions: Boolean = true,
    // colour
    val look: Look = Look.NATURAL,
    val saturation: Float = 0f,
    val contrast: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    /** With the Pro look, keep the RAW frame (DNG) next to the photo when the sensor gives 16-bit RAW. */
    val rawWithPro: Boolean = false,
    // AI
    val ai: AiMode = AiMode.AUTO,
    // night
    val nightMaxSeconds: Int = 4,
    // live
    val liveSeconds: Int = 3,
    // video
    val videoSize: VideoSize = VideoSize.UHD,
    val videoFps: Int = 60,
    val videoStabilization: Boolean = false,
    val videoHdr: Boolean = false,
    val videoHevc: Boolean = true,
    // performance
    val viewfinder: ViewfinderPriority = ViewfinderPriority.AUTO,
    val keepRawCopy: Boolean = true,
    /** Keep a one-frame version of the last photos to compare in the gallery. */
    val keepBefore: Boolean = true,
    /** Leave a piece of the RAW burst of every photo in Downloads. Not stored: it takes 20 MB per photo, so it ends with the app. */
    val rawSample: Boolean = false,
    // interface
    val grid: Boolean = false,
    val level: Boolean = true,
    val histogram: Boolean = false,
    val zebra: Boolean = false,
    val peaking: Boolean = false,
    val haptics: Boolean = true,
    val introEveryTime: Boolean = false,
) {
    /** True when the sliders no longer match the chosen profile. */
    val profileEdited: Boolean
        get() = denoise != profile.denoise || sharpen != profile.sharpen || clarity != profile.clarity || hdr != profile.hdr

    fun withProfile(p: Profile) = copy(profile = p, denoise = p.denoise, sharpen = p.sharpen, clarity = p.clarity, hdr = p.hdr)
}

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
            putString("aspect", s.aspect.name); putInt("jpeg", s.jpegQuality); putBoolean("ultra_hdr", s.ultraHdr)
            putBoolean("mirror", s.mirrorFront); putInt("timer", s.timerSeconds); putBoolean("sound", s.shutterSound)
            putString("engine", s.engine.name); putString("profile", s.profile.name); putFloat("denoise", s.denoise); putFloat("sharpen", s.sharpen)
            putFloat("clarity", s.clarity); putFloat("hdr", s.hdr); putBoolean("brackets", s.hdrBrackets); putBoolean("regions", s.regions)
            putString("look", s.look.name); putBoolean("look_v2", true); putBoolean("raw_pro", s.rawWithPro); putFloat("sat", s.saturation); putFloat("con", s.contrast)
            putFloat("temp", s.temperature); putFloat("tint", s.tint)
            putString("ai", s.ai.name); putInt("night_s", s.nightMaxSeconds); putInt("live_s", s.liveSeconds)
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
        return CameraSettings(
            aspect = p.enum("aspect", d.aspect), jpegQuality = p.getInt("jpeg", d.jpegQuality).coerceIn(70, 100),
            ultraHdr = p.getBoolean("ultra_hdr", d.ultraHdr), mirrorFront = p.getBoolean("mirror", d.mirrorFront),
            timerSeconds = p.getInt("timer", d.timerSeconds).coerceIn(0, 10), shutterSound = p.getBoolean("sound", d.shutterSound),
            engine = PhotoEngine.of(p.getString("engine", null)) ?: d.engine, profile = p.enum("profile", d.profile), denoise = p.getFloat("denoise", d.denoise).coerceIn(0f, 2f),
            sharpen = p.getFloat("sharpen", d.sharpen).coerceIn(0f, 2f), clarity = p.getFloat("clarity", d.clarity).coerceIn(0f, 0.4f),
            hdr = p.getFloat("hdr", d.hdr).coerceIn(0f, 1f), hdrBrackets = p.getBoolean("brackets", d.hdrBrackets),
            regions = p.getBoolean("regions", d.regions), look = p.enum("look", d.look).let { if (it == Look.REAL || it == Look.AUTO && !p.getBoolean("look_v2", false)) d.look else it },  // Auto used to be the default
            rawWithPro = p.getBoolean("raw_pro", d.rawWithPro),
            saturation = p.getFloat("sat", 0f).coerceIn(-1f, 1f), contrast = p.getFloat("con", 0f).coerceIn(-1f, 1f),
            temperature = p.getFloat("temp", 0f).coerceIn(-1f, 1f), tint = p.getFloat("tint", 0f).coerceIn(-1f, 1f),
            ai = p.enum("ai", d.ai), nightMaxSeconds = p.getInt("night_s", d.nightMaxSeconds).coerceIn(1, 10),
            liveSeconds = p.getInt("live_s", d.liveSeconds).coerceIn(2, 3),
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
