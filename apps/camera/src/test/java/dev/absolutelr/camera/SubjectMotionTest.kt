package dev.absolutelr.camera

import dev.absolutelr.camera.preview.SubjectMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.floor
import kotlin.math.sin

class SubjectMotionTest {
    private val w = 120
    private val h = 160

    /** A room with texture everywhere; ([ax], [ay]) how far a box of 36×48 in the middle went; ([hx], [hy]) how far the hand went. */
    private fun picture(hx: Float, hy: Float, ax: Float = 0f, ay: Float = 0f, noise: Float = 1.5f, light: Float = 1f, seed: Long = 1, turn: Float = 0f, zoom: Float = 1f): FloatArray {
        val co = kotlin.math.cos(Math.toRadians(turn.toDouble())).toFloat() * zoom
        val si = kotlin.math.sin(Math.toRadians(turn.toDouble())).toFloat() * zoom
        val r = Random(seed)
        fun wall(x: Float, y: Float): Float { val i = floor(x / 9).toInt(); val j = floor(y / 11).toInt(); return 90 + 34 * sin(i * 1.7f + j * 2.9f) + 16 * sin(x * 0.55f) * sin(y * 0.43f) }
        fun thing(x: Float, y: Float): Float { val i = floor(x / 7).toInt(); val j = floor(y / 8).toInt(); return 120 + 50 * sin(i * 2.3f + j * 1.3f) }
        return FloatArray(w * h) {
            var v = 0f
            for (k in 0 until 4) {   // four samples per pixel, as a real reduction does
                val x0 = it % w + 0.25f + 0.5f * (k and 1) - w / 2f
                val y0 = it / w + 0.25f + 0.5f * (k shr 1) - h / 2f
                val x = co * x0 - si * y0 + w / 2f + hx
                val y = si * x0 + co * y0 + h / 2f + hy
                val u = x - ax - 42
                val t = y - ay - 56
                v += 0.25f * (if (u in 0f..36f && t in 0f..48f) thing(u, t) else wall(x, y))
            }
            (light * v + noise * r.nextGaussian().toFloat()).coerceIn(0f, 255f)
        }
    }

    private fun speed(a: FloatArray, b: FloatArray) = SubjectMotion.measure(a, b, w, h, 0.1f).speed

    @Test fun theHandIsNotASubject() {
        for ((x, y) in listOf(0f to 0f, 0.4f to -0.3f, 2f to 1f, -3f to 2.5f, 4.5f to 0f)) {
            val r = SubjectMotion.measure(picture(0f, 0f), picture(x, y, seed = 2), w, h, 0.1f)
            assertEquals("la mano corrió $x, $y (${r.share})", 0f, r.speed, 0f)
        }
    }

    @Test fun aHandThatTurnsOrComesCloserIsNotASubjectEither() {
        for ((t, z) in listOf(0.7f to 1f, -1.6f to 1f, 0f to 1.012f, 0f to 0.98f, 1.2f to 1.01f)) {
            val r = SubjectMotion.measure(picture(0f, 0f), picture(0.8f, -1.3f, turn = t, zoom = z, seed = 2), w, h, 0.7f)
            assertEquals("giro $t°, tamaño $z (${r.share})", 0f, r.speed, 0f)
        }
        val both = SubjectMotion.measure(picture(0f, 0f), picture(0.8f, -1.3f, ax = 3f, turn = 1.2f, seed = 2), w, h, 0.1f).speed
        assertTrue("con la mano girando, lo que se mueve se sigue viendo: $both", both in 18f..42f)
    }

    @Test fun whatMovesIsMeasuredWhateverTheHandDoes() {
        for ((x, y) in listOf(0f to 0f, 1.5f to -1f)) for (d in listOf(1.5f, 2f, 3f, 4f)) {
            val v = speed(picture(0f, 0f), picture(x, y, ax = d, seed = 2))
            assertTrue("$d px en un décimo de segundo → $v", v in d * 10 - 8..d * 10 + 8)
        }
    }

    @Test fun somethingTooFastStillCounts() = assertTrue(speed(picture(0f, 0f), picture(0f, 0f, ax = 14f, ay = 3f, seed = 2)) >= 30f)

    @Test fun autoExposureAndLampsAreNotMovement() {
        assertEquals(0f, speed(picture(0f, 0f), picture(0f, 0f, light = 1.12f, seed = 2)), 0f)
        assertEquals("noche con ruido", 0f, speed(picture(0f, 0f, noise = 7f), picture(0.5f, 0.3f, noise = 7f, seed = 2)), 0f)
    }

    @Test fun aBlankWallSaysNothing() = assertEquals(0f, speed(FloatArray(w * h) { 100f }, FloatArray(w * h) { 100f }), 0f)

    @Test fun oneReadingIsNotEnough() {
        val m = SubjectMotion.Memory()
        assertNull(m.speed(0))
        m.add(1000, 300f)
        assertNull(m.speed(1000))
        m.add(1100, 0f); m.add(1200, 0f)
        assertEquals("uno solo pudo ser casualidad", 0f, m.speed(1200)!!, 0f)
        m.add(1300, 280f)
        assertEquals(280f, m.speed(1300)!!, 0f)
        assertNull("lo viejo no dice nada de ahora", m.speed(4000))
    }
}
