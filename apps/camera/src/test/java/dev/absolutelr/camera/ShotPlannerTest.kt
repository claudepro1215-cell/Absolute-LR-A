package dev.absolutelr.camera

import dev.absolutelr.camera.capture.Exposure
import dev.absolutelr.camera.capture.SceneReading
import dev.absolutelr.camera.capture.SensorLimits
import dev.absolutelr.camera.capture.ShotKind
import dev.absolutelr.camera.capture.ShotPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShotPlannerTest {
    private val lim = SensorLimits(isoMin = 50, isoMax = 12800, exposureMinNs = 20_000, exposureMaxNs = 16_000_000_000, frameNs = 33_333_333, focalPx = 2900f, stabilized = true)
    private val sun = SceneReading(iso = 50, exposureNs = 800_000)
    private val room = SceneReading(iso = 400, exposureNs = 20_000_000)
    private val street = SceneReading(iso = 6400, exposureNs = 33_000_000, shake = 0.02f)

    private fun plan(kind: ShotKind, s: SceneReading, ring: Int = 6, max: Int = 16, zoom: Float = 1f, seconds: Int = 4) =
        ShotPlanner.plan(kind, s, lim, ring, max, true, seconds, zoom)

    @Test fun daylightUsesTheInstantOfTheTouch() {
        val p = plan(ShotKind.AUTO, sun)
        assertEquals(6, p.fromRing)
        assertTrue("casi todo sale del anillo", p.fresh.size <= 1)
        assertEquals(1f, p.gain, 1e-4f)
    }

    @Test fun withoutRingTheSameFramesAreCaptured() {
        val p = plan(ShotKind.AUTO, sun, ring = 0)
        assertEquals(0, p.fromRing)
        assertEquals(7, p.fresh.size)
        assertTrue(p.fresh.all { it.isNominal && it.iso == sun.iso && it.exposureNs == sun.exposureNs })
    }

    @Test fun shortFramesOnlyWhenSomethingIsBurnt() {
        assertTrue(plan(ShotKind.AUTO, sun).fresh.all { it.isNominal })
        val burnt = plan(ShotKind.AUTO, sun.copy(clipped = 0.05f))
        assertEquals(2, burnt.fresh.count { it.ev < 0.5f })
        assertEquals("el total no crece", 7, burnt.frames)
    }

    @Test fun hdrAlwaysBrackets() {
        val p = plan(ShotKind.HDR, room)
        assertTrue(p.fresh.count { it.ev < 0.5f } >= 2)
        assertTrue(p.fromRing >= 3)
    }

    @Test fun liveTakesOneFrameFromTheClipAtMost() {
        // Live saves the lights with a single frame, so that the movement hardly notices
        assertEquals(1, plan(ShotKind.LIVE, sun.copy(clipped = 0.2f)).fresh.size)
        assertTrue(plan(ShotKind.LIVE, sun.copy(clipped = 0.2f)).fresh.none { it.isNominal })
        assertTrue(plan(ShotKind.LIVE, sun).fresh.isEmpty())
    }

    @Test fun ispGainIsNotForgotten() {
        // The camera under-exposes RAW and adds ×4 later: ignoring it is what made photos dark.
        val p = plan(ShotKind.AUTO, room.copy(iso = 100, boost = 4f))
        assertEquals(4f, p.gain, 1e-3f)
    }

    @Test fun darkSceneBecomesNightAndKeepsBrightness() {
        val p = plan(ShotKind.AUTO, street)
        assertEquals(0, p.fromRing)
        val e = p.fresh.first()
        assertEquals("ISO·s × ganancia = lo que pidió la exposición automática", street.need, e.iso * (e.exposureNs / 1e9) * p.gain, street.need * 0.02)
        assertTrue("nunca más de 1/12 s en Auto", e.exposureNs <= 84_000_000)
        assertTrue(p.frames <= 13)
    }

    @Test fun littleLightAlwaysHasOneShorterFrame() {
        // it is compared with the others to find the real black of the sensor, so it has to be at the same gain
        for (k in listOf(ShotKind.AUTO, ShotKind.NIGHT, ShotKind.DETAIL, ShotKind.SUPER, ShotKind.LIVE)) for (s in listOf(room.copy(iso = 1600), street)) {
            val p = plan(k, s)
            val normal = p.fresh.firstOrNull { it.isNominal }
            val short = p.fresh.single { !it.isNominal }
            assertEquals("$k", 0.25f, short.ev, 0.02f)
            assertEquals("$k: misma ganancia", (normal?.iso ?: s.iso).toFloat(), short.iso.toFloat(), 1f)
            assertTrue("$k: ${p.strategy}", "negro" in p.strategy)
        }
        val night = plan(ShotKind.NIGHT, street)
        assertEquals("se suma a los demás, no les quita lugar", 15, night.fresh.count { it.isNominal })
        assertTrue("de día no hace falta", plan(ShotKind.AUTO, sun).fresh.all { it.isNominal })
    }

    @Test fun theFrameForTheBlackLastsWholeWavesOfTheLamps() {
        val wave = 10_000_000L
        for (ms in listOf(20L, 30L, 40L, 80L, 200L)) {
            val e = ShotPlanner.forBlack(1600, ms * 1_000_000, wave, lim)!!
            assertEquals("$ms ms", 0L, e.exposureNs % wave)
            assertTrue("$ms ms: más corto que los demás", e.ev in 0.1f..0.51f)
            assertEquals(1600, e.iso)
        }
        assertEquals("sin lugar para una onda, un cuarto del tiempo", 2_500_000L, ShotPlanner.forBlack(1600, wave, wave, lim)!!.exposureNs)
        assertEquals("sin lámparas, un cuarto del tiempo", 10_000_000L, ShotPlanner.forBlack(1600, 40_000_000, 0, lim)!!.exposureNs)
        assertEquals("si no puede bajar el tiempo, no sirve: otra ganancia tiene otro negro", null, ShotPlanner.forBlack(1600, 60_000, 0, lim))
    }

    @Test fun exposureFollowsTheHand() {
        val steady = plan(ShotKind.NIGHT, street.copy(shake = 0.008f)).fresh.first().exposureNs
        val shaky = plan(ShotKind.NIGHT, street.copy(shake = 0.06f)).fresh.first().exposureNs
        assertTrue("pulso firme → más tiempo", steady > shaky)
        val blur = 0.008f * lim.focalPx * 0.35f * steady / 1e9
        assertTrue("borroneo $blur px", blur <= 1.35)
    }

    @Test fun longExposuresLastWholeWavesOfTheLamps() {
        for (period in listOf(10_000_000L, 8_333_333L)) for (shake in listOf(0.004f, 0.012f, 0.02f, 0.05f)) for (kind in listOf(ShotKind.AUTO, ShotKind.NIGHT)) {
            val s = street.copy(shake = shake, flickerNs = period)
            val p = plan(kind, s)
            val e = p.fresh.first()
            assertEquals("$kind, pulso $shake", 0L, e.exposureNs % period)
            assertTrue("no se acorta más de una onda", plan(kind, s.copy(flickerNs = 0)).fresh.first().exposureNs - e.exposureNs in 0 until period)
            assertEquals("el brillo se compensa", s.need, e.iso * (e.exposureNs / 1e9) * p.gain, s.need * 0.02)
        }
        assertEquals("una exposición más corta que la onda no se toca", 4_000_000L, ShotPlanner.steady(4_000_000L, 10_000_000L))
        assertEquals(10_000_000L, ShotPlanner.flickerOf("AR"))
        assertEquals(8_333_333L, ShotPlanner.flickerOf("us"))
    }

    @Test fun tripodNightUsesLongFramesAtLowIso() {
        val p = plan(ShotKind.NIGHT, street.copy(shake = 0.0008f), seconds = 6)
        assertTrue(p.fresh.first().exposureNs >= 500_000_000)
        assertTrue(p.fresh.first().iso < street.iso / 8)
        assertTrue(p.captureNs <= 7_500_000_000)
    }

    @Test fun nightInDaylightDoesNotOverexpose() {
        val p = plan(ShotKind.NIGHT, sun)
        val e = p.fresh.first()
        assertTrue(e.iso * (e.exposureNs / 1e9) <= sun.need * 1.05)
    }

    @Test fun framesRespectTheMemoryLimit() {
        for (k in ShotKind.entries) for (m in listOf(1, 2, 3, 5)) for (s in listOf(sun, room, street)) {
            val p = plan(k, s.copy(clipped = 0.1f), max = m)
            assertTrue("$k con tope $m pidió ${p.frames}", p.frames in 1..maxOf(m, 1))
            assertTrue("siempre hay un cuadro nominal", p.fromRing > 0 || p.fresh.any { it.isNominal })
        }
    }

    @Test fun superResolutionAndZoom() {
        assertEquals(2, plan(ShotKind.SUPER, sun).scale)
        assertEquals(2, plan(ShotKind.AUTO, sun, zoom = 2f).scale)
        assertEquals(1, plan(ShotKind.AUTO, sun, zoom = 1f).scale)
        assertEquals("Pro no agranda", 1, plan(ShotKind.PRO, sun, zoom = 3f).scale)
    }

    @Test fun proKeepsTheExactExposure() {
        val manual = SceneReading(iso = 800, exposureNs = 500_000_000)
        val p = plan(ShotKind.PRO, manual, ring = 0)
        assertEquals(listOf(Exposure(800, 500_000_000, 1f)), p.fresh)
    }

    @Test fun shorterReducesTimeFirst() {
        val e = ShotPlanner.shorter(800, 20_000_000, -2f, lim)
        assertEquals(5_000_000, e.exposureNs)
        assertEquals(800, e.iso)
        assertEquals(0.25f, e.ev, 0.01f)
        val floor = ShotPlanner.shorter(800, 80_000, -2f, lim)
        assertTrue("sin tiempo para bajar, baja el ISO", floor.iso < 800)
    }

    @Test fun `short frames are asked for first, after the instant of the photo`() {
        val n = Exposure(100, 10_000_000L, 1f)
        val s = Exposure(100, 1_250_000L, 0.125f)
        assertEquals("the ring already has the instant", listOf(s, s, n, n, n), ShotPlanner.order(listOf(n), listOf(n, n, s, s), haveReference = true))
        assertEquals(listOf(n, s, n, n), ShotPlanner.order(emptyList(), listOf(n, n, n, s), haveReference = false))
        assertEquals(listOf(n, n), ShotPlanner.order(emptyList(), listOf(n, n), haveReference = false))
    }

    @Test fun `people make every frame shorter, and there are more of them`() {
        val lim = SensorLimits(50, 6400, 100_000, 4_000_000_000L, 33_333_333, 3400f, true)
        val dark = SceneReading(iso = 3200, exposureNs = 66_000_000, shake = 0.004f)
        val still = ShotPlanner.plan(ShotKind.NIGHT, dark, lim, 0, 16)
        val people = ShotPlanner.plan(ShotKind.NIGHT, dark.copy(faces = 1), lim, 0, 16)
        val selfie = ShotPlanner.plan(ShotKind.AUTO, dark, lim.copy(front = true), 0, 13)
        assertTrue(people.fresh.filter { it.isNominal }.all { it.exposureNs <= 125_000_000 })
        assertTrue(still.fresh[0].exposureNs >= people.fresh[0].exposureNs && people.frames >= still.frames)
        assertTrue(selfie.fresh.all { it.exposureNs <= 50_000_000 })
        // leaning the phone on something does not make people stay still
        val leaning = ShotPlanner.plan(ShotKind.NIGHT, dark.copy(faces = 2, shake = 0.0005f), lim, 0, 16)
        assertTrue(leaning.fresh.all { it.exposureNs <= 125_000_000 })
        assertFalse(leaning.strategy.contains("apoyado"))
    }
}
