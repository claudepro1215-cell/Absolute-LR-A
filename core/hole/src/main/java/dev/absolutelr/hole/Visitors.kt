package dev.absolutelr.hole

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** How often somebody passes by. */
enum class Traffic(internal val first: ClosedFloatingPointRange<Float>, internal val next: ClosedFloatingPointRange<Float>) {
    NONE(0f..0f, 0f..0f), SOMETIMES(8f..40f, 60f..180f), OFTEN(3f..10f, 12f..35f)
}

/** Who can pass, how long it takes, in seconds, and how rare it is. */
enum class Guest(val seconds: Float, internal val weight: Int) {
    PLANET(28f, 24), RINGED(32f, 22), MOON(30f, 14), LENSED(30f, 18), COMET(10f, 14), PROBE(36f, 6),
    /** The dust writes the two letters. */
    SIGNATURE(10f, 2),
}

/**
 * Who passes near the hole from time to time. Only seconds that somebody is looking count: with the screen off, or with an app on top, whoever was passing
 * waits where it was. No graphics here: it says where each world is, in the numbers that hole.frag wants (WORLD and NATURE of 1 and 2).
 */
class Visitors(private val dice: Random = Random.Default) {
    /** Two worlds, eight numbers each. The fifth is what it is; 0 = there is nobody. */
    val worlds = FloatArray(16)
    /** 0 = the dust falls as always, 1 = it is writing. */
    var gather = 0f; private set
    var guest: Guest? = null; private set
    /** Something has just fallen into the hole. Whoever reads it puts it back. */
    var fell = false

    private var age = 0f
    private var wait = -1f
    private var last: Guest? = null
    private var way = 1f
    private var high = 0f
    private var lean = 0f

    /** Now, whatever the traffic. */
    fun call(who: Guest = pick()) {
        guest = who; last = who; age = 0f
        way = if (dice.nextBoolean()) 1f else -1f
        high = dice.nextFloat()
        lean = 0.25f + 0.5f * dice.nextFloat()
        fell = false
    }

    private fun pick(): Guest {
        val able = Guest.entries.filter { it != last }
        var n = dice.nextInt(able.sumOf { it.weight })
        return able.first { n -= it.weight; n < 0 }
    }

    private fun ClosedFloatingPointRange<Float>.any() = start + (endInclusive - start) * dice.nextFloat()

