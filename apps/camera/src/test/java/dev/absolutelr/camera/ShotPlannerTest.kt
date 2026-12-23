package dev.absolutelr.camera

import dev.absolutelr.camera.capture.Exposure
import dev.absolutelr.camera.capture.SceneReading
import dev.absolutelr.camera.capture.SensorLimits
import dev.absolutelr.camera.capture.ShotKind
import dev.absolutelr.camera.capture.ShotPlanner
import dev.absolutelr.camera.capture.Situation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShotPlannerTest {
    private val lim = SensorLimits(isoMin = 50, isoMax = 12800, exposureMinNs = 20_000, exposureMaxNs = 16_000_000_000, frameNs = 33_333_333, focalPx = 2900f, stabilized = true)
    private val sun = SceneReading(iso = 50, exposureNs = 800_000)
    private val room = SceneReading(iso = 400, exposureNs = 20_000_000)
    private val street = SceneReading(iso = 6400, exposureNs = 33_000_000, shake = 0.02f)

    private fun plan(kind: ShotKind, s: SceneReading, ring: Int = 6, max: Int = 16, zoom: Float = 1f, dense: Boolean = false) = ShotPlanner.plan(kind, s, lim, ring, max, zoom, dense)
    private fun auto(s: SceneReading, ring: Int = 6, max: Int = 16) = plan(ShotKind.AUTO, s, ring, max)

    @Test fun daylightUsesTheInstantOfTheTouch() {
        val p = auto(sun)
        assertEquals("los que valen la pena, y todos de antes del toque", 5, p.fromRing)
        assertTrue(p.fresh.isEmpty())
        assertEquals(1f, p.gain, 1e-4f)
        assertEquals(Situation.DAY, p.situation)
    }

    @Test fun withoutRingTheSameFramesAreCaptured() {
        val p = auto(sun, ring = 0)
        assertEquals(0, p.fromRing)
        assertEquals(5, p.fresh.size)
        assertTrue(p.fresh.all { it.isNominal && it.iso == sun.iso && it.exposureNs == sun.exposureNs })
    }

    @Test fun lessLightMoreFrames() {
        val all = listOf(sun, room, room.copy(iso = 800), street).map { auto(it) }
        val lit = listOf(sun, room, room.copy(iso = 800), street).zip(all) { s, p -> p.fromRing * s.exposureNs + p.captureNs }
        assertEquals("el tiempo de luz nunca baja: $lit", lit.sorted(), lit)
        assertTrue("${all.map { it.frames }}", all.first().frames < all[1].frames && all.last().frames >= 14)
    }

    @Test fun shortFramesOnlyWhenSomethingIsBurnt() {
        assertTrue(auto(sun).fresh.all { it.isNominal })
        val burnt = auto(sun.copy(clipped = 0.05f))
        assertEquals(2, burnt.fresh.count { it.ev < 0.5f })
        assertTrue("contra la luz las sombras se levantan: más cuadros normales, no menos", burnt.frames - 2 > auto(sun).frames)
        assertEquals("un reflejo: uno alcanza", 1, auto(sun.copy(clipped = 0.004f)).fresh.count { it.ev < 0.5f })
    }

    @Test fun liveTakesOneFrameFromTheClipAtMost() {
        // Live saves the lights with a single frame, so that the movement hardly notices
        assertEquals(1, plan(ShotKind.LIVE, sun.copy(clipped = 0.2f)).fresh.size)
        assertTrue(plan(ShotKind.LIVE, sun.copy(clipped = 0.2f)).fresh.none { it.isNominal })
        assertTrue(plan(ShotKind.LIVE, sun).fresh.isEmpty())
        assertTrue("de noche tampoco corta el video con exposiciones largas", plan(ShotKind.LIVE, street).fresh.all { it.exposureNs <= street.exposureNs })
    }

    @Test fun ispGainIsNotForgotten() {
        // The camera under-exposes RAW and adds ×4 later: ignoring it is what made photos dark.
        assertEquals(4f, auto(room.copy(iso = 100, boost = 4f)).gain, 1e-3f)
    }

    @Test fun darkSceneBecomesNightAndKeepsBrightness() {
        val p = auto(street)
        assertEquals(0, p.fromRing)
        val e = p.fresh.first()
        assertEquals("ISO·s × ganancia = lo que pidió la exposición automática", street.need, e.iso * (e.exposureNs / 1e9) * p.gain, street.need * 0.02)
        assertEquals(Situation.NIGHT, p.situation)
        assertTrue("junta mucha más luz que los cuadros del visor", p.captureNs > 16 * street.exposureNs)
    }

    @Test fun theDarkerTheMoreTime() {
        val times = listOf(20.0, 42.5, 120.0, 400.0).map { need -> auto(SceneReading(iso = (need / 0.0666).toInt(), exposureNs = 66_600_000, shake = 0.005f)).captureNs / 1e9 }
        assertEquals("$times", times.sorted(), times)
        assertTrue("$times", times.first() < 1.2 && times.last() in 2.2..4.2)
    }

    @Test fun littleLightAlwaysHasOneShorterFrame() {
        // it is compared with the others to find the real black of the sensor, so it has to be at the same gain
        for (k in listOf(ShotKind.AUTO, ShotKind.LIVE)) for (s in listOf(room.copy(iso = 1600), street)) {
            val p = plan(k, s)
            val normal = p.fresh.firstOrNull { it.isNominal }
            val short = p.fresh.single { !it.isNominal }
            assertEquals("$k", 0.25f, short.ev, 0.02f)
            assertEquals("$k: misma ganancia", (normal?.iso ?: s.iso).toFloat(), short.iso.toFloat(), 1f)
            assertTrue("$k: ${p.strategy}", "negro" in p.strategy)
        }
        assertTrue("de día no hace falta", auto(sun).fresh.all { it.isNominal })
    }

    // ------------------------------------------------------------------ movement

    @Test fun whatMovesShortensTheExposure() {
        val indoor = SceneReading(iso = 400, exposureNs = 30_000_000, motion = 900f)   // somebody walking by, a few metres away
        val p = auto(indoor)
        val e = p.fresh.first()
        assertTrue("1/33 s dejaría 27 px de estela: ${e.exposureNs / 1e6} ms", e.exposureNs < 8_000_000)
        assertEquals("el brillo es el mismo", indoor.need, e.iso * (e.exposureNs / 1e9) * p.gain, indoor.need * 0.03)
        assertTrue("menos cuadros: ${p.frames}", p.frames <= 6)
        assertTrue(p.strategy, "se mueve" in p.strategy)
        assertEquals("si está quieto, los del toque", 6, auto(indoor.copy(motion = 0f)).fromRing)
        assertEquals("poca cosa: no vale la pena", 6, auto(indoor.copy(motion = 40f)).fromRing)
    }

    @Test fun underLampsItNeverGoesBelowOneWave() {
        val e = auto(SceneReading(iso = 400, exposureNs = 30_000_000, motion = 900f, flickerNs = 10_000_000)).fresh.first()
        assertEquals(10_000_000L, e.exposureNs)
    }

    @Test fun gainHasALimit() {
        val dim = SceneReading(iso = 3200, exposureNs = 4_000_000, motion = 3000f)
        assertTrue(auto(dim).fresh.all { it.iso <= 6400 })
        val p = auto(SceneReading(iso = 1000, exposureNs = 12_000_000, motion = 3000f))
        assertTrue("${p.fresh.map { it.iso }}", p.fresh.all { it.iso <= 6400 })
    }

    @Test fun inTheDarkMovementAlsoDecides() {
        val calm = auto(street.copy(shake = 0.004f, motion = 0f))
        val cars = auto(street.copy(shake = 0.004f, motion = 200f))
        val limit = 4.0 / 200 * 1e9
        assertTrue("${cars.fresh.first().exposureNs}", cars.fresh.first().exposureNs <= limit * 1.01)
        assertTrue(calm.fresh.first().exposureNs > 5 * cars.fresh.first().exposureNs)
        assertTrue("y termina antes", cars.captureNs < calm.captureNs)
        assertTrue(cars.strategy, "se mueve" in cars.strategy)
    }

    @Test fun aVeryShakyHandInLittleLight() {
        val bus = SceneReading(iso = 200, exposureNs = 30_000_000, shake = 0.35f)
        assertTrue(auto(bus).fresh.first().exposureNs < 12_000_000)
        assertTrue(auto(bus).strategy, "mano" in auto(bus).strategy)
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
        val steady = auto(street.copy(shake = 0.008f)).fresh.first().exposureNs
        val shaky = auto(street.copy(shake = 0.06f)).fresh.first().exposureNs
        assertTrue("pulso firme → más tiempo", steady > shaky)
        val blur = 0.008f * lim.focalPx * 0.35f * steady / 1e9
        assertTrue("borroneo $blur px", blur <= 1.35)
    }

    @Test fun longExposuresLastWholeWavesOfTheLamps() {
        for (period in listOf(10_000_000L, 8_333_333L)) for (shake in listOf(0.004f, 0.012f, 0.02f, 0.05f)) {
            val s = street.copy(shake = shake, flickerNs = period)
            val p = auto(s)
            val e = p.fresh.first()
            assertEquals("pulso $shake", 0L, e.exposureNs % period)
            assertTrue("no se acorta más de una onda", auto(s.copy(flickerNs = 0)).fresh.first().exposureNs - e.exposureNs in 0 until period)
            assertEquals("el brillo se compensa", s.need, e.iso * (e.exposureNs / 1e9) * p.gain, s.need * 0.02)
        }
        assertEquals("una exposición más corta que la onda no se toca", 4_000_000L, ShotPlanner.steady(4_000_000L, 10_000_000L))
        assertEquals(10_000_000L, ShotPlanner.flickerOf("AR"))
        assertEquals(8_333_333L, ShotPlanner.flickerOf("us"))
    }

    @Test fun leaningOnSomethingItTakesItsTime() {
        val p = auto(street.copy(shake = 0.0008f, motion = 0f))
        assertEquals(Situation.STILL, p.situation)
        assertTrue(p.fresh.first().exposureNs >= 500_000_000)
        assertTrue(p.fresh.first().iso < street.iso / 8)
        assertTrue("${p.captureNs / 1e9} s", p.captureNs in 3_000_000_000..9_000_000_000)
    }

    @Test fun aDimRoomIsNeverOverexposed() {
        for (need in listOf(15.0, 30.0, 60.0)) {
            val s = SceneReading(iso = (need / 0.04).toInt(), exposureNs = 40_000_000, shake = 0.0008f)
            val e = auto(s).fresh.first()
            assertTrue(e.iso * (e.exposureNs / 1e9) <= s.need * 1.05)
        }
    }

    @Test fun framesRespectTheMemoryLimit() {
        for (k in ShotKind.entries) for (m in listOf(1, 2, 3, 5)) for (s in listOf(sun, room, room.copy(motion = 900f), street, street.copy(motion = 300f))) {
            val p = plan(k, s.copy(clipped = 0.1f), max = m)
            assertTrue("$k con tope $m pidió ${p.frames}", p.frames in 1..maxOf(m, 1))
            assertTrue("siempre hay un cuadro nominal", p.fromRing > 0 || p.fresh.any { it.isNominal })
        }
    }

    @Test fun superResolutionAndZoom() {
        assertEquals(2, plan(ShotKind.AUTO, sun, zoom = 2f).scale)
        assertTrue("agrandar pide cuadros", plan(ShotKind.AUTO, sun, zoom = 2f).frames >= 11)
        assertEquals(1, plan(ShotKind.AUTO, sun).scale)
        assertEquals("los píxeles de más los decide el revelado, con pruebas", 1, plan(ShotKind.AUTO, sun, dense = true).scale)
        assertTrue(plan(ShotKind.AUTO, sun, dense = true).frames >= 8)
        assertEquals("Pro no agranda", 1, plan(ShotKind.PRO, sun, zoom = 3f).scale)
    }

    @Test fun lightInTheUnitsOfPhotographers() {
        assertEquals("sol pleno", 15f, ShotPlanner.ev100(100.0 / 128 / 0.64 / 16 * 0.1056, 1.8f), 1.5f)
        assertEquals("ISO 100, 1 s, f/1", 0f, ShotPlanner.ev100(100.0, 1f), 1e-3f)
        assertTrue(ShotPlanner.ev100(street.need, 1.7f) < 1.5f)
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

    @Test fun `people make every frame shorter, unless they were seen to be still`() {
        val lim = SensorLimits(50, 6400, 100_000, 4_000_000_000L, 33_333_333, 3400f, true)
        val dark = SceneReading(iso = 3200, exposureNs = 66_000_000, shake = 0.004f)
        fun of(s: SceneReading, l: SensorLimits = lim) = ShotPlanner.plan(ShotKind.AUTO, s, l, 0, 16).fresh.filter { it.isNominal }.maxOf { it.exposureNs }
        assertTrue(of(dark.copy(faces = 1)) <= 50_000_000)
        assertTrue("posando", of(dark.copy(faces = 1, motion = 0f)) in 50_000_001..125_000_000)
        assertTrue("moviéndose", of(dark.copy(faces = 1, motion = 150f)) <= 33_000_000)
        assertTrue(of(dark) > 125_000_000)
        assertTrue("selfie", of(dark, lim.copy(front = true)) <= 50_000_000)
        // leaning the phone on something does not make people stay still
        val leaning = ShotPlanner.plan(ShotKind.AUTO, dark.copy(faces = 2, shake = 0.0005f), lim, 0, 16)
        assertTrue(leaning.fresh.all { it.exposureNs <= 125_000_000 })
        assertFalse(leaning.strategy.contains("apoyado"))
    }
}
