package dev.absolutelr.media

import org.junit.Assert.assertEquals
import org.junit.Test

class UltraResolutionTest {
    // ISOCELL HP1: 16320 × 12240 full array, 4080 × 3060 after 4×4 binning
    private val full = Dim(16320, 12240)
    private val binned = Dim(4080, 3060)

    private fun modes(
        defaultJpeg: Dim? = binned,
        maxJpeg: Dim? = null,
        maxYuv: Dim? = null,
        maxRaw: Dim? = null,
        uhrCap: Boolean = false,
        pixelModeKey: Boolean = false,
        remosaic: Boolean = false,
    ) = SensorModes(binned, full, defaultJpeg, maxJpeg, maxYuv, maxRaw, uhrCap, pixelModeKey, remosaic)

    @Test fun processedFullRes() {
        val v = UltraResolution.evaluate(modes(maxJpeg = full, uhrCap = true))
        assertEquals(UltraResPath.PIXEL_MODE_PROCESSED, v.path)
        assertEquals(199.8f, v.megapixels, 0.1f)
    }

    @Test fun pixelModeKeyWithoutCapabilityStillCounts() =
        assertEquals(UltraResPath.PIXEL_MODE_PROCESSED, UltraResolution.evaluate(modes(maxYuv = full, pixelModeKey = true)).path)

    @Test fun rawOnly() = assertEquals(UltraResPath.PIXEL_MODE_RAW_ONLY, UltraResolution.evaluate(modes(maxRaw = full, uhrCap = true)).path)

    @Test fun remosaic() =
        assertEquals(UltraResPath.REMOSAIC_REPROCESS, UltraResolution.evaluate(modes(maxRaw = full, uhrCap = true, remosaic = true)).path)

    @Test fun fullResInDefaultMap() =
        assertEquals(UltraResPath.DEFAULT_MAP_FULL_RES, UltraResolution.evaluate(modes(defaultJpeg = full)).path)

    @Test fun maxResMapWithoutPixelModeIsNotUsable() =
        assertEquals(UltraResPath.BINNED_ONLY, UltraResolution.evaluate(modes(maxJpeg = full)).path)

    @Test fun binnedOnly() {
        val v = UltraResolution.evaluate(modes())
        assertEquals(UltraResPath.BINNED_ONLY, v.path)
        assertEquals(12.5f, v.megapixels, 0.1f)
    }

    @Test fun fiftyMegapixelIsNotFullRes() =
        assertEquals(UltraResPath.BINNED_ONLY, UltraResolution.evaluate(modes(maxJpeg = Dim(8160, 6120), uhrCap = true)).path)

    @Test fun unknownWithoutArray() =
        assertEquals(UltraResPath.UNKNOWN, UltraResolution.evaluate(SensorModes(null, null, null, null, null, null, false, false, false)).path)
}
