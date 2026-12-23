package dev.absolutelr.camera.capture

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** What the user asked for. There is one automatic photo: how it is taken is decided by the scene, not by a mode. */
enum class ShotKind(val label: String) { AUTO("Foto"), LIVE("Live"), PRO("Pro") }

/** What the automatic mode saw. It explains the photo in its history and in the diagnostics; it is not something to choose. */
enum class Situation(val label: String) { DAY("Luz de día"), INDOOR("Interior"), DUSK("Penumbra"), NIGHT("Noche"), STILL("Noche con el teléfono apoyado"), MANUAL("Exposición manual") }

/** What the camera and the phone's sensors say at the moment of the shot. */
data class SceneReading(
    val iso: Int,
    val exposureNs: Long,
    /** Gain that the camera adds after RAW (1 = none). The brightness on screen includes it. */
    val boost: Float = 1f,
    /** Fraction of saturated samples in the last RAW frame. */
    val clipped: Float = 0f,
    /** Rotation speed of the hand, rad/s (RMS of the last instants). */
    val shake: Float = 0.015f,
    val faces: Int = 0,
    /** Period of the flicker of artificial light: 10 ms where the mains is 50 Hz, 8.3 ms where it is 60 Hz. 0 = ignore it. */
    val flickerNs: Long = 0,
    /** Speed of what moves in front of the camera apart from the hand, in RAW pixels per second (see SubjectMotion). Null: not measured. */
    val motion: Float? = null,
) {
    /** ISO·seconds that auto-exposure wanted: grows as the scene gets darker. */
    val need: Double get() = iso * (exposureNs / 1e9) * boost
    /** Something moves enough to leave a trail in a frame of a tenth of a second. */
    val moving: Boolean get() = (motion ?: 0f) > 25f
}

data class SensorLimits(
    val isoMin: Int,
    val isoMax: Int,
    val exposureMinNs: Long,
    val exposureMaxNs: Long,
    /** Shortest time between RAW frames. */
    val frameNs: Long,
    /** Focal length in RAW pixels: turns rotation into blur. */
    val focalPx: Float,
    val stabilized: Boolean,
    val front: Boolean = false,
)

/** One exposure to request. [ev] is relative to the nominal exposure of the shot. */
data class Exposure(val iso: Int, val exposureNs: Long, val ev: Float) {
    val isNominal: Boolean get() = ev in 0.95f..1.05f
}

data class ShotPlan(
    val kind: ShotKind,
    /** Frames taken from the ring of recent RAW, i.e. exposed before the finger touched the screen. */
    val fromRing: Int,
    /** Frames to capture now. */
    val fresh: List<Exposure>,
    /** Nominal exposure of the shot (ISO·s) and gain that brings it to the brightness on screen. */
    val nominal: Double,
    val gain: Float,
    /** Output scale of the engine: 2 = multi-frame super-resolution. */
    val scale: Int = 1,
    /** Short explanation shown in the history: why these frames. */
    val strategy: String,
    val situation: Situation = Situation.DAY,
) {
    val frames: Int get() = fromRing + fresh.size
    val captureNs: Long get() = fresh.sumOf { it.exposureNs }
}

/**
 * Decides which frames make up a photo. Pure arithmetic, no Android: every rule here is covered by ShotPlannerTest.
 *
 * Principles:
 *  - in good light the photo is the moment of the touch: frames come from the ring, and only as many as they are worth (measured: from
 *    the fifth on, a daylight photo gains 0.2 dB while memory and time go on growing);
 *  - highlights are protected with shorter frames only when something is really burnt;
 *  - with little light there is always one shorter frame: comparing it with the others tells the real black of the sensor,
 *    and an error of one unit there turns the shadows of a night photo purple or green;
 *  - in the dark each exposure is as long as the hand and what moves allow, never longer: blur cannot be fixed later. The darker, the
 *    more time in total; with the phone leaning on something, much more;
 *  - what moves decides before noise does: a sharp frame with some grain is better than a clean trail.
 */
object ShotPlanner {
    /** Movement of the hand tolerated inside one exposure, in RAW pixels, and movement of what is in front of the camera. */
    private const val BLUR_PX = 1.3f
    private const val TRAIL_PX = 4f
    /** Share of the shake that an optical stabiliser leaves. Conservative: published figures are better. */
    private const val OIS_LEFT = 0.35f
    /** Longest exposure of a frame with people in it, seconds: when it was measured that they stay still, and when nobody knows. */
    private const val PEOPLE_STILL = 1.0 / 8
    private const val PEOPLE = 1.0 / 20

