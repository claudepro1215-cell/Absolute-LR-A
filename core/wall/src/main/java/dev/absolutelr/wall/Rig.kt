package dev.absolutelr.wall

import kotlin.math.abs
import kotlin.math.exp

/**
 * Where the hole is and how it is lit. Positions are fractions of the screen; [shadow] is the radius of the dark core as a
 * fraction of the height. The usual one is that of the picture that it comes from. [left], [right], [top] and [bottom] darken that side, so that what is written over it can be read.
 */
data class Pose(
    val cx: Float = 0.5f, val cy: Float = 0.512f, val shadow: Float = 0.0898f, val elev: Float = 0.13f, val roll: Float = 0.39f, val outer: Float = 9f,
    val gain: Float = 1f, val left: Float = 0f, val right: Float = 0f, val top: Float = 0f, val bottom: Float = 0f, val sky: Float = 1f, val reach: Float = 0.6f,
)

/** The light of the matter, from its cold edge to the inner rim, plus the thin ring and the sky. Linear, may go over 1. */
enum class Tone(
    internal val cold: FloatArray, internal val mid: FloatArray, internal val hot: FloatArray, internal val white: FloatArray,
    internal val ring: FloatArray, internal val nebula: FloatArray, internal val gain: Float,
) {
    /** The picture of the design system: white light, warm dust and a blue night. */
    TITANIUM(
        floatArrayOf(0.080f, 0.094f, 0.125f), floatArrayOf(0.47f, 0.415f, 0.395f), floatArrayOf(0.86f, 0.95f, 1.13f), floatArrayOf(1.55f, 1.75f, 2.05f),
        floatArrayOf(0.62f, 0.74f, 1.00f), floatArrayOf(0.0022f, 0.0058f, 0.0135f), 1.15f,
    ),
    /** The one of LR Launcher. */
    ULTRAMARINE(
        floatArrayOf(0.012f, 0.012f, 0.40f), floatArrayOf(0.030f, 0.060f, 1.45f), floatArrayOf(0.17f, 0.46f, 1.95f), floatArrayOf(1.15f, 1.42f, 1.85f),
        floatArrayOf(0.20f, 0.42f, 1.70f), floatArrayOf(0.0012f, 0.0026f, 0.0220f), 0.95f,
    ),
}

/** The moving parts, without any graphics: given what is wanted and the time gone by, says how things are now. */
class Rig(start: Pose = Pose()) {
    var pose = start; private set
    /** Turned phase of the disk. Double: after a few hours on screen, a Float can no longer tell one frame from the next. */
    var spin = 60.0; private set
    var time = 40.0; private set
    var energy = 0f; private set
    var wave = -1f; private set
    var reveal = 0f; private set
    /** 1 = black. A surface that has just appeared starts here and fades in, instead of popping. */
    var black = 1f; private set
    var zoom = 1f; private set
    /** The composition moved in this step. */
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
    fun step(dt: Float, depth: Float = 0f, pace: Float = 1f, calm: Boolean = false, frozen: Boolean = false) {
        val d = dt.coerceIn(0f, 0.1f)
        val quiet = calm || frozen
        reveal = if (quiet) 1f else minOf(1f, reveal + d / 1.5f)
        black = if (calm) 0f else maxOf(0f, black - d / 0.26f)
        if (quiet) { kick = 0f; wave = -1f } else kick *= exp(-d * 1.5f)
        if (!frozen) {
            speed += (pace * (1f + 5.5f * kick) - speed) * (1 - exp(-d * 3.5f))
            time += d.toDouble() * pace
            spin += d.toDouble() * speed
        }
        energy += (kick - energy) * (1 - exp(-d * 6f))
        if (wave > 0f) { wave -= d * (3.5f + 26f / wave.coerceAtLeast(1f)); if (wave < 2f) wave = -1f }
        val near = depth.coerceIn(0f, 1f)
        zoom = 1f + 0.16f * near * (2f - near) + 0.05f * energy

        if (pose == target && v.all { it == 0f }) { moved = false; return } // almost always: nothing to work out, and nothing to allocate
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
