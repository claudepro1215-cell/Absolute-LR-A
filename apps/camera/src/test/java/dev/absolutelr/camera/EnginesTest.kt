package dev.absolutelr.camera

import dev.absolutelr.camera.capture.SceneReading
import dev.absolutelr.camera.capture.SensorLimits
import dev.absolutelr.camera.capture.ShotKind
import dev.absolutelr.camera.capture.ShotPlanner
import dev.absolutelr.camera.capture.StreamPlan
import dev.absolutelr.camera.phone.PhonePhoto
import dev.absolutelr.camera.process.PhoneFrame
import dev.absolutelr.camera.store.CameraSettings
import dev.absolutelr.camera.store.Look
import dev.absolutelr.camera.store.PhotoEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnginesTest {
    private val lim = SensorLimits(isoMin = 50, isoMax = 12800, exposureMinNs = 20_000, exposureMaxNs = 16_000_000_000, frameNs = 33_333_333, focalPx = 2900f, stabilized = true)
    private fun plan(kind: ShotKind, s: SceneReading, best: Boolean, seconds: Int = 6) = ShotPlanner.plan(kind, s, lim, 6, 16, true, seconds, 1f, best)

    @Test fun theOldNameStillWorks() {
        assertEquals(PhotoEngine.ORIGINAL, PhotoEngine.of("PHONE"))
        assertEquals(PhotoEngine.FUSION, PhotoEngine.of("FUSION"))
        assertNull(PhotoEngine.of("otro"))
        assertNull(PhotoEngine.of(null))
    }

    @Test fun onlyTheFreeEngineListensToTheSliders() {
        val s = CameraSettings(look = Look.VIVID, sharpen = 2f, denoise = 0f, saturation = 1f, temperature = 0.5f, regions = false)
        assertEquals(s, PhotoEngine.LR.settle(s))
        assertEquals(s, PhotoEngine.ORIGINAL.settle(s))
        val r = PhotoEngine.REALIST.settle(s)
        assertEquals(Look.REAL, r.look)
        assertTrue(r.sharpen < 1f && r.saturation == 0f && r.temperature == 0f && r.clarity == 0f && !r.regions)
        for (e in listOf(PhotoEngine.MAX, PhotoEngine.FUSION)) assertEquals(PhotoEngine.FUSION.settle(CameraSettings()).look, e.settle(s).look)
        assertTrue(PhotoEngine.MAX.settle(CameraSettings(nightMaxSeconds = 2)).nightMaxSeconds >= 6)
        assertEquals("lo que no es procesamiento se respeta", 88, PhotoEngine.REALIST.settle(s.copy(jpegQuality = 88)).jpegQuality)
    }

    @Test fun realisticIsNotOfferedAsATaste() = assertFalse(Look.REAL in Look.choices)

    @Test fun maximumTakesMoreFrames() {
        val room = SceneReading(iso = 400, exposureNs = 20_000_000)
        assertEquals(16, plan(ShotKind.AUTO, room, true).frames)
        assertTrue(plan(ShotKind.AUTO, room, false).frames < 16)
        assertTrue(plan(ShotKind.LIVE, room, true).frames > plan(ShotKind.LIVE, room, false).frames)
    }

    @Test fun maximumInTheDarkTakesItsTimeButNotWithPeople() {
        val street = SceneReading(iso = 6400, exposureNs = 33_000_000, shake = 0.004f)
        val usual = plan(ShotKind.AUTO, street, false)
        val best = plan(ShotKind.AUTO, street, true)
        assertTrue("junta más luz: ${usual.captureNs} → ${best.captureNs}", best.captureNs > 2 * usual.captureNs)
        assertTrue(best.fresh.filter { it.isNominal }.all { it.exposureNs <= 500_000_000 })
        assertTrue("con personas, cortos", plan(ShotKind.AUTO, street.copy(faces = 1), true).fresh.all { it.exposureNs <= 125_000_000 })
    }

    @Test fun highlightsAreStillProtected() {
        val p = plan(ShotKind.AUTO, SceneReading(iso = 50, exposureNs = 800_000, clipped = 0.05f), true)
        assertEquals(2, p.fresh.count { it.ev < 0.5f })
    }

    @Test fun bothEnginesNeedRawAndJpegTogether() {
        assertTrue(StreamPlan.entries.filter { it.name.startsWith("BOTH") }.let { l -> l.size == 4 && l.all { it.raw && it.jpeg } })
        assertTrue(StreamPlan.entries.filter { !it.raw }.all { it.jpeg })
    }

    @Test fun theZoomOfAnotherAppIsRead() {
        assertEquals(1f, PhonePhoto.zoom(null, null, 24), 1e-4f)
        assertEquals("24 y 25 mm son el mismo lente", 1f, PhonePhoto.zoom(1f, 25, 24), 1e-4f)
        assertEquals(2f, PhonePhoto.zoom(null, 48, 24), 1e-4f)
        assertEquals(2f, PhonePhoto.zoom(2f, 24, 24), 1e-4f)
        assertEquals("no se multiplican", 2f, PhonePhoto.zoom(2f, 48, 24), 1e-4f)
        assertTrue(PhonePhoto.sameLens(5.43f, 5.4f))
        assertFalse("el ultra gran angular no", PhonePhoto.sameLens(2.2f, 5.43f))
        assertFalse(PhonePhoto.sameLens(5.43f, null))
    }

    @Test fun aLivePhotoIsRecognised() {
        assertTrue(PhonePhoto.isLive("xx GCamera:MotionPhoto=\"1\" yy".toByteArray()))
        assertTrue(PhonePhoto.isLive("GCamera:MicroVideo=\"1\"".toByteArray()))
        assertFalse(PhonePhoto.isLive("GCamera:MotionPhoto=\"0\"".toByteArray()))
    }

    @Test fun thePhonesPhotoIsReadNoSmallerThanOurs() {
        assertEquals(1, PhoneFrame.sample(4080, 3060, 4080, 3060))
        assertEquals(4, PhoneFrame.sample(16320, 12240, 4080, 3060))
        assertEquals(2, PhoneFrame.sample(8160, 6120, 4080, 3060))
        assertEquals("más chica: entera", 1, PhoneFrame.sample(2000, 1500, 4080, 3060))
        assertEquals("los redondeos no obligan a leerla entera", 2, PhoneFrame.sample(8000, 6000, 4060, 3045))
    }

    @Test fun framingsWithOtherProportionsAreCutAroundTheMiddle() {
        assertEquals(4080 to 2295, PhoneFrame.fit(4080, 3060, 1920, 1080))
        assertEquals(3060 to 3060, PhoneFrame.fit(4080, 3060, 1000, 1000))
        assertEquals(4080 to 3060, PhoneFrame.fit(4080, 3060, 2040, 1530))
        assertEquals(2295 to 3060, PhoneFrame.fit(3060, 3060, 3, 4))
    }
}
