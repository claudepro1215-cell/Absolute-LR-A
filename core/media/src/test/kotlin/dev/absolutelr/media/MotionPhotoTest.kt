package dev.absolutelr.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionPhotoTest {

    /** SOI · APP0 JFIF · (fake scan data) · EOI */
    private val jpeg: ByteArray = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(),
        0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10, 'J'.code.toByte(), 'F'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 0x00,
        0x01, 0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
        0xFF.toByte(), 0xDA.toByte(), 0x00, 0x04, 0x11, 0x22,
        0xFF.toByte(), 0xD9.toByte(),
    )

    private val video: ByteArray = byteArrayOf(0, 0, 0, 0x18, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte()) +
        ByteArray(100) { it.toByte() }

    @Test fun composeThenParse_roundTrip() {
        val file = MotionPhoto.compose(jpeg, video, presentationTimestampUs = 1_500_000)
        val parsed = MotionPhoto.parse(file)
        assertNotNull(parsed)
        parsed!!
        assertEquals(video.size, parsed.videoLength)
        assertEquals(file.size - video.size, parsed.videoOffset)
        assertEquals(1_500_000L, parsed.presentationTimestampUs)
        assertArrayEquals(video, file.copyOfRange(parsed.videoOffset, file.size))
    }

    @Test fun videoIsTheLastBytes() {
        val file = MotionPhoto.compose(jpeg, video)
        assertArrayEquals(video, file.copyOfRange(file.size - video.size, file.size))
    }

    @Test fun xmpGoesAfterJfifAndJpegBodyIsIntact() {
        val file = MotionPhoto.compose(jpeg, video)
        // SOI + APP0 untouched
        assertArrayEquals(jpeg.copyOfRange(0, 20), file.copyOfRange(0, 20))
        // next segment is APP1 (XMP)
        assertEquals(0xFF, file[20].toInt() and 0xFF)
        assertEquals(0xE1, file[21].toInt() and 0xFF)
        // the scan + EOI follow the XMP unchanged
        val jpegTail = jpeg.copyOfRange(20, jpeg.size)
        val primaryEnd = file.size - video.size
        assertArrayEquals(jpegTail, file.copyOfRange(primaryEnd - jpegTail.size, primaryEnd))
    }

    @Test fun existingXmpIsReplacedNotDuplicated() {
        val once = MotionPhoto.compose(jpeg, video)
        val primary = once.copyOfRange(0, once.size - video.size)
        val twice = MotionPhoto.compose(primary, video)
        assertEquals(once.size, twice.size)
        val text = String(twice, Charsets.ISO_8859_1)
        assertEquals(1, Regex("Camera:MotionPhoto=").findAll(text).count())
    }

    @Test fun xmpDeclaresRequiredItems() {
        val xmp = MotionPhoto.buildXmp(12345)
        assertTrue(xmp.contains("""Item:Semantic="Primary""""))
        assertTrue(xmp.contains("""Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="12345""""))
        assertTrue(xmp.contains("""Camera:MotionPhotoVersion="1""""))
    }

    @Test fun plainJpegIsNotAMotionPhoto() = assertNull(MotionPhoto.parse(jpeg))

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonJpeg() { MotionPhoto.compose(video, video) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonMp4() { MotionPhoto.compose(jpeg, ByteArray(20)) }

    @Test fun fileNameFollowsSpec() {
        assertTrue(MotionPhoto.FILE_NAME_REGEX.matches(MotionPhoto.fileName("LR_20261220_031500")))
        assertFalse(MotionPhoto.FILE_NAME_REGEX.matches("LR_20261220.jpg"))
    }
}
