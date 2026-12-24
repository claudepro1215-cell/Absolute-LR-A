package dev.absolutelr.hole

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

class LensTest {
    companion object {
        private lateinit var t: FloatArray
        @JvmStatic @BeforeClass fun once() { t = Lens.table() }
    }

    /** As the shader reads it: blending the four cells around. */
    private fun read(b: Double, angle: Double, what: Int): Double {
        val x = Lens.column(b).coerceIn(0.0, Lens.WIDTH - 1.001); val y = (angle / PI * (Lens.HEIGHT - 1)).coerceIn(0.0, Lens.HEIGHT - 1.001)
        val i = floor(x).toInt(); val j = floor(y).toInt(); val fx = x - i; val fy = y - j
        fun at(a: Int, c: Int) = t[(c * Lens.WIDTH + a) * 4 + what].toDouble()
        return (at(i, j) * (1 - fx) + at(i + 1, j) * fx) * (1 - fy) + (at(i, j + 1) * (1 - fx) + at(i + 1, j + 1) * fx) * fy
    }

    /** One photon followed on its own with tiny steps: b/r after that angle, or null if it fell. */
    private fun follow(b: Double, angle: Double): Double? {
        val n = 20_000; val h = angle / n
        var u = 1 / Lens.CAMERA; var v = sqrt(1 / (b * b) - u * u)
        fun f(x: Double) = -x + 1.5 * x * x
        repeat(n) { // leapfrog, not the method of the table
            v += h / 2 * f(u); u += h * v; v += h / 2 * f(u)
            if (u > 1.0) return null
        }
        return b * u
    }

    @Test fun `every cell is a number`() { assertEquals(Lens.WIDTH * Lens.HEIGHT * 4, t.size); assertTrue(t.all { it.isFinite() }) }

    @Test fun `it says the same as following the photon`() {
        var seen = 0
        for (b in listOf(0.4, 1.1, 2.0, 2.55, 2.61, 2.7, 3.3, 5.0, 8.0, 12.0)) for (a in listOf(0.13, 0.7, 1.5, 2.4, 3.0)) for (turn in 0..1) {
            val want = follow(b, a + turn * PI) ?: continue
            val r = b / want
            if (r < 2.2 || r > 12.0) continue // no disk there
            seen++
            assertEquals("b=$b a=$a turn=$turn", r, b / read(b, a, turn), r * 0.004)
        }
        assertTrue("only $seen", seen > 20)
    }

    @Test fun `far away light bends as Einstein said`() {
        for (b in listOf(20.0, 28.0)) {
            val bent = asin(b / Lens.CAMERA) - read(b, 1.0, 3)
            // 2/b for light that comes and goes from infinity; the camera is closer than that, so a little less
            assertTrue("$b: $bent", bent > 1.4 / b && bent < 2.3 / b)
        }
    }

    @Test fun `without gravity in the middle the path is almost straight`() {
        val b = 25.0
        assertEquals(sin(1.2 + asin(b / Lens.CAMERA)), read(b, 1.2, 0), 0.06)
    }

    @Test fun `the shader looks for each path in the place where the table has it`() {
        val shader = listOf(File("src/main/assets/hole/hole.frag"), File("core/hole/src/main/assets/hole/hole.frag")).first { it.exists() }.readText()
        val (low, high) = Regex("""LENS_AT = vec2\((-?[\d.]+), ([\d.]+)\)""").find(shader)!!.destructured
        val fine = Regex("""LENS_FINE = ([\d.]+)""").find(shader)!!.groupValues[1].toDouble()
        for (b in listOf(0.5, 2.0, 2.6, 3.0, 9.0, 31.0)) {
            val d = b - Lens.CRITICAL
            val s = Math.signum(d) * Math.log(1 + Math.abs(d) * fine)
            assertEquals(Lens.column(b), (s - low.toDouble()) / (high.toDouble() - low.toDouble()) * (Lens.WIDTH - 1), 0.01)
        }
    }
}
