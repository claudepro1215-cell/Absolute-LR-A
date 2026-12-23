package dev.absolutelr.gaming.hole

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * Where the hole is and how it is lit. Positions are fractions of the screen; [shadow] is the radius of the dark core as a
 * fraction of the height. [left], [right], [top] and [bottom] darken that side, so that the data over it can be read.
 */
data class Pose(
    val cx: Float = 0.5f, val cy: Float = 0.5f, val shadow: Float = 0.17f, val elev: Float = 0.16f, val roll: Float = -0.05f, val outer: Float = 13f,
    val gain: Float = 1f, val left: Float = 0f, val right: Float = 0f, val top: Float = 0f, val bottom: Float = 0f, val sky: Float = 1f, val reach: Float = 0.42f,
)

/** How fast matter turns and how bright it is, by what is going on. */
enum class Mood(val speed: Float, val energy: Float) {
    /** Nothing going on: slow and calm. */ REST(1f, 0f),
    /** A game is chosen and ready to start. */ READY(1.35f, 0.12f),
    /** A session is being measured: steady. */ SESSION(1.9f, 0.26f),
    /** The laboratory is working the phone hard. */ STRESS(3.2f, 0.62f),
}

/** The moving parts, without any graphics: given what is wanted and the time gone by, says how things are now. */
class Rig(start: Pose = Pose()) {
    var pose = start; private set
    var spin = 60f; private set
    var time = 40f; private set
    var energy = 0f; private set
    var shift = 0f; private set
    var wave = -1f; private set
    var reveal = 0f; private set
    var black = 0f; private set
    /** The composition moved in this step: the paths of light have to be computed again. */
    var moved = true; private set

    private var target = start
    private var mood = Mood.REST
    private var speed = 1f
    private var kick = 0f
    private var alert = -1f
    private var diving = -1f
    private val v = FloatArray(6)

    fun aim(p: Pose, jump: Boolean = false) { target = p; if (jump) { pose = p; v.fill(0f); moved = true } }
    fun feel(m: Mood) { mood = m }
    /** Light runs through the disk, from the edge to the core. */
    fun pulse(strength: Float = 0.5f) { kick = maxOf(kick, strength); wave = pose.outer }
    /** Performance fell: the outer disk shifts to red for a moment. */
    fun redshift() { if (alert < 0f || alert > 0.6f) alert = 0f }
    /** Falls through the horizon until everything is black. */
    fun dive() { diving = 0f; kick = 1f; wave = pose.outer }
    fun surface() { diving = -1f; black = 0f; reveal = 0f; pose = target; v.fill(0f); moved = true }
    val diveDone: Boolean get() = black >= 1f
    val still: Boolean get() = !moved && kick < 0.01f && alert < 0f && diving < 0f && reveal >= 1f && wave < 0f

    /** [reduced]: jumps to the final state instead of travelling. */
    fun step(dt: Float, reduced: Boolean = false) {
        val d = dt.coerceIn(0f, 0.1f)
        time += d
        reveal = if (reduced) 1f else minOf(1f, reveal + d / 1.5f)
        kick *= exp(-d * 1.5f)
        val goal = mood.speed + 5.5f * kick
        speed += (goal - speed) * (1 - exp(-d * 3.5f))
        energy += (mood.energy + kick - energy) * (1 - exp(-d * 6f))
        spin += d * speed
        if (wave > 0f) { wave -= d * (3.5f + 26f / wave.coerceAtLeast(1f)); if (wave < 2f) wave = -1f }
        if (alert >= 0f) { alert += d / 1.9f; shift = if (alert >= 1f) { alert = -1f; 0f } else (if (alert < 0.18f) alert / 0.18f else ((1f - alert) / 0.82f).pow(1.6f)) * 0.8f }

        val before = pose
        if (reduced) { pose = target; v.fill(0f) } else {
            val w = 5.2f
            fun go(i: Int, x: Float, to: Float): Float {
                // exact step of a critically damped spring: the same path at any frame rate
                val x0 = x - to
                val c = v[i] + w * x0
                val e = exp(-w * d)
                v[i] = (v[i] - w * c * d) * e
                return to + (x0 + c * d) * e
            }
            fun ease(a: Float, b: Float) = a + (b - a) * (1 - exp(-d * 5f))
            pose = pose.copy(
                cx = go(0, pose.cx, target.cx), cy = go(1, pose.cy, target.cy), shadow = go(2, pose.shadow, target.shadow), elev = go(3, pose.elev, target.elev), roll = go(4, pose.roll, target.roll), outer = go(5, pose.outer, target.outer),
                gain = ease(pose.gain, target.gain), left = ease(pose.left, target.left), right = ease(pose.right, target.right), top = ease(pose.top, target.top), bottom = ease(pose.bottom, target.bottom), sky = ease(pose.sky, target.sky), reach = ease(pose.reach, target.reach),
            )
            val far = maxOf(abs(pose.cx - target.cx), abs(pose.cy - target.cy), abs(pose.shadow - target.shadow), maxOf(abs(pose.elev - target.elev), abs(pose.roll - target.roll), abs(pose.outer - target.outer) * 0.02f))
            if (far < 0.0004f && v.all { abs(it) < 0.002f }) { pose = pose.copy(cx = target.cx, cy = target.cy, shadow = target.shadow, elev = target.elev, roll = target.roll, outer = target.outer); v.fill(0f) }
        }
        if (diving >= 0f) {
            diving += d / (if (reduced) 0.12f else 0.74f)
            val k = diving.coerceAtMost(1f)
            if (!reduced) pose = pose.copy(shadow = target.shadow * (1f + 13f * k.pow(3.2f)), cx = target.cx + (0.5f - target.cx) * k * k, cy = target.cy + (0.5f - target.cy) * k * k, left = pose.left * (1 - k), right = pose.right * (1 - k), top = pose.top * (1 - k), bottom = pose.bottom * (1 - k))
            black = ((k - 0.70f) / 0.30f).coerceIn(0f, 1f)
        }
        moved = pose.cx != before.cx || pose.cy != before.cy || pose.shadow != before.shadow || pose.elev != before.elev || pose.roll != before.roll || pose.outer != before.outer
    }
}

