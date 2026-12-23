package dev.absolutelr.camera.process

/** Everything the engine needs to know about the sensor for one shot. Read from the capture's own metadata. */
data class SensorInfo(
    val cfa: Int,
    val black: FloatArray,
    val white: Float,
    /** R, G even, G odd, B */
    val wb: FloatArray,
    /** white-balanced camera RGB → linear sRGB, row by row */
    val ccm: FloatArray,
    val lsc: FloatArray? = null,
    val lscW: Int = 0,
    val lscH: Int = 0,
    /** Where [ccm] comes from, for the history. */
    val source: String = "",
    /** The matrix of the phone's own processor, when it is not the one in use: only to compare them (ShotSample). */
    val otherCcm: FloatArray? = null,
) {
    fun pack(): FloatArray = FloatArray(18).also { o ->
        black.copyInto(o, 0, 0, 4); o[4] = white; wb.copyInto(o, 5, 0, 4); ccm.copyInto(o, 9, 0, 9)
    }

    override fun equals(other: Any?) = this === other
    override fun hashCode() = System.identityHashCode(this)
}

/** Mirrors lrf::Params. The defaults are the photo: whatever a shot changes is because of its scene. */
data class EngineParams(
    val scale: Int = 1,
    val rotation: Int = 0,
    val cropW: Int = 0,
    val cropH: Int = 0,
    val mirror: Boolean = false,
    val exposureGain: Float = 1f,
    /** Light of the scene, EV at ISO 100. 99 = unknown. */
    val light: Float = 99f,
    /** Brightness of the viewfinder at the moment of the touch. 0 = unknown. */
    val previewKey: Float = 0f,
    /** Stops asked for by hand. They are already in the exposure and in [previewKey]. */
    val bias: Float = 0f,
    val hdr: Float = 0.6f,
    val denoise: Float = 1f,
    val sharpen: Float = 1f,
    val clarity: Float = 0f,
    val ghost: Float = 1f,
    /** Display P3 instead of sRGB. */
    val wide: Boolean = false,
    val saturation: Float = 0f,
    val contrast: Float = 0f,
    val temperature: Float = 0f,
    /** Least weight of the viewfinder against the engine's own judgement of the light: 1 = the exposure is manual. */
    val trust: Float = 0f,
    val regions: Boolean = true,
    val jpegQuality: Int = 96,
    val chroma444: Boolean = true,
    val ultraHdr: Boolean = true,
    val threads: Int = 0,
    /** Stops at most that a face against the light is lifted. */
    val faceLight: Float = 0f,
) {
    fun pack(): FloatArray = floatArrayOf(
        scale.toFloat(), rotation.toFloat(), cropW.toFloat(), cropH.toFloat(), mirror.f, exposureGain, light, previewKey, bias, hdr,
        denoise, sharpen, clarity, ghost, wide.f, saturation, contrast, temperature, trust, regions.f,
        jpegQuality.toFloat(), chroma444.f, ultraHdr.f, threads.toFloat(), faceLight,
    )

    private val Boolean.f: Float get() = if (this) 1f else 0f
}

/** What the engine measured while developing one shot. Mirrors the order written by fusion_jni.cpp. */
class EngineStats(private val a: FloatArray) {
    val frames get() = a[0].toInt()
    val used get() = a[1].toInt()
    val reference get() = a[2].toInt()
    /** Average number of frames that really contributed to each point. */
    val mergeWeight get() = a[3]
    val ghostPct get() = a[4]
    val noiseBefore get() = a[5]
    val noiseAfter get() = a[6]
    val aeGain get() = a[7]
    val sceneKey get() = a[8]
    val finalKey get() = a[9]
    val clippedPct get() = a[10]
    val highlightStops get() = a[11]
    val skyPct get() = a[12]
    val foliagePct get() = a[13]
    val skinPct get() = a[14]
    val detailPct get() = a[15]
    val motionPx get() = a[16]
    val hdrStops get() = a[17]
    val msAlign get() = a[18].toInt()
    val msGuide get() = a[19].toInt()
    val msAnalyse get() = a[20].toInt()
    val msTiles get() = a[21].toInt()
    val msTotal get() = a[22].toInt()
    val width get() = a[23].toInt()
    val height get() = a[24].toInt()
    val peakMb get() = a[25]
    /** Sensor noise measured on the burst ÷ noise the camera declares. The engine works with the measured one if they disagree. */
    val noiseCheck get() = a[26]
    /** Bands of flickering lamps that were removed, in % (0 = there were none). */
    val flickerPct get() = a[27]
    /** Hot or dead pixels of the sensor that were repaired. */
    val defects get() = a[28].toInt()
    /** Correction of the black level that the camera declares, measured on the burst, in units of the sensor (0 = as declared or not measured). */
    val blackFix get() = a[29]
    /** Frames' worth left out for being blurred: a shake, the lens still moving. */
    val soft get() = a[30]
    /** Light added to faces that were darker than they should, stops. */
    val faceStops get() = a[31]

    companion object { const val SIZE = 32 }
}
