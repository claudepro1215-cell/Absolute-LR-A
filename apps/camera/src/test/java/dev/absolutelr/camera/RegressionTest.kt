package dev.absolutelr.camera

import dev.absolutelr.camera.compare.ImageMetrics
import dev.absolutelr.camera.engine.EngineTuning
import dev.absolutelr.camera.engine.RawKind
import dev.absolutelr.camera.gallery.MediaNaming
import dev.absolutelr.media.MotionPhoto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** Live Photos: what the camera writes must stay a valid, recognisable Motion Photo. */
class LiveRegressionTest {
    private fun fakeJpeg(): ByteArray = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 16) +
        "JFIF".toByteArray() + ByteArray(10) + byteArrayOf(0xFF.toByte(), 0xD9.toByte())

    private fun fakeMp4(size: Int): ByteArray = ByteArray(size).also {
        // ftyp box: size, "ftyp", brand
        it[3] = 24; "ftypisom".toByteArray().copyInto(it, 4)
    }

    @Test fun liveFileNameIsRecognised() {
        // CameraController saves DISPLAY_NAME = fileName(base) without ".jpg"; MediaStore adds the extension back
        val name = MotionPhoto.fileName("LR_20261220_150405_123").removeSuffix(".jpg") + ".jpg"
        assertTrue(MediaNaming.isMotionPhoto(name))
        assertFalse(MediaNaming.isMotionPhoto("LR_20261220_150405_123.jpg"))
        assertFalse(MediaNaming.isMotionPhoto("LR_20261220_150405_123_FUSION.jpg"))
    }

    @Test fun motionPhotoRoundTripKeepsPhotoFirstAndVideoAtTheEnd() {
        val jpeg = fakeJpeg()
        val mp4 = fakeMp4(4096)
        val file = MotionPhoto.compose(jpeg, mp4, presentationTimestampUs = 1_500_000)
        // starts as a JPEG (what WhatsApp and galleries read), video appended at the end
        assertEquals(0xFF.toByte(), file[0]); assertEquals(0xD8.toByte(), file[1])
        val parsed = MotionPhoto.parse(file)
        assertNotNull(parsed)
        assertEquals(mp4.size, parsed!!.videoLength)
        assertEquals(file.size - mp4.size, parsed.videoOffset)
        assertEquals(1_500_000L, parsed.presentationTimestampUs)
        assertTrue(file.copyOfRange(parsed.videoOffset, file.size).contentEquals(mp4))
    }

    @Test fun engineBadges() {
        assertEquals("FUSION", MediaNaming.engineBadge("LR_20261220_150405_123_FUSION.jpg", "image/jpeg"))
        assertEquals("NOCHE", MediaNaming.engineBadge("LR_20261220_150405_123_NIGHT.jpg", "image/jpeg"))
        assertEquals("DETALLE", MediaNaming.engineBadge("LR_20261220_150405_123_DETAIL.jpg", "image/jpeg"))
        assertEquals("RAW", MediaNaming.engineBadge("LR_20261220_150405_123_RAW.dng", "image/x-adobe-dng"))
        assertEquals(null, MediaNaming.engineBadge("LR_20261220_150405_123.jpg", "image/jpeg"))
    }
}

class EngineTuningTest {
    private val day = 100.0 * 10_000_000   // ISO 100 · 1/100 s
    private val night = 3200.0 * 66_000_000 // ISO 3200 · 1/15 s

    @Test fun nightGathersMoreLightThanAuto() {
        val n = EngineTuning.of(RawKind.NIGHT, night)
        val a = EngineTuning.of(RawKind.AUTO, night)
        assertTrue(n.frames > a.frames)
        assertTrue(n.maxExposureNs > a.maxExposureNs)
        assertTrue(n.preferLongExposure)
        assertTrue(n.denoise > a.denoise)
    }

    @Test fun hdrProtectsHighlightsMost() {
        val h = EngineTuning.of(RawKind.HDR, day)
        RawKind.entries.forEach { assertTrue(h.evBias <= EngineTuning.of(it, day).evBias) }
        assertTrue(h.hdr >= EngineTuning.of(RawKind.AUTO, day).hdr)
    }

    @Test fun detailFavoursSharpnessAndShortExposures() {
        val d = EngineTuning.of(RawKind.DETAIL, day)
        RawKind.entries.forEach {
            val t = EngineTuning.of(it, day)
            assertTrue(d.sharpen >= t.sharpen)
            assertTrue(d.maxExposureNs <= t.maxExposureNs)
        }
    }
}

class ImageMetricsTest {
    private fun grey(w: Int, h: Int, v: Int, sigma: Double, seed: Long = 1): IntArray {
        val r = Random(seed)
        return IntArray(w * h) {
            val g = (v + r.nextGaussian() * sigma).toInt().coerceIn(0, 255)
            (0xFF shl 24) or (g shl 16) or (g shl 8) or g
        }
    }

    @Test fun noiseOfFlatGreyIsMeasured() {
        val m = ImageMetrics.compute(grey(256, 256, 120, 5.0), 256, 256)
        assertEquals(5.0, m.noise.toDouble(), 1.2)
        assertTrue(m.colorfulness < 1f)
        assertTrue(m.chroma < 0.5f)
    }

    @Test fun saturatedImageIsMoreColourful() {
        val w = 128; val h = 128
        val img = IntArray(w * h) { i -> if ((i / 16) % 2 == 0) 0xFFE03020.toInt() else 0xFF2060E0.toInt() }
        val m = ImageMetrics.compute(img, w, h)
        val g = ImageMetrics.compute(grey(w, h, 128, 0.0), w, h)
        assertTrue(m.colorfulness > g.colorfulness + 50)
        assertTrue(m.chroma > g.chroma + 10)
    }

    @Test fun clippingAndCrushedShadowsAreCounted() {
        val w = 100; val h = 100
        val img = IntArray(w * h) { i -> if (i < 2500) 0xFFFFFFFF.toInt() else if (i < 5000) 0xFF000000.toInt() else 0xFF808080.toInt() }
        val m = ImageMetrics.compute(img, w, h)
        assertEquals(25f, m.clippedHighlightsPct, 0.01f)
        assertEquals(25f, m.crushedShadowsPct, 0.01f)
    }

    @Test fun sharperImageHasMoreDetail() {
        val w = 128; val h = 128
        val sharp = IntArray(w * h) { i -> if (((i % w) / 4 + (i / w) / 4) % 2 == 0) 0xFF303030.toInt() else 0xFFD0D0D0.toInt() }
        val soft = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            val v = (128 + 50 * Math.sin(x / 6.0) * Math.cos(y / 6.0)).toInt()
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        assertTrue(ImageMetrics.compute(sharp, w, h).detail > ImageMetrics.compute(soft, w, h).detail * 2)
    }
}
