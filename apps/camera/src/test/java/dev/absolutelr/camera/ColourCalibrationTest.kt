package dev.absolutelr.camera

import dev.absolutelr.camera.capture.ColourCalibration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** With the calibrations that two real phones write in their DNG files. */
class ColourCalibrationTest {
    private fun f(vararg v: Double) = FloatArray(v.size) { v[it].toFloat() }
    private val n5x = ColourCalibration(
        6504f, 2856f, f(0.8125, -0.2266, -0.125, -0.3203, 1.2656, 0.0391, -0.0391, 0.2266, 0.4453), f(1.0078, -0.2891, -0.2188, -0.5625, 1.6328, -0.0469, -0.0625, 0.2109, 0.625),
        f(0.5781, 0.2188, 0.1641, 0.1562, 0.8438, 0.0, -0.0156, -0.2891, 1.1328), f(0.6875, 0.0156, 0.2656, 0.2109, 0.6797, 0.1016, 0.0, -0.5391, 1.3672),
        f(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.9766), f(0.9922, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.9688),
    )
    private val n6 = ColourCalibration(6504f, 2856f, f(0.6953, -0.0859, -0.0938, -0.4609, 1.2969, 0.1328, -0.1094, 0.2578, 0.5391), f(1.2187, -0.4297, -0.25, -0.4609, 1.5, 0.0156, -0.0469, 0.2188, 0.6094), null, null)

    private fun rows(m: FloatArray) = (0 until 3).map { m[it * 3] + m[it * 3 + 1] + m[it * 3 + 2] }

    @Test fun whiteStaysWhiteUnderAnyLight() {
        for (c in listOf(n5x, n6)) for (n in listOf(f(0.4766, 1.0078, 0.5547), f(0.55, 1.0, 0.65), f(0.7, 1.0, 0.45), f(0.9219, 1.0, 0.3594))) {
            val r = c.matrix(n)
            assertNotNull("${n.toList()}", r)
            rows(r!!.matrix).forEach { assertEquals(1f, it, 1e-3f) }
        }
    }

    @Test fun theTemperatureOfTheLightIsFound() {
        assertTrue("mediodía", n5x.matrix(f(0.4766, 1.0078, 0.5547))!!.kelvin in 4300f..6500f)
        assertTrue("calle con lámparas", n6.matrix(f(0.9219, 1.0, 0.3594))!!.kelvin in 2200f..3000f)
    }

    @Test fun itAgreesWithTheReferenceImplementation() {
        // tools/fusion-lab/dng2burst.py, whose colours were compared with the JPEG of twenty cameras
        fun near(want: FloatArray, got: FloatArray) = got.indices.forEach { assertEquals("${got.toList()}", want[it], got[it], 0.04f) }
        near(f(1.636, -0.608, -0.028, -0.267, 1.362, -0.095, -0.011, -0.672, 1.684), n5x.matrix(f(0.4766, 1.0078, 0.5547))!!.matrix)
        near(f(1.832, -0.832, 0.0, -0.336, 1.414, -0.078, -0.062, -1.218, 2.280), n6.matrix(f(0.9219, 1.0, 0.3594))!!.matrix)
    }

    @Test fun redGoesToRedAndNotBeyondReason() {
        for (r in listOf(n5x.matrix(f(0.4766, 1.0078, 0.5547))!!, n6.matrix(f(0.9219, 1.0, 0.3594))!!)) {
            val m = r.matrix
            for (i in 0 until 3) assertTrue("la diagonal manda: ${m.toList()}", m[i * 4] > 1f && (0 until 3).all { it == i || abs(m[i * 3 + it]) < m[i * 4] })
        }
    }

    @Test fun withTheTwoLampsInTheMiddleTheResultIsInTheMiddle() {
        val day = n5x.matrix(f(0.4766, 1.0078, 0.5547))!!.matrix
        val lamp = n5x.matrix(f(0.80, 1.0, 0.40))!!.matrix
        val mid = n5x.matrix(f(0.60, 1.0, 0.48))!!.matrix
        assertTrue(mid[0] in minOf(day[0], lamp[0]) - 0.05f..maxOf(day[0], lamp[0]) + 0.05f)
    }

    @Test fun nonsenseIsNotACalibration() {
        assertNull("sin luz", n5x.matrix(f(0.0, 1.0, 0.5)))
        val z = FloatArray(9)
        assertNull("todo ceros", ColourCalibration(6504f, 2856f, z, z, z, z).matrix(f(0.5, 1.0, 0.6)))
        val same = f(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)
        assertNull("identidad: no separa los colores", ColourCalibration(5003f, 5003f, same, null, null, null).matrix(f(1.0, 1.0, 1.0))?.takeIf { it.matrix[0] < 1.2f && it.matrix[8] < 1.0f })
    }

    @Test fun strengthComparesTwoMatrices() {
        val m = n5x.matrix(f(0.4766, 1.0078, 0.5547))!!.matrix
        assertEquals(1f, ColourCalibration.strength(m, m), 1e-4f)
        // the same with a third of its colour taken away
        val pale = FloatArray(9) { val l = floatArrayOf(0.2126f, 0.7152f, 0.0722f); val y = (0 until 3).map { k -> l[k] * m[k * 3 + it % 3] }.sum(); y + 0.67f * (m[it] - y) }
        assertEquals(0.67f, ColourCalibration.strength(pale, m), 0.03f)
    }

    @Test fun lampsOfTheStandard() {
        assertEquals(2856f, ColourCalibration.lamp(17), 0f)
        assertEquals(6504f, ColourCalibration.lamp(21), 0f)
        assertEquals("D65 por su cromaticidad", 6504f, ColourCalibration.temperature(0.3127f, 0.3290f), 40f)
        assertEquals("lámpara A", 2856f, ColourCalibration.temperature(0.4476f, 0.4074f), 40f)
    }
}
