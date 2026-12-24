package dev.absolutelr.hole

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Where the hole is and how it is lit. Positions are fractions of the screen; [shadow] is the radius of the dark core as a
 * fraction of the height. [left], [right], [top] and [bottom] darken that side, so that what is written over it can be read.
 */
data class Pose(
    val cx: Float = 0.5f, val cy: Float = 0.5f, val shadow: Float = 0.12f, val elev: Float = 0.13f, val roll: Float = 0f, val outer: Float = 12f,
    val gain: Float = 1f, val left: Float = 0f, val right: Float = 0f, val top: Float = 0f, val bottom: Float = 0f, val sky: Float = 1f, val reach: Float = 0.6f,
)

/** The light of the matter, from its cold edge to the inner rim, plus the thin ring and the sky. Linear, may go over 1. */
enum class Tone(
    internal val cold: FloatArray, internal val mid: FloatArray, internal val hot: FloatArray, internal val white: FloatArray,
    internal val ring: FloatArray, internal val nebula: FloatArray,
) {
    ULTRAMARINE(
        floatArrayOf(0.012f, 0.012f, 0.40f), floatArrayOf(0.030f, 0.060f, 1.45f), floatArrayOf(0.17f, 0.46f, 1.95f), floatArrayOf(1.15f, 1.42f, 1.85f),
        floatArrayOf(0.20f, 0.42f, 1.70f), floatArrayOf(0.004f, 0.007f, 0.105f),
    ),
    MARINE(
        floatArrayOf(0.004f, 0.014f, 0.13f), floatArrayOf(0.010f, 0.075f, 0.52f), floatArrayOf(0.09f, 0.42f, 1.15f), floatArrayOf(0.95f, 1.35f, 1.62f),
        floatArrayOf(0.12f, 0.42f, 1.05f), floatArrayOf(0.002f, 0.008f, 0.050f),
    ),
    SILVER(
        floatArrayOf(0.040f, 0.046f, 0.075f), floatArrayOf(0.17f, 0.20f, 0.30f), floatArrayOf(0.56f, 0.64f, 0.82f), floatArrayOf(1.35f, 1.42f, 1.52f),
        floatArrayOf(0.46f, 0.54f, 0.78f), floatArrayOf(0.010f, 0.012f, 0.024f),
    ),
}

/** How much the phone may spend on the hole. */
enum class Power { SMOOTH, BALANCED, SAVER, STILL }

/** What the person chose. [calm]: no travelling and no entrance, for those who prefer less movement. */
data class HoleLook(
    val intensity: Float = 1f, val pace: Float = 1f, val tone: Tone = Tone.ULTRAMARINE, val power: Power = Power.BALANCED, val autoSave: Boolean = true,
    val stars: Boolean = true, val dust: Boolean = true, val calm: Boolean = false,
    /** 0 = only the matter moves; 1 = its light also breathes and the whole of it comes and goes a little. */
    val alive: Float = 0f,
    /** Never more frames per second than this; 0 = what the level of quality says. */
    val limit: Int = 0,
    /** As low as the quality goes to save battery. With heat it goes as low as it takes. */
    val floor: Tier = Tier.SAVER,
)

/** The moving parts, without any graphics: given what is wanted and the time gone by, says how things are now. */
class Rig(start: Pose = Pose(), open: Boolean = false) {
    var pose = start; private set
    /** Turned phase of the disk. */
    var spin = 60f; private set
    var time = 40f; private set
    var energy = 0f; private set
    var wave = -1f; private set
    var reveal = if (open) 1f else 0f; private set
    /** 1 = black. A surface that has just appeared starts here and fades in, instead of popping. */
    var black = if (open) 0f else 1f; private set
    var zoom = 1f; private set
    /** Slow changes of light. Three waves that never meet again at the same point: it does not look like something that repeats. */
    var breath = 1f; private set
    /** The composition moved in this step: the paths of light have to be computed again. */
    var moved = true; private set

    private var target = start
    private var kick = 0f
    private var speed = 1f
    private val v = FloatArray(6)

    fun aim(p: Pose) { target = p }

    /** Light runs through the disk, from the edge to the core. */
    fun pulse(strength: Float = 0.5f) { kick = maxOf(kick, strength); wave = pose.outer }

    fun appear() { black = 1f }

    /** Nothing is changing except the matter that turns. */
    val still: Boolean get() = !moved && kick < 0.01f && reveal >= 1f && wave < 0f && black <= 0f

