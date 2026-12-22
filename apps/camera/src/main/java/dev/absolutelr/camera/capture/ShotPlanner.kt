package dev.absolutelr.camera.capture

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** What the user asked for. Each kind has its own capture strategy and its own development. */
enum class ShotKind(val label: String) {
    AUTO("Auto"), NIGHT("Noche"), HDR("HDR"), DETAIL("Detalle"), SUPER("50 MP multicuadro"), PRO("Pro"), LIVE("Live")
}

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
) {
    /** ISO·seconds that auto-exposure wanted: grows as the scene gets darker. */
    val need: Double get() = iso * (exposureNs / 1e9) * boost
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
) {
    val frames: Int get() = fromRing + fresh.size
    val captureNs: Long get() = fresh.sumOf { it.exposureNs }
}

/**
 * Decides which frames make up a photo. Pure arithmetic, no Android: every rule here is covered by ShotPlannerTest.
 *
 * Principles:
 *  - in good light the photo is the moment of the touch: frames come from the ring;
 *  - highlights are protected with shorter frames only when something is really burnt;
 *  - with little light there is always one shorter frame: comparing it with the others tells the real black of the sensor,
 *    and an error of one unit there turns the shadows of a night photo purple or green;
 *  - in the dark the exposure is as long as the hand allows, never longer: blur cannot be fixed later;
 *  - people do not stay still: with faces in the picture, or a selfie, each exposure is shorter and there are more of them.
 */
object ShotPlanner {
    /** Movement tolerated inside one exposure, in RAW pixels. */
    private const val BLUR_PX = 1.3f
    /** Share of the shake that an optical stabiliser leaves. Conservative: published figures are better. */
    private const val OIS_LEFT = 0.35f
    /** Longest exposure of a frame with people in it, seconds: in night mode and in the automatic one. */
    private const val PEOPLE_NIGHT = 1.0 / 8
    private const val PEOPLE_AUTO = 1.0 / 20

    fun plan(
        kind: ShotKind, scene: SceneReading, lim: SensorLimits, ringReady: Int, maxFrames: Int, brackets: Boolean = true,
        nightSeconds: Int = 4, zoom: Float = 1f,
        /** Maximum quality: as many frames as fit, and the time they need. */
        best: Boolean = false,
    ): ShotPlan {
        val cap = max(1, maxFrames)
        val need = max(scene.need, 1e-6)
        // zoomed pictures are enlarged from fewer pixels: use the movement between frames instead of interpolation
        val scale = if (kind == ShotKind.SUPER || (zoom >= 1.7f && kind != ShotKind.PRO)) 2 else 1
        return when (kind) {
            ShotKind.NIGHT -> dark(kind, scene, lim, need, min(cap, 16), nightSeconds.toDouble(), 0.5, brackets, scale, true)
            ShotKind.PRO -> pro(scene, lim, ringReady, cap)
            else -> {
                if (best && kind == ShotKind.AUTO && need > DARK) return dark(kind, scene, lim, need, min(cap, 16), nightSeconds.toDouble(), 0.5, brackets, scale, true)
                if (kind == ShotKind.AUTO && need > DARK) return dark(kind, scene, lim, need, min(cap, 13), 1.3, 1.0 / 12, brackets, scale)
                val total = when {
                    kind == ShotKind.LIVE -> if (best) 9 else 6
                    best -> 16
                    kind == ShotKind.DETAIL -> 13
                    kind == ShotKind.SUPER -> 14
                    kind == ShotKind.HDR -> 7
                    else -> if (need > DIM) 11 else 7
                }.coerceAtMost(cap)
                val short = if (brackets) shorts(kind, scene, lim, total) else emptyList()
                val same = (total - short.size).coerceAtLeast(1)
                val ring = min(ringReady, same)
                val base = Exposure(scene.iso, scene.exposureNs, 1f)
                val fresh = List(same - ring) { base } + short
                ShotPlan(kind, ring, fresh, scene.iso * scene.exposureNs / 1e9, scene.boost, scale, describe(kind, ring, fresh, scale, kind == ShotKind.HDR || scene.clipped > BURNT))
            }
        }
    }

    /** Share of the picture beyond the limit of the sensor that is worth a shorter frame. */
    private const val BURNT = 0.0008f
    /** Exposure of the frame that measures the black of the sensor: short enough to tell, long enough to add to the photo. */
    private const val BLACK_EV = -2f