    /**
     * [dense]: the photo may end with more pixels than a frame, so there must be enough frames to prove them.
     */
    fun plan(kind: ShotKind, scene: SceneReading, lim: SensorLimits, ringReady: Int, maxFrames: Int, zoom: Float = 1f, dense: Boolean = false): ShotPlan {
        val cap = max(1, maxFrames)
        val need = max(scene.need, 1e-6)
        if (kind == ShotKind.PRO) return pro(scene, lim, ringReady, cap)
        // zoomed pictures are enlarged from fewer pixels: use the movement between frames instead of interpolation
        val scale = if (zoom >= 1.7f) 2 else 1
        val quiet = !scene.moving && scene.faces == 0 && !lim.front
        if (kind == ShotKind.AUTO && (need > DARK || (need > DUSK && quiet))) return dark(scene, lim, need, min(cap, 16), scale)
        val rescue = if (kind == ShotKind.AUTO) quick(scene, lim, need, cap, scale) else null
        if (rescue != null) return rescue
        val burnt = scene.clipped > BURNT
        val total = when {
            kind == ShotKind.LIVE -> if (need > DIM) 8 else 5
            need > DIM -> 11
            // against the light the shadows are lifted, and they carry their noise with them
            scene.clipped > 0.03f || need > BRIGHT || lim.front -> 7
            else -> 5
        }.let { if (scale == 2 || dense) max(it, 11) else it }
        val short = shorts(kind, scene, lim, cap)
        val same = min(total, cap - short.size).coerceAtLeast(1)
        val ring = min(ringReady, same)
        val fresh = List(same - ring) { Exposure(scene.iso, scene.exposureNs, 1f) } + short
        return ShotPlan(
            kind, ring, fresh, scene.iso * scene.exposureNs / 1e9, scene.boost, scale, describe(kind, ring, fresh, scale, burnt),
            if (need > DARK) Situation.NIGHT else if (need > DUSK) Situation.DUSK else if (need > BRIGHT) Situation.INDOOR else Situation.DAY,
        )
    }

    /** Share of the picture beyond the limit of the sensor that is worth a shorter frame. */
    private const val BURNT = 0.0008f
    /** Exposure of the frame that measures the black of the sensor: short enough to tell, long enough to add to the photo. */
    private const val BLACK_EV = -2f

    /** Limits of ISO·s: from [BRIGHT] on it is an interior, from [DIM] on noise shows, [DUSK] is a room with little light, [DARK] is night. */
    const val BRIGHT = 1.0
    const val DIM = 6.0
    const val DUSK = 14.0
    const val DARK = 42.0

    /** Light of the scene as photographers measure it: EV at ISO 100. */
    fun ev100(need: Double, aperture: Float): Float = (kotlin.math.ln(100.0 * aperture * aperture / max(need, 1e-9)) / kotlin.math.ln(2.0)).toFloat()

    /** Seconds of light that a dark scene deserves: 0.7 in a dim room, 1.2 at nightfall, 3.6 in the dark. */
    private fun seconds(need: Double) = (1.2 * (need / DARK).pow(0.5)).coerceIn(0.6, 3.6)

    /** Longest exposure in which what moves leaves less than [TRAIL_PX] behind. */
    private fun trailLimitNs(scene: SceneReading): Long = if (!scene.moving) Long.MAX_VALUE else (TRAIL_PX / scene.motion!! * 1e9).toLong()

    /**
     * There is light enough, but auto-exposure chose a time in which the subject (or a very shaky hand) leaves a trail: the same light in
     * less time, with more gain. These frames cannot come from the ring. Null if what the camera is doing is already fine.
     */
    private fun quick(scene: SceneReading, lim: SensorLimits, need: Double, cap: Int, scale: Int): ShotPlan? {
        val limit = min(trailLimitNs(scene), handLimitNs(scene, lim))
        if (scene.exposureNs <= limit * 5 / 4) return null
        // below one wave of the lamps the rows of the sensor see different light: not worth it unless there is daylight
        val floor = if (scene.flickerNs > 0 && need > 0.4) scene.flickerNs else 1_000_000L
        val top = min(lim.isoMax, 6400)
        val t = max(max(limit, floor), (need / scene.boost / top * 1e9).toLong()).coerceIn(lim.exposureMinNs, scene.exposureNs)
        if (t > scene.exposureNs * 3 / 4) return null
        val iso = (need / scene.boost / (t / 1e9)).roundToInt().coerceIn(lim.isoMin, top)
        val short = if (scene.clipped > BURNT && cap > 2) listOf(shorter(iso, t, -2f, lim)).filter { it.ev < 0.6f } else emptyList()
        val n = min(if (scale == 2) 9 else 6, cap - short.size).coerceAtLeast(1)
        val nominal = iso * (t / 1e9)
        return ShotPlan(
            ShotKind.AUTO, 0, List(n) { Exposure(iso, t, 1f) } + short, nominal, (need / nominal).toFloat().coerceIn(0.25f, 32f), scale,
            "$n cuadros de ${label(t)} a ISO $iso: " + (if (scene.moving) "algo se mueve" else "la mano se mueve") + (if (short.isEmpty()) "" else ", uno corto para las luces") + if (scale == 2) ", superresolución multicuadro" else "",
            if (need > DUSK) Situation.DUSK else if (need > BRIGHT) Situation.INDOOR else Situation.DAY,
        )
    }