    /**
     * [depth] 0 = home, 1 = inside the app box: the hole comes a little closer.
     * [frozen] stops the matter; [calm] jumps to where it was going instead of travelling.
     */
    fun step(dt: Float, depth: Float = 0f, pace: Float = 1f, calm: Boolean = false, frozen: Boolean = false, alive: Float = 0f) {
        val d = dt.coerceIn(0f, 0.1f)
        val quiet = calm || frozen
        reveal = if (quiet) 1f else minOf(1f, reveal + d / 1.5f)
        black = if (calm) 0f else maxOf(0f, black - d / 0.26f)
        if (quiet) { kick = 0f; wave = -1f } else kick *= exp(-d * 1.5f)
        if (!frozen) {
            speed += (pace * (1f + 5.5f * kick) - speed) * (1 - exp(-d * 3.5f))
            time += d * pace
            spin += d * speed
        }
        energy += (kick - energy) * (1 - exp(-d * 6f))
        if (wave > 0f) { wave -= d * (3.5f + 26f / wave.coerceAtLeast(1f)); if (wave < 2f) wave = -1f }
        val near = depth.coerceIn(0f, 1f)
        zoom = 1f + 0.16f * near * (2f - near) + 0.05f * energy
        if (alive > 0f && !quiet) {
            breath = 1f + alive * (0.050f * sin(time * 0.41f) + 0.032f * sin(time * 0.67f + 1.3f) + 0.020f * sin(time * 1.13f + 4.1f))
            zoom += alive * (0.012f + 0.008f * sin(time * 0.23f + 0.6f) + 0.004f * sin(time * 0.37f + 2.2f))
        } else breath = 1f

        val before = pose
        if (calm) { pose = target; v.fill(0f) } else {
            val w = 6f
            fun go(i: Int, x: Float, to: Float): Float {
                // exact step of a critically damped spring: the same path at any frame rate
                val x0 = x - to
                val c = v[i] + w * x0
                val e = exp(-w * d)
                v[i] = (v[i] - w * c * d) * e
                return to + (x0 + c * d) * e
            }
            fun ease(a: Float, b: Float) = a + (b - a) * (1 - exp(-d * 5f))
            pose = target.copy(
                cx = go(0, pose.cx, target.cx), cy = go(1, pose.cy, target.cy), shadow = go(2, pose.shadow, target.shadow),
                elev = go(3, pose.elev, target.elev), roll = go(4, pose.roll, target.roll), outer = go(5, pose.outer, target.outer),
                gain = ease(pose.gain, target.gain), left = ease(pose.left, target.left), right = ease(pose.right, target.right),
                top = ease(pose.top, target.top), bottom = ease(pose.bottom, target.bottom), sky = ease(pose.sky, target.sky), reach = ease(pose.reach, target.reach),
            )
            val far = maxOf(
                maxOf(abs(pose.cx - target.cx), abs(pose.cy - target.cy), abs(pose.shadow - target.shadow)),
                maxOf(abs(pose.elev - target.elev), abs(pose.roll - target.roll), abs(pose.outer - target.outer) * 0.02f),
                maxOf(abs(pose.gain - target.gain), abs(pose.left - target.left), abs(pose.reach - target.reach)) * 0.1f,
            )
            if (far < 0.0004f && v.all { abs(it) < 0.002f }) { pose = target; v.fill(0f) }
        }
        moved = pose.cx != before.cx || pose.cy != before.cy || pose.shadow != before.shadow || pose.elev != before.elev || pose.roll != before.roll || pose.outer != before.outer
    }
}

/** One level of quality. [scale] is over the pixels of the screen: the display hardware does the enlarging, for free. */
enum class Tier(val scale: Float, val steps: Int, val samples: Int, val fps: Int, val dust: Int) {
    SAVER(0.34f, 90, 3, 12, 0),
    LOW(0.40f, 110, 4, 30, 30),
    MEDIUM(0.50f, 130, 6, 30, 60),
    HIGH(0.60f, 160, 8, 60, 90),
}

/** Why the hole is drawing below what was asked. */
enum class Brake { NONE, BATTERY, HEAT, SLOW }

/**
 * The budget: never above what the person chose, and below it while the battery is low, the phone is hot or frames are missed.
 * After three falls at missing frames it stops trying to climb.
 */
class Governor(power: Power) {
    private val best = when (power) { Power.SMOOTH -> Tier.HIGH; Power.BALANCED, Power.STILL -> Tier.MEDIUM; Power.SAVER -> Tier.SAVER }
    private var ceiling = Tier.HIGH
    private var why = Brake.NONE
    private var held = best
    private var frames = 0
    private var late = 0
    private var streak = 0
    private var calm = 0
    private var falls = 0

    val tier: Tier get() = minOf(best, minOf(ceiling, held))
    val brake: Brake get() = when { tier == best -> Brake.NONE; ceiling <= held -> why; else -> Brake.SLOW }

    /** [heat] = Android's thermal status; [saving] = battery saver on, or battery low, if the person allows it to count. */
    fun conditions(heat: Int, saving: Boolean, floor: Tier = Tier.SAVER) {
        ceiling = when { heat >= 3 -> Tier.SAVER; saving -> if (heat == 2) minOf(floor, Tier.LOW) else floor; heat == 2 -> Tier.LOW; else -> Tier.HIGH }
        why = when { saving -> Brake.BATTERY; heat >= 2 -> Brake.HEAT; else -> Brake.NONE }
    }

    /** One frame drawn, [wasLate] if it missed its turn. Returns true when the level changed. */
    fun frame(wasLate: Boolean): Boolean {
        val before = tier
        frames++
        if (wasLate) { late++; streak++ } else streak = 0
        val bad = late.toFloat() / frames
        if (streak >= 12 || (frames >= 90 && bad > 0.15f)) {
            if (before != Tier.SAVER) { held = Tier.entries[before.ordinal - 1]; falls++ }
            restart(); calm = 0
        } else if (frames >= 90) {
            restart()
            if (bad < 0.02f && held < best && falls < 3) { if (++calm >= 20) { calm = 0; held = Tier.entries[held.ordinal + 1] } } else calm = 0
        }
        return tier != before
    }

    private fun restart() { frames = 0; late = 0; streak = 0 }
}
