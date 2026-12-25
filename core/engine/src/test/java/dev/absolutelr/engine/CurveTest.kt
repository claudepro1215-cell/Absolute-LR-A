package dev.absolutelr.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CurveTest {
    @Test fun there_and_back() {
        for (range in listOf(1..255, 1..2047, 1..4095)) {
            for (v in range step 7) assertTrue("$v de $range", abs(Curve.toValue(Curve.toPlace(v, range), range) - v) <= 1)
            assertEquals(range.first, Curve.toValue(0f, range)); assertEquals(range.last, Curve.toValue(1f, range))
        }
    }
    @Test fun it_never_turns_the_screen_off() { for (i in 0..100) assertTrue(Curve.toValue(i / 100f, 1..255) >= 1); assertEquals(1, Curve.toValue(-3f, 1..255)) }
    @Test fun half_way_is_dark_as_in_android() = assertTrue(Curve.toValue(0.5f, 1..255) in 18..26)
}