    /** ISO·s above which a normal photo behaves like a night photo / uses more frames. */
    const val DARK = 42.0
    const val DIM = 6.0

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

    private fun shorts(kind: ShotKind, scene: SceneReading, lim: SensorLimits, total: Int): List<Exposure> {
        val evs = when {
            kind == ShotKind.HDR -> if (scene.clipped > 0.02f) listOf(-2f, -2f, -4f) else listOf(-2f, -3f)
            // one is enough to save the lights, and the movement only misses one frame (short ones never go into the video)
            kind == ShotKind.LIVE && scene.clipped > BURNT -> listOf(-3f)
            scene.clipped > 0.03f -> listOf(-2f, -3.5f)
            scene.clipped > BURNT -> listOf(-2f)
            scene.need > DIM -> return if (total > 2) listOfNotNull(forBlack(scene.iso, scene.exposureNs, scene.flickerNs, lim)) else emptyList()
            else -> emptyList()
        }
        return evs.take((total - 2).coerceAtLeast(0)).map { shorter(scene.iso, scene.exposureNs, it, lim) }.filter { it.ev < 0.6f }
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

    private fun dark(
        kind: ShotKind, scene: SceneReading, lim: SensorLimits, need: Double, maxFrames: Int, seconds: Double, longest: Double, brackets: Boolean, scale: Int, slow: Boolean = false,
    ): ShotPlan {
        val tripod = scene.shake < 0.0018f && slow
        val hand = handLimitNs(scene, lim)
        val people = scene.faces > 0 || lim.front
        val still = if (!people) longest else min(longest, if (slow) PEOPLE_NIGHT else PEOPLE_AUTO)
        val top = if (tripod && !people) 1_000_000_000L else (still * 1e9).toLong()
        val t = hand.coerceAtMost(top).coerceIn(min(33_000_000L, lim.exposureMaxNs), lim.exposureMaxNs)
        // a base-ISO exposure is as clean as it gets: no need to go longer than that
        val enough = (need / lim.isoMin * 1e9).roundToLong()
        val exp = steady(min(t, max(enough, lim.exposureMinNs)), scene.flickerNs)
        val iso = (need / (exp / 1e9)).roundToInt().coerceIn(lim.isoMin, lim.isoMax)
        val each = max(exp, lim.frameNs) / 1e9
        val n = ceil(seconds / each).toInt().coerceIn(min(4, maxFrames), maxFrames)
        val lights = scene.clipped > 0.0004f
        val short = when {
            !brackets || maxFrames <= 4 -> emptyList()
            lights -> List(2) { shorter(iso, exp, -3f, lim) }.filter { it.ev < 0.6f }
            else -> listOfNotNull(forBlack(iso, exp, scene.flickerNs, lim))
        }
        val same = min(n, maxFrames - short.size)
        val fresh = List(same) { Exposure(iso, exp, 1f) } + short
        val nominal = iso * (exp / 1e9)
        val note = "$same cuadros de ${label(exp)} a ISO $iso" + (if (tripod && !people) ", teléfono apoyado" else if (people && exp >= top * 9 / 10) ", cortos porque hay personas" else ", según el pulso") +
            (if (short.isEmpty()) "" else if (lights) ", ${short.size} cortos para las luces" else ", uno corto para medir el negro del sensor")
        return ShotPlan(kind, 0, fresh, nominal, (need / nominal).toFloat().coerceIn(0.25f, 32f), scale, note + if (scale == 2) ", superresolución multicuadro" else "")
    }

    /** Manual exposure is respected to the letter; more than one frame only when it costs no time. */
    private fun pro(scene: SceneReading, lim: SensorLimits, ringReady: Int, cap: Int): ShotPlan {
        val n = if (scene.exposureNs <= 40_000_000L) min(5, cap) else if (scene.exposureNs <= 130_000_000L) min(3, cap) else 1
        val ring = min(ringReady, n)
        val fresh = List(n - ring) { Exposure(scene.iso, scene.exposureNs, 1f) }
        return ShotPlan(ShotKind.PRO, ring, fresh, scene.iso * scene.exposureNs / 1e9, scene.boost, 1, if (n > 1) "$n cuadros con la misma exposición" else "Una sola toma")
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
