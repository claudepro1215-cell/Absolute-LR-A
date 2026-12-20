package dev.absolutelr.media

/** Width × height in pixels. */
data class Dim(val w: Int, val h: Int) {
    val pixels: Long get() = w.toLong() * h
    val megapixels: Float get() = pixels / 1_000_000f
    override fun toString() = "${w}×$h"
}

/** What the camera HAL tells an app about full-resolution capture (Camera2 terms). */
data class SensorModes(
    val pixelArray: Dim?,
    val pixelArrayMaxRes: Dim?,
    val defaultJpeg: Dim?,
    val maxResJpeg: Dim?,
    val maxResYuv: Dim?,
    val maxResRaw: Dim?,
    val hasUltraHighResCapability: Boolean,
    val acceptsPixelModeRequest: Boolean,
    val hasRemosaicReprocessing: Boolean,
)

enum class UltraResPath {
    /** Full resolution already appears in the normal stream map. */
    DEFAULT_MAP_FULL_RES,

    /** Processed JPEG/YUV at full resolution with SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION. Best case. */
    PIXEL_MODE_PROCESSED,

    /** Only RAW at full resolution: LR must run its own demosaic/denoise (heavy but possible). */
    PIXEL_MODE_RAW_ONLY,

    /** Full-res RAW can be reprocessed (remosaic) by the HAL. */
    REMOSAIC_REPROCESS,

    /** Third-party apps only get the binned image. Full res stays with Xiaomi's app/vendor tags. */
    BINNED_ONLY,

    UNKNOWN,
}

data class UltraResVerdict(val path: UltraResPath, val megapixels: Float, val explanation: String)

/**
 * Decides how (and whether) an independent app can reach the sensor's full resolution,
 * from the facts Camera Probe collects. Pure, so the decision is unit-tested.
 */
object UltraResolution {
    /** A size counts as "full resolution" when it covers ≥ 90 % of the full pixel array. */
    private const val FULL_RES_FRACTION = 0.90

    fun evaluate(m: SensorModes): UltraResVerdict {
        val full = m.pixelArrayMaxRes ?: m.pixelArray
            ?: return UltraResVerdict(UltraResPath.UNKNOWN, 0f, "El HAL no informa la matriz de píxeles")

        fun isFull(d: Dim?) = d != null && d.pixels >= full.pixels * FULL_RES_FRACTION

        if (isFull(m.defaultJpeg)) {
            return UltraResVerdict(
                UltraResPath.DEFAULT_MAP_FULL_RES, m.defaultJpeg!!.megapixels,
                "La resolución completa está en el modo normal: captura directa",
            )
        }
        val pixelModeUsable = m.hasUltraHighResCapability || m.acceptsPixelModeRequest
        val processed = listOfNotNull(m.maxResJpeg, m.maxResYuv).filter(::isFull).maxByOrNull { it.pixels }
        if (pixelModeUsable && processed != null) {
            return UltraResVerdict(
                UltraResPath.PIXEL_MODE_PROCESSED, processed.megapixels,
                "JPEG/YUV a resolución completa con SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION",
            )
        }
        if (pixelModeUsable && isFull(m.maxResRaw)) {
            return if (m.hasRemosaicReprocessing) {
                UltraResVerdict(
                    UltraResPath.REMOSAIC_REPROCESS, m.maxResRaw!!.megapixels,
                    "RAW completo + reprocesado remosaic del HAL",
                )
            } else {
                UltraResVerdict(
                    UltraResPath.PIXEL_MODE_RAW_ONLY, m.maxResRaw!!.megapixels,
                    "Solo RAW a resolución completa: LR procesa el revelado",
                )
            }
        }
        val binned = m.defaultJpeg
            ?: return UltraResVerdict(UltraResPath.UNKNOWN, 0f, "Sin tamaños JPEG publicados")
        return UltraResVerdict(
            UltraResPath.BINNED_ONLY, binned.megapixels,
            "Las apps independientes solo reciben la imagen agrupada (binning)",
        )
    }
}
