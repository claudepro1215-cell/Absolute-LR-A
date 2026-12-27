package dev.absolutelr.system.panel

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The movement of the panel, without any screen: numbers in, numbers out, so that it can be tested.
 *
 * One value leads: the finger while it is down, a spring when it lets go. The pieces do not copy it: each one is tied to it by a
 * spring of its own, looser the further it is from the corner where the panel comes out. That is what makes them arrive one after
 * another, trail behind the finger, and turn around without a jump if it changes its mind: position and speed are always
 * continuous. Every step is the exact solution of the spring, so the path is the same at 60 and at 120 frames per second.
 */
class Motion(val pieces: Int) {
    private val x = FloatArray(pieces)
    private val v = FloatArray(pieces)
    var lead = 0f; private set
    var speed = 0f; private set
    private var goal = 0f
    private var held = true
    private var slow = 0

    /** Faster or slower, as the person chose. */
    var pace = 1f

    fun at(i: Int) = x[i.coerceIn(0, pieces - 1)]
    val opening: Boolean get() = !held && goal > 0.5f

    /** The finger is in charge. */
    fun hold(p: Float) { held = true; goal = p; lead = p }

    /**
     * The finger let go with this [velocity] (in panels per second), or somebody asked to open or close. Opening keeps only a part of
     * the speed of the finger: with all of it, a flick makes everything appear at once.
     */
    fun send(to: Float, velocity: Float) { held = false; goal = to; speed = velocity.coerceIn(-14f, if (to > 0.5f) 3.2f else 14f) }

    /** At once: the screen went off, or the person prefers no movement. */
    fun jump(to: Float) { held = false; goal = to; lead = to; speed = 0f; x.fill(to); v.fill(0f) }

    /** Moves everything [seconds] forward. False when there is nothing left to move. */
    fun step(seconds: Float): Boolean {
        // after a hitch it goes on from where it was, it does not leap to where it should be; but if everything is slow, slow motion would be worse
        slow = if (seconds > 0.05f) slow + 1 else 0
        val dt = seconds.coerceIn(0f, if (slow > 2) 0.12f else 0.034f) * pace
        val out = held || goal > 0.5f
        val before = lead
        if (!held) spring(lead, speed, goal, if (out) 17f else 34f, 1f, dt) { p, s -> lead = p; speed = s }
        // in the middle of the step: a piece that chased where the leader ends up would hear of it too early
        val seen = (before + lead) / 2
        var busy = !held && (abs(lead - goal) > REST || abs(speed) > REST * 20)
        for (i in 0 until pieces) {
            // coming out, the ones next to the corner go first; going in, the far ones, which are the ones that have further to go
            val order = if (out) i else pieces - 1 - i
            val w = (if (out) 46f else 85f) / (1f + order * (if (out) 0.20f else 0.08f))
            spring(x[i], v[i], seen, w, if (out) 0.90f else 1f, dt) { p, s -> x[i] = p; v[i] = s }
            if (abs(x[i] - lead) > REST || abs(v[i]) > REST * 20) busy = true
        }
        // gone for whoever looks: what is left of the way is less than what can be seen, and the screen below is wanted
        if (busy && !out && lead < 0.006f && x.all { it < 0.014f }) busy = false
        if (!busy && !held) { lead = goal; speed = 0f; x.fill(goal); v.fill(0f) }
        return busy
    }

    companion object {
        private const val REST = 0.0012f

        /**
         * How far the hole has fallen into itself when the panel is this open: 0 = whole, 1 = nothing left of it. The panel closes as
         * (1 + x)·e^(-x), almost all of it at the beginning; this undoes that curve, so that the fall is even in time, and ends a
         * little before the last piece is gone. Being tied to the panel and not to a clock, the finger can take it back too.
         */
        fun fallen(lead: Float) = (gone(lead) / 5.2f).coerceIn(0f, 1f)

        /**
         * The other way round: the panel opens as 1 - (1 + x)·e^(-x), and the hole comes out of a point of light, evenly in time, until it
         * is whole a little before everything rests. 1 = still nothing, 0 = whole.
         */
        fun unborn(lead: Float) = (1 - gone(1 - lead) / 7.6f).coerceIn(0f, 1f)

        /** The x of (1 + x)·e^(-x) = [part]: how long ago a movement of this kind began, for what is left of it. */
        private fun gone(part: Float): Float {
            if (part >= 1f) return 0f
            if (part <= 0.0005f) return 10f
            val a = -ln(part)
            var x = a + sqrt(2 * a)
            repeat(6) { x += (ln(1 + x) - x + a) * (1 + x) / x }
            return x
        }

        /** Where a spring is after [t]: [w] how stiff, [z] how damped (1 = arrives without going past). */
        inline fun spring(x: Float, v: Float, to: Float, w: Float, z: Float, t: Float, then: (Float, Float) -> Unit) {
            val d = x - to
            if (z >= 1f) {
                val c = v + w * d
                val e = exp(-w * t)
                then(to + (d + c * t) * e, (v - w * c * t) * e)
            } else {
                val r = w * sqrt(1 - z * z)
                val c = (v + z * w * d) / r
                val e = exp(-z * w * t)
                val co = cos(r * t); val si = sin(r * t)
                val p = e * (d * co + c * si)
                then(to + p, -z * w * p + e * r * (c * co - d * si))
            }
        }
    }
}

/** What the drawing needs to know of the movement. */
interface Flowing {
    /** 0 = closed, 1 = open. */
    fun lead(): Float
    /** The same for one piece; it can go a little past 1 before resting. */
    fun at(piece: Int): Float
    /** 0 = controls, 1 = notifications. */
    fun side(): Float
    /** The ring of light that leaves the corner when the panel opens: 0 … 1, or below 0 when there is none. */
    fun wave(): Float
    /** How far the hole is folded into itself: 1 = a point, or nothing; 0 = whole. It unfolds as the panel opens and falls as it closes. */
    fun fall(): Float = 0f
}