    /** A whole number of waves of the lamps: any other time leaves dark bands, because each row of the sensor sees another part of the wave. */
    fun steady(ns: Long, period: Long): Long = if (period <= 0 || ns < period) ns else ns / period * period

    /** Half a period of the mains in [country] (ISO code): lamps flicker twice per cycle. */
    fun flickerOf(country: String): Long = if (country.uppercase() in SIXTY_HZ) 8_333_333L else 10_000_000L
    private val SIXTY_HZ = setOf("US", "CA", "MX", "BR", "CO", "VE", "PE", "EC", "GT", "HN", "SV", "NI", "CR", "PA", "CU", "DO", "PR", "HT", "BZ", "GY", "SR", "BS", "KR", "TW", "PH", "SA")

    /** Longest exposure that keeps this hand's blur below [BLUR_PX]. */
    fun handLimitNs(scene: SceneReading, lim: SensorLimits): Long {
        val speed = scene.shake.coerceAtLeast(0.0006f) * lim.focalPx * (if (lim.stabilized) OIS_LEFT else 1f)
        return (BLUR_PX / speed * 1e9).toLong()
    }

    /** Shorter frames that go with the normal ones; they never leave the photo without a normal one. */
    private fun shorts(kind: ShotKind, scene: SceneReading, lim: SensorLimits, cap: Int): List<Exposure> {
        if (cap < 3) return emptyList()
        val evs = when {
            // one is enough to save the lights, and the movement only misses one frame (short ones never go into the video)
            kind == ShotKind.LIVE && scene.clipped > BURNT -> listOf(-3f)
            scene.clipped > 0.03f -> listOf(-2f, -3.5f)
            scene.clipped > BURNT -> listOf(-2f)
            scene.need > DIM -> return listOfNotNull(forBlack(scene.iso, scene.exposureNs, scene.flickerNs, lim))
            else -> emptyList()
        }
        return evs.take(cap - 2).map { shorter(scene.iso, scene.exposureNs, it, lim) }.filter { it.ev < 0.6f }
    }

    /**
     * In what order the new frames are asked for. The short ones go first: they are the ones that save what is burnt, so they
     * must not be the last to arrive, and the closer to the touch, the less has moved. Only a frame of normal exposure goes
     * before them when there is none yet, because it is the instant of the photo.
     */
    fun order(missing: List<Exposure>, planned: List<Exposure>, haveReference: Boolean): List<Exposure> {
        val (normal, short) = (missing + planned).partition { it.isNominal }
        val lead = if (haveReference) 0 else 1
        return normal.take(lead) + short + normal.drop(lead)
    }

    /**
     * The frame that tells the black of the sensor: same gain, about a quarter of the light. Under lamps that flicker it
     * lasts a whole number of waves if there is room for them, so that all its rows receive the same light.
     */
    fun forBlack(iso: Int, exposureNs: Long, flickerNs: Long, lim: SensorLimits): Exposure? {
        val waves = if (flickerNs > 0 && exposureNs >= 2 * flickerNs) ((exposureNs / 4.0) / flickerNs).roundToLong().coerceAtLeast(1) else 0
        val e = if (waves > 0) Exposure(iso, waves * flickerNs, (waves * flickerNs / exposureNs.toDouble()).toFloat()) else shorter(iso, exposureNs, BLACK_EV, lim)
        return e.takeIf { it.ev < 0.6f && it.iso == iso }
    }

    /** Lowers the exposure by [ev] stops: time first (less blur too), then ISO. */
    fun shorter(iso: Int, exposureNs: Long, ev: Float, lim: SensorLimits): Exposure {
        val want = iso * (exposureNs / 1e9) * 2.0.pow(ev.toDouble())
        val t = (exposureNs * 2.0.pow(ev.toDouble())).roundToLong().coerceIn(max(lim.exposureMinNs, 60_000L), lim.exposureMaxNs)
        val i = (want / (t / 1e9)).roundToInt().coerceIn(lim.isoMin, lim.isoMax)
        return Exposure(i, t, (i * (t / 1e9) / (iso * (exposureNs / 1e9))).toFloat())
    }

