package dev.absolutelr.hole

import kotlin.math.abs
import kotlin.math.exp

/**
 * Where the hole is and how it is lit. Positions are fractions of the screen; [shadow] is the radius of the dark core as a
 * fraction of the height. [left], [right], [top] and [bottom] darken that side, so that what is written over it can be read.
 * [under]: the camera looks at the disk from below, as in the film that this hole comes from. [moonX], [moonY] and [moon]: the place and the radius of the
 * dark world that lives near it, also fractions of the screen; without radius there is none.
 */
data class Pose(
    val cx: Float = 0.5f, val cy: Float = 0.5f, val shadow: Float = 0.12f, val elev: Float = 0.13f, val roll: Float = 0f, val outer: Float = 12f,
    val gain: Float = 1f, val left: Float = 0f, val right: Float = 0f, val top: Float = 0f, val bottom: Float = 0f, val sky: Float = 1f, val reach: Float = 0.6f,
    val under: Boolean = false, val moonX: Float = 0f, val moonY: Float = 0f, val moon: Float = 0f,
    /** The empty sky is below the hole, and not above it: that is where the others pass. */
    val low: Boolean = false,
)

/** The light of the matter, from its cold edge to the inner rim, plus the thin ring and the sky. Linear, may go over 1. */
enum class Tone(
    internal val cold: FloatArray, internal val mid: FloatArray, internal val hot: FloatArray, internal val white: FloatArray,
    internal val ring: FloatArray, internal val nebula: FloatArray,
    /** Whether its dust is blue or takes the white of the light. */
    internal val blueDust: Boolean = true,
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
        // the light of Final Edition: silver, with a trace of cold and nothing in the dark
        floatArrayOf(0.062f, 0.064f, 0.070f), floatArrayOf(0.300f, 0.308f, 0.330f), floatArrayOf(0.92f, 0.95f, 1.00f), floatArrayOf(1.55f, 1.58f, 1.62f),
        floatArrayOf(0.80f, 0.83f, 0.90f), floatArrayOf(0f, 0f, 0f), blueDust = false,
    ),
}

/** How much the phone may spend on the hole. */
enum class Power { SMOOTH, BALANCED, SAVER, STILL }

/** What the person chose. [calm]: no travelling and no entrance, for those who prefer less movement. */
data class HoleLook(
    val intensity: Float = 1f, val pace: Float = 1f, val tone: Tone = Tone.ULTRAMARINE, val power: Power = Power.BALANCED, val autoSave: Boolean = true,
    val stars: Boolean = true, val dust: Boolean = true, val calm: Boolean = false, val traffic: Traffic = Traffic.NONE,
)

/** The moving parts, without any graphics: given what is wanted and the time gone by, says how things are now. */
class Rig(start: Pose = Pose(), internal val sky: Sky = Sky()) {
    var pose = start; private set
    /** Turned phase of the disk. Double: after a few hours on screen, a Float can no longer tell one frame from the next. */
    val spin: Double get() = sky.spin
    val time: Double get() = sky.time
    val visitors: Visitors get() = sky.visitors
    var energy = 0f; private set
    var wave = -1f; private set
    var reveal = if (sky.opened) 1f else 0f; private set
    /** 1 = black. A surface that has just appeared starts here and fades in, instead of popping. */
    var black = if (sky.opened) 0f else 1f; private set
    var zoom = 1f; private set
    /** The composition moved in this step. */
    var moved = true; private set

    private var target = start
    private var kick = 0f
    private var speed = 1f
    private val v = FloatArray(6)

    fun aim(p: Pose) { target = p }

    /** Right there, without travelling: for the first time. */
    fun place(p: Pose) { pose = p; target = p; v.fill(0f) }

    /** Someone starts to look at this one: from now on it is the one that moves the sky. */
    fun lead() { sky.lead = this }
    fun yieldLead() { if (sky.lead === this) sky.lead = null }

    /** Light runs through the disk, from the edge to the core. */
    fun pulse(strength: Float = 0.5f) { kick = maxOf(kick, strength); wave = pose.outer }

    fun appear() { black = 1f }

    /** Nothing is changing except the matter that turns. */
    val still: Boolean get() = !moved && kick < 0.01f && reveal >= 1f && wave < 0f && black <= 0f