    /** [aspect]: width of the screen over its height. */
    fun step(d: Float, traffic: Traffic, pose: Pose, aspect: Float) {
        val g = guest
        if (g == null) {
            if (traffic == Traffic.NONE) { wait = -1f; return }
            if (wait < 0f) wait = traffic.first.any()
            wait = minOf(wait, traffic.next.endInclusive) - d
            if (wait <= 0f) call()
            return
        }
        age += d
        worlds.fill(0f); gather = 0f
        if (age >= g.seconds) { guest = null; wait = if (traffic == Traffic.NONE) -1f else traffic.next.any(); if (g == Guest.COMET) fell = true; return }
        val t = age / g.seconds
        // from side to side: over the dark, where nothing is read
        val x = if (way > 0) 1.16f - 1.32f * t else -0.16f + 1.32f * t
        val y = (if (pose.low) 0.52f + 0.09f * high else 0.075f + 0.05f * high) + (if (way > 0) 0.20f * t else 0.20f * (1 - t))
        val u = pose.shadow / HALF
        fun put(slot: Int, px: Float, py: Float, size: Float, depth: Float, kind: Float, turn: Float, light: Float, tilt: Float) {
            val i = slot * 8
            worlds[i] = (px - pose.cx) * aspect / u; worlds[i + 1] = -(py - pose.cy) / u; worlds[i + 2] = size / u; worlds[i + 3] = depth
            worlds[i + 4] = kind; worlds[i + 5] = turn; worlds[i + 6] = light; worlds[i + 7] = tilt
        }
        when (g) {
            Guest.PLANET -> put(0, x, y, 0.030f, -2f, GAS, 0.1f + age * 0.012f, 1.25f, lean)
            Guest.RINGED -> put(0, x, y, 0.0215f, -2.4f, RINGS, 0.1f + age * 0.014f, 1.25f, lean)
            Guest.MOON -> {
                val a = age * 0.75f
                val far = sin(a) < 0
                put(if (far) 1 else 0, x, y, 0.022f, -2f, ROCK, 0.3f + age * 0.010f, 1.35f, lean)
                put(if (far) 0 else 1, x + 0.054f * cos(a) / aspect, y + 0.012f * sin(a), 0.0058f, -2f, ROCK, 0.7f, 1.35f, 0f)
            }
            Guest.LENSED -> {
                // straight on, behind the hole: what bends is its light
                val up = if (way > 0) 1f else -1f
                val i = 0
                if (pose.low) { val s = if (way > 0) t else 1 - t; worlds[i] = 5.4f - 11.6f * s; worlds[i + 1] = -7.0f + 6.4f * s }
                else { worlds[i] = -4.4f + 5.2f * t; worlds[i + 1] = up * (7.8f - 17f * t) }
                worlds[i + 2] = 0.62f; worlds[i + 3] = 7f
                worlds[i + 4] = GAS; worlds[i + 5] = 0.1f + age * 0.012f; worlds[i + 6] = 1.5f; worlds[i + 7] = lean
            }
            Guest.COMET -> {
                fun at(s: Float): Pair<Float, Float> {
                    val x0 = if (pose.low) (if (way > 0) 1.05f else 0.70f) else if (way > 0) -0.05f else 0.42f
                    val y0 = if (pose.low) (if (way > 0) 0.66f + 0.10f * high else 1.03f) else if (way > 0) 0.06f + 0.05f * high else -0.04f
                    val x2 = pose.cx - (if (pose.low) 0.5f else 1.7f) * u / aspect; val y2 = pose.cy + (if (pose.low) 1.9f else 0.7f) * u
                    val x1 = x0 + (x2 - x0) * 0.25f; val y1 = y0 + (y2 - y0) * 0.62f
                    val r = 1 - s
                    return (r * r * x0 + 2 * r * s * x1 + s * s * x2) to (r * r * y0 + 2 * r * s * y1 + s * s * y2)
                }
                val s = t.pow(1.7f)
                val (cx, cy) = at(s); val (nx, ny) = at(s + 0.01f)
                val left = ((1 - t) / 0.10f).coerceIn(0f, 1f) // the last tenth, it stretches and goes out
                put(0, cx, cy, 0.0052f * (0.35f + 0.65f * left), -0.5f, TAIL, age * 0.35f, 1.1f * left * smooth(t / 0.06f), atan2(ny - cy, -(nx - cx) * aspect))
            }
            Guest.PROBE -> put(0, if (way > 0) -0.06f + 1.12f * t else 1.06f - 1.12f * t, if (pose.low) 0.94f - 0.44f * t else 0.62f - 0.52f * t, 0.0095f, -1f, CRAFT, (age / 2.6f) % 1f, 1f, 0.4f + age * 0.06f)
            Guest.SIGNATURE -> gather = smooth(age / 2.8f) * (1 - smooth((age - 7.2f) / 2.6f))
        }
    }

    private companion object {
        /** The shadow of a hole is 2.6 times its horizon. */
        const val HALF = 2.598f
        const val ROCK = 0.5f; const val GAS = 1f; const val RINGS = 2f; const val TAIL = 3f; const val CRAFT = 4f
        fun smooth(x: Float): Float { val k = x.coerceIn(0f, 1f); return k * k * (3 - 2 * k) }
    }
}

/**
 * What is the same for every hole that this process shows: how far the matter has turned and who is passing. The lock screen and home may be two surfaces with
 * two threads; with this, one goes on exactly from the picture that the other left.
 */
class Sky {
    @Volatile var spin = 60.0
    @Volatile var time = 40.0
    val visitors = Visitors()
    /** The disk has already opened once: whoever comes later finds it open. */
    @Volatile var opened = false
    /** When it was last drawn, by the clock of the machine. */
    @Volatile internal var seenAt = 0L
    /** Only one moves the sky at a time; the rest look at it. */
    @Volatile internal var lead: Rig? = null

    companion object { val shared = Sky() }
}