    private fun dark(scene: SceneReading, lim: SensorLimits, need: Double, maxFrames: Int, scale: Int): ShotPlan {
        val people = scene.faces > 0 || lim.front
        val tripod = scene.shake < 0.0018f && !people && !scene.moving
        val still = scene.motion != null && !scene.moving
        val longest = when { tripod -> 1.0; !people -> 0.5; still -> PEOPLE_STILL; else -> PEOPLE }
        val hand = if (tripod) Long.MAX_VALUE else handLimitNs(scene, lim)
        val trail = trailLimitNs(scene)
        val shortest = min(if (scene.moving) 16_000_000L else 33_000_000L, lim.exposureMaxNs)
        val t = min(min(hand, trail), (longest * 1e9).toLong()).coerceIn(shortest, lim.exposureMaxNs)
        // a base-ISO exposure is as clean as it gets: no need to go longer than that
        val enough = (need / lim.isoMin * 1e9).roundToLong()
        val exp = steady(min(t, max(enough, lim.exposureMinNs)), scene.flickerNs)
        val iso = (need / (exp / 1e9)).roundToInt().coerceIn(lim.isoMin, lim.isoMax)
        val each = max(exp, lim.frameNs) / 1e9
        // on a tripod nobody is in a hurry; where something moves, less time leaves less of it to reject
        val time = seconds(need) * (if (tripod) 2.4 else if (scene.moving) 0.6 else 1.0)
        val n = ceil(time / each).toInt().coerceIn(min(4, maxFrames), maxFrames)
        val lights = scene.clipped > 0.0004f
        val short = when {
            maxFrames <= 4 -> emptyList()
            lights -> List(2) { shorter(iso, exp, -3f, lim) }.filter { it.ev < 0.6f }
            else -> listOfNotNull(forBlack(iso, exp, scene.flickerNs, lim))
        }
        val same = min(n, maxFrames - short.size)
        val fresh = List(same) { Exposure(iso, exp, 1f) } + short
        val nominal = iso * (exp / 1e9)
        val why = when {
            tripod -> ", teléfono apoyado"
            scene.moving && trail <= hand -> ", cortos porque algo se mueve"
            people && exp >= longest * 1e9 * 0.8 -> ", cortos porque hay personas"
            else -> ", según el pulso"
        }
        val note = "$same cuadros de ${label(exp)} a ISO $iso$why" +
            (if (short.isEmpty()) "" else if (lights) ", ${short.size} cortos para las luces" else ", uno corto para medir el negro del sensor")
        return ShotPlan(
            ShotKind.AUTO, 0, fresh, nominal, (need / nominal).toFloat().coerceIn(0.25f, 32f), scale, note + if (scale == 2) ", superresolución multicuadro" else "",
            if (tripod) Situation.STILL else if (need > DARK) Situation.NIGHT else Situation.DUSK,
        )
    }

    /** Manual exposure is respected to the letter; more than one frame only when it costs no time. */
    private fun pro(scene: SceneReading, lim: SensorLimits, ringReady: Int, cap: Int): ShotPlan {
        val n = if (scene.exposureNs <= 40_000_000L) min(5, cap) else if (scene.exposureNs <= 130_000_000L) min(3, cap) else 1
        val ring = min(ringReady, n)
        val fresh = List(n - ring) { Exposure(scene.iso, scene.exposureNs, 1f) }
        return ShotPlan(ShotKind.PRO, ring, fresh, scene.iso * scene.exposureNs / 1e9, scene.boost, 1, if (n > 1) "$n cuadros con la misma exposición" else "Una sola toma", Situation.MANUAL)
    }

    private fun describe(kind: ShotKind, ring: Int, fresh: List<Exposure>, scale: Int, lights: Boolean): String {
        val same = fresh.count { it.isNominal }
        val short = fresh.size - same
        return buildList {
            if (ring > 0) add("$ring cuadros del instante del toque")
            if (same > 0) add("$same cuadros más")
            if (short > 0) add(if (lights) "$short más cortos para recuperar las luces" else "uno más corto para medir el negro del sensor")
            if (scale == 2) add("superresolución multicuadro")
        }.joinToString(", ").ifEmpty { kind.label }
    }

    fun label(ns: Long): String = if (ns >= 300_000_000L) String.format(java.util.Locale.ROOT, "%.1f s", ns / 1e9) else "1/${(1e9 / ns).roundToInt()} s"
}