    /**
     * [depth] 0 = home, 1 = inside the app box: the hole comes a little closer.
     * [frozen] stops the matter; [calm] jumps to where it was going instead of travelling.
     */
    fun step(dt: Float, depth: Float = 0f, pace: Float = 1f, calm: Boolean = false, frozen: Boolean = false, traffic: Traffic = Traffic.NONE, aspect: Float = 0.45f) {
        val d = dt.coerceIn(0f, 0.1f)
        val quiet = calm || frozen
        reveal = if (quiet) 1f else minOf(1f, reveal + d / 1.5f)
        if (reveal >= 1f) sky.opened = true
        black = if (calm) 0f else maxOf(0f, black - d / 0.26f)
        if (quiet) { kick = 0f; wave = -1f } else kick *= exp(-d * 1.5f)
        if (!frozen) {
            speed += (pace * (1f + 5.5f * kick) - speed) * (1 - exp(-d * 3.5f))
            if (sky.lead == null) lead()
            if (sky.lead === this) {
                sky.time += d.toDouble() * pace
                sky.spin += d.toDouble() * speed
                visitors.step(d, if (calm) Traffic.NONE else traffic, target, aspect)
                if (visitors.fell) { visitors.fell = false; pulse(0.9f) }
            }
        }
        energy += (kick - energy) * (1 - exp(-d * 6f))
        if (wave > 0f) { wave -= d * (3.5f + 26f / wave.coerceAtLeast(1f)); if (wave < 2f) wave = -1f }
        val near = depth.coerceIn(0f, 1f)
        zoom = 1f + 0.16f * near * (2f - near) + 0.05f * energy

        if (pose == target && v.all { it == 0f }) { moved = false; return } // almost always: nothing to work out, and nothing to allocate
        val before = pose
        if (target.under != pose.under) { pose = pose.copy(under = target.under); if (!calm) black = 1f } // from the other side: through black, not turning inside out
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

/**
 * One level of quality. [scale] is over the pixels of the screen, and what is missing is enlarged by the display. The levels that the phone
 * chooses by itself for the battery or the heat give up frames, never definition; only frames that do not arrive in time can take some of it.
 * [fps] is a ceiling: the real rate is always a whole part of what the display is doing ([Pacer]).
 */
enum class Tier(val scale: Float, val fps: Int, val dust: Int) {
    SAVER(0.75f, 30, 0),
    LOW(0.85f, 60, 60),
    MEDIUM(1f, 60, 90),
    HIGH(1f, 120, 90),
}

/** Why the hole is drawing below what was asked. */
enum class Brake { NONE, BATTERY, HEAT, SLOW }

/**
 * The budget: never above what the person chose, and below it while the battery is low, the phone is hot or frames are missed.
 * One stumble does not count: it takes a second and a half going badly. It tries to climb again soon the first time, and waits twice as long after each
 * fall, so that a bad moment (a game that closes, the phone starting) does not leave it low, and a phone that cannot is left in peace.
 */
class Governor(power: Power) {
    private val best = when (power) { Power.SMOOTH -> Tier.HIGH; Power.BALANCED, Power.STILL -> Tier.MEDIUM; Power.SAVER -> Tier.SAVER }
    private var ceiling = Tier.HIGH
    private var why = Brake.NONE
    private var held = best
    private var frames = 0
    private var late = 0
    private var calm = 0
    private var falls = 0

    val tier: Tier get() = minOf(best, minOf(ceiling, held))
    val brake: Brake get() = when { tier == best -> Brake.NONE; ceiling <= held -> why; else -> Brake.SLOW }

    /** [heat] = Android's thermal status; [saving] = battery saver on, or battery low, if the person allows it to count. */
    fun conditions(heat: Int, saving: Boolean) {
        ceiling = when { heat >= 3 -> Tier.SAVER; saving || heat == 2 -> Tier.MEDIUM; else -> Tier.HIGH }
        why = when { heat >= 2 -> Brake.HEAT; saving -> Brake.BATTERY; else -> Brake.NONE }
    }

    /** One frame drawn, [wasLate] if it missed its turn. Returns true when the level changed. */
    fun frame(wasLate: Boolean): Boolean {
        val before = tier
        val window = before.fps * 3 / 2 // a second and a half
        frames++
        if (wasLate) late++
        val bad = late.toFloat() / frames
        if ((frames >= window / 3 && bad > 0.6f) || (frames >= window && bad > 0.2f)) {
            if (before != Tier.SAVER) { held = Tier.entries[before.ordinal - 1]; falls++ }
            restart(); calm = 0
        } else if (frames >= window) {
            restart()
            if (bad < 0.03f && held < best) { if (++calm >= 4 shl minOf(falls, 8)) { calm = 0; held = Tier.entries[held.ordinal + 1] } } else calm = 0
        }
        return tier != before
    }

    private fun restart() { frames = 0; late = 0 }
}
