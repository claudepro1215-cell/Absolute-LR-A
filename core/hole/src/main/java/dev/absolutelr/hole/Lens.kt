package dev.absolutelr.hole

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Every path that light can take around the hole, worked out once.
 *
 * A hole that does not turn looks the same from every side, so a photon never leaves the plane that it came in. Its distance after
 * going round an angle only depends on b, how far from the centre it was aimed. That is a table of two inputs, the same for any place, size,
 * inclination and resolution. Before this, each pixel followed its own photon with up to 220 steps, and the answers took 16 bytes per pixel that
 * had to be read again in every frame.
 *
 * One cell has four numbers: b/r after the angles a, a + π and a + 2π (the times that it goes through the plane of the disk), and the angle at
 * which it finally leaves. b/r and not r, because it stays small and smooth when the photon goes far away or falls.
 */
internal object Lens {
    const val WIDTH = 512   // b
    const val HEIGHT = 256  // a, from 0 to π
    /** Distance of the camera, in radii of the hole. */
    const val CAMERA = 46.0
    /** Aimed closer than this, a photon does not come back. */
    const val CRITICAL = 2.598076211353316
    private const val FARTHEST = 32.0
    /** The cells are packed around [CRITICAL], where a hair of difference sends light somewhere else. */
    private const val FINE = 50.0
    private val low = spread(0.0)
    private val high = spread(FARTHEST)
    private const val PARTS = 2

    private fun spread(b: Double): Double { val d = b - CRITICAL; val s = ln(1 + abs(d) * FINE); return if (d < 0) -s else s }

    /** The b of a column, which may be between two. */
    fun aim(column: Double): Double {
        val s = low + (high - low) * column / (WIDTH - 1)
        val d = (exp(abs(s)) - 1) / FINE
        return maxOf(CRITICAL + if (s < 0) -d else d, 1e-3)
    }
    fun column(b: Double): Double = (spread(b) - low) / (high - low) * (WIDTH - 1)

    /** Row by row, RGBA. Some 20 million sums: it is done on the thread of the hole, while everything is still black. */
    fun table(): FloatArray {
        val out = FloatArray(WIDTH * HEIGHT * 4)
        val rows = HEIGHT - 1
        val h = PI / rows / PARTS
        var last = 0.0
        for (x in WIDTH - 1 downTo 0) {
            val b = aim(x.toDouble())
            // u = 1/r. Light bends as u'' = -u + 1.5u²
            var u = 1 / CAMERA
            var v = sqrt(1 / (b * b) - u * u)
            var left = -1.0
            var fell = false
            for (j in 0..3 * rows) {
                val value = (b * if (fell) DEEP else u).toFloat()
                val turn = j / rows
                val row = j % rows
                if (turn < 3) out[(row * WIDTH + x) * 4 + turn] = value
                if (row == 0 && turn > 0) out[(rows * WIDTH + x) * 4 + turn - 1] = value
                var part = 0
                while (part < PARTS && !fell) {
                    val k1 = v; val l1 = bend(u)
                    val k2 = v + h / 2 * l1; val l2 = bend(u + h / 2 * k1)
                    val k3 = v + h / 2 * l2; val l3 = bend(u + h / 2 * k2)
                    val k4 = v + h * l3; val l4 = bend(u + h * k3)
                    val next = u + h / 6 * (k1 + 2 * k2 + 2 * k3 + k4)
                    if (left < 0 && next <= 0 && u > 0) left = (j * PARTS + part) * h + h * u / (u - next)
                    if (!(next <= DEEP)) { fell = true; break }
                    if (next < -1) { u = -1.0; v = 0.0 } else { u = next; v += h / 6 * (l1 + 2 * l2 + 2 * l3 + l4) }
                    part++
                }
            }
            // those that fall do not leave: they take the angle of their neighbour, so that the table has no jump there
            if (left > 0 && b > CRITICAL) last = PI - left
            for (y in 0 until HEIGHT) out[(y * WIDTH + x) * 4 + 3] = last.toFloat()
        }
        return out
    }

    private const val DEEP = 1.5
    private fun bend(u: Double) = -u + 1.5 * u * u
}