/** One level of quality. [scale] is over the pixels of the screen: the display hardware does the enlarging, for free. */
enum class Tier(val scale: Float, val steps: Int, val samples: Int, val fps: Int, val dust: Int) {
    SAVER(0.26f, 90, 2, 20, 0),
    LOW(0.32f, 110, 4, 30, 40),
    MEDIUM(0.42f, 130, 6, 60, 80),
    HIGH(0.55f, 160, 8, 60, 110),
}

enum class HoleQuality { AUTO, HIGH, LOW, STILL }

/**
 * The budget. Starts in the middle, goes down as soon as frames are missed or the phone heats up, and goes up only after a
 * long time with everything on time. Two failures at the same level and it does not try that level again.
 */
class Governor(private val mode: HoleQuality) {
    var tier = when (mode) { HoleQuality.HIGH -> Tier.HIGH; HoleQuality.LOW -> Tier.LOW; HoleQuality.STILL -> Tier.HIGH; HoleQuality.AUTO -> Tier.MEDIUM }
        private set
    private var frames = 0
    private var late = 0
    private var calm = 0
    private var streak = 0
    /** Not even the lowest level keeps up: the hole moves only now and then, so as not to take anything from the rest. */
    var exhausted = false; private set
    private val failed = IntArray(Tier.entries.size)
    private var ceiling = Tier.HIGH

    /** [heat] = Android's thermal status, [saver] = battery saver on. Called when they change. */
    fun conditions(heat: Int, saver: Boolean) {
        ceiling = when { saver || heat >= 3 -> Tier.SAVER; heat == 2 -> Tier.LOW; heat == 1 -> Tier.MEDIUM; else -> Tier.HIGH }
        if (tier > ceiling) change(ceiling)
    }

    /** One frame drawn, [late] if it missed its turn. Returns true when the level changed. */
    fun frame(wasLate: Boolean): Boolean {
        frames++
        if (wasLate) { late++; streak++ } else streak = 0
        // far too much for this phone: a fifth of a second is enough to know, there is no need for a second and a half
        if (streak >= 12 && mode != HoleQuality.HIGH) {
            streak = 0
            if (tier == Tier.SAVER) { exhausted = true; return false }
            failed[tier.ordinal] = 2
            change(Tier.entries[tier.ordinal - 1])
            return true
        }
        if (frames < 90) return false
        val bad = late.toFloat() / frames
        frames = 0; late = 0
        if (mode != HoleQuality.AUTO) return false
        if (bad > 0.12f) {
            calm = 0
            failed[tier.ordinal]++
            if (tier != Tier.SAVER) { change(Tier.entries[tier.ordinal - 1]); return true }
        } else if (bad < 0.02f) {
            val next = Tier.entries.getOrNull(tier.ordinal + 1)
            if (++calm >= 6 && next != null && next <= ceiling && failed[next.ordinal] < 2) { calm = 0; change(next); return true }
        } else calm = 0
        return false
    }

    private fun change(t: Tier) { tier = t; frames = 0; late = 0; streak = 0 }
}
