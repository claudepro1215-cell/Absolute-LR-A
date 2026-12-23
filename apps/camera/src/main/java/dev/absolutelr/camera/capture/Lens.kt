package dev.absolutelr.camera.capture

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.media.MediaCodec
import android.util.Log
import android.util.Range
import android.util.Size
import android.util.SizeF
import android.view.SurfaceHolder
import dev.absolutelr.camera.process.SensorInfo
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** One RAW output of a camera. */
data class RawStream(val format: Int, val size: Size, val bits: Int, val frameNs: Long, val stallNs: Long) {
    val megapixels: Float get() = size.width * size.height / 1e6f
    val bytes: Long get() = size.width.toLong() * size.height * (if (bits == 10) 5 else 8) / 4
    val label: String get() = if (format == ImageFormat.RAW10) "RAW10" else "RAW16"
}

/** Everything this app needs to know about a camera. Read from the system, never assumed. */
class Lens(
    val id: String,
    val facing: Int,
    val orientation: Int,
    val level: Int,
    val capabilities: Set<Int>,
    val activeArray: Rect,
    val pixelArray: Size,
    val physicalSize: SizeF?,
    val focalMm: Float?,
    val aperture: Float?,
    val zoom: ClosedFloatingPointRange<Float>,
    val minFocusDiopters: Float,
    val afModes: Set<Int>,
    val afRegions: Int,
    val aeRegions: Int,
    val fpsRanges: List<Range<Int>>,
    val fpsIsSessionKey: Boolean,
    val evRange: IntRange,
    val evStep: Float,
    val isoRange: IntRange,
    val exposureRange: LongRange,
    val stabilized: Boolean,
    val flash: Boolean,
    val faceMode: Int,
    val shadingMap: Boolean,
    val realtimeClock: Boolean,
    val viewfinder: Size,
    val liveSize: Size?,
    val jpegSize: Size?,
    val raws: List<RawStream>,
    val cfa: Int,
    val black: FloatArray,
    val white: Int,
    val forwardMatrix: FloatArray?,
    /** How the factory measured the colour of this sensor. Null if the camera does not publish it. */
    val calibration: ColourCalibration?,
    val ultraHighResolution: Boolean,
    val physicalIds: Set<String>,
    /** Scene modes that the phone's own processor accepts (night, HDR…). */
    val sceneModes: Set<Int> = emptySet(),
) {
    val isFront: Boolean get() = facing == CameraMetadata.LENS_FACING_FRONT
    val manualSensor: Boolean get() = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR in capabilities

    /** Focal length in RAW pixels. */
    val focalPx: Float
        get() {
            val f = focalMm ?: return 3000f
            val w = physicalSize?.width?.takeIf { it > 0f } ?: return 3000f
            return f / w * (raws.firstOrNull()?.size?.width ?: activeArray.width())
        }

    /** Equivalent focal length on 35 mm film, by the diagonal. */
    val focal35: Int?
        get() {
            val f = focalMm ?: return null
            val s = physicalSize ?: return null
            val d = hypot(s.width, s.height)
            return if (d > 0f) (f * 43.267f / d).roundToInt() else null
        }

    /** RAW used by the engine: 10-bit packed when it loses nothing (less memory and bandwidth), 16-bit otherwise. */
    fun raw(prefer10: Boolean): RawStream? {
        val ten = raws.firstOrNull { it.bits == 10 }
        val sixteen = raws.firstOrNull { it.bits == 16 }
        return if (prefer10 && ten != null && white <= 1023) ten else sixteen ?: ten?.takeIf { white <= 1023 }
    }

    /** Upright picture (0..1) → sensor (0..1). With zoom ratio, sensor coordinates already refer to the zoomed field. */
    fun toSensor(u: Float, v: Float): Pair<Float, Float> {
        val x = if (isFront) 1f - u else u  // the selfie viewfinder is mirrored
        return when (orientation) { 90 -> v to 1f - x; 270 -> 1f - v to x; 180 -> 1f - x to 1f - v; else -> x to v }
    }

    val levelName: String
        get() = when (level) {
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
            else -> "$level"
        }

    fun limits(stream: RawStream?) = SensorLimits(
        isoMin = isoRange.first, isoMax = isoRange.last, exposureMinNs = exposureRange.first, exposureMaxNs = exposureRange.last,
        frameNs = stream?.frameNs?.coerceAtLeast(1_000_000L) ?: 33_333_333L, focalPx = focalPx, stabilized = stabilized, front = isFront,
    )

    // ------------------------------------------------------------------ metadata of one frame

    /** black, white, balance, colour and shading of a RAW frame. [bits]: format in which it was delivered. */
    fun sensorInfo(r: TotalCaptureResult?, bits: Int): SensorInfo {
        val dynBlack = r?.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL)
        var w = (r?.get(CaptureResult.SENSOR_DYNAMIC_WHITE_LEVEL) ?: white).toFloat()
        val b = FloatArray(4) { dynBlack?.getOrNull(it) ?: black[it] }
        if (bits == 10 && w > 1023f) { for (i in 0 until 4) b[i] = b[i] * 1023f / w; w = 1023f }
        val gains = r?.get(CaptureResult.COLOR_CORRECTION_GAINS)
        val wb = if (gains != null) floatArrayOf(gains.red, gains.greenEven, gains.greenOdd, gains.blue) else floatArrayOf(2f, 1f, 1f, 1.6f)
        // the matrix that the phone's processor is using now, and the calibration of the sensor: see ColourCalibration for why this one goes first
        val own = r?.get(CaptureResult.COLOR_CORRECTION_TRANSFORM)?.rows()?.takeIf { usable(it) }
        val measured = calibration?.matrix(floatArrayOf(1f / wb[0], 2f / (wb[1] + wb[2]), 1f / wb[3]))
        val ccm = measured?.matrix ?: own ?: fromForward(forwardMatrix)
        val source = when { measured != null -> "calibración del sensor, luz de ${measured.kelvin.roundToInt() / 50 * 50} K"; own != null -> "matriz del procesador del teléfono"; else -> "matriz genérica" } +
            if (measured != null && own != null) " (la del procesador da ${(100 * ColourCalibration.strength(own, measured.matrix)).roundToInt()} % de ese color)" else ""
        val map = r?.get(CaptureResult.STATISTICS_LENS_SHADING_CORRECTION_MAP)
        val lsc = map?.let { m -> FloatArray(m.gainFactorCount).also { m.copyGainFactors(it, 0) } }
        return SensorInfo(cfa, b, w, wb, ccm, lsc, map?.columnCount ?: 0, map?.rowCount ?: 0, source, if (measured != null) own else null)
    }

    /** Sensor noise model of a frame: variance = first·signal + second, in normalised units. */
    fun noise(r: TotalCaptureResult?): Pair<Float, Float> {
        val p = r?.get(CaptureResult.SENSOR_NOISE_PROFILE)
        if (p != null && p.isNotEmpty()) {
            val s = p.map { it.first }.average().toFloat()
            val o = p.map { it.second }.average().toFloat()
            if (s in 1e-7f..0.1f && o in 0f..0.05f) return s to o.coerceAtLeast(1e-8f)
        }
        val g = (r?.get(CaptureResult.SENSOR_SENSITIVITY) ?: 400) / 100f
        return 1.7e-4f * g to 4e-6f * g * g
    }

    private fun usable(m: FloatArray): Boolean {
        val identity = (0 until 9).sumOf { abs(m[it] - if (it % 4 == 0) 1f else 0f).toDouble() } < 0.05
        val rows = (0 until 3).all { abs(m[it * 3] + m[it * 3 + 1] + m[it * 3 + 2] - 1f) < 0.25f }
        return !identity && rows
    }

    companion object {
        private const val TAG = "LrLens"

        /** Cameras an ordinary app can open, back ones first, widest first. */
        fun all(context: Context): List<Lens> {
            val m = context.getSystemService(CameraManager::class.java)
            val ids = runCatching { m.cameraIdList.toList() }.getOrDefault(emptyList())
            return ids.mapNotNull { id -> runCatching { read(m, id) }.onFailure { Log.w(TAG, "camera $id", it) }.getOrNull() }
                .sortedWith(compareBy({ it.isFront }, { it.id.toIntOrNull() ?: 99 }))
        }

        fun read(m: CameraManager, id: String): Lens? {
            val c = m.getCameraCharacteristics(id)
            val map = c[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP] ?: return null
            val caps = c[CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES]?.toSet().orEmpty()
            if (CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE !in caps) return null
            val active = c[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE] ?: return null
            val cfa = c[CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT] ?: -1
            fun stream(format: Int, bits: Int): RawStream? {
                val s = map.getOutputSizes(format)?.maxByOrNull { it.width.toLong() * it.height } ?: return null
                return RawStream(format, s, bits, map.getOutputMinFrameDuration(format, s), map.getOutputStallDuration(format, s))
            }
            val raws = if (CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW in caps && cfa in 0..3) {
                listOfNotNull(stream(ImageFormat.RAW_SENSOR, 16), stream(ImageFormat.RAW10, 10))
            } else {
                emptyList()
            }
            // Viewfinder: 4:3, enough pixels for this screen, no more (more pixels only add latency)
            val screen = map.getOutputSizes(SurfaceHolder::class.java).orEmpty().filter { abs(it.width * 3 - it.height * 4) <= 16 }
            val viewfinder = screen.filter { it.width in 1280..1920 }.maxByOrNull { it.width } ?: screen.filter { it.width <= 1920 }.maxByOrNull { it.width }
                ?: Size(1440, 1080)
            val live = map.getOutputSizes(MediaCodec::class.java).orEmpty().filter { abs(it.width * 3 - it.height * 4) <= 16 && it.width in 960..1440 }.maxByOrNull { it.width }
            val pattern = c[CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN]
            val iso = c[CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE]
            val exp = c[CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE]
            val ev = c[CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE]
            val zoom = c[CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE]
            val faces = c[CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES]?.filter { it != 0 }?.minOrNull() ?: 0
            return Lens(
                id = id,
                facing = c[CameraCharacteristics.LENS_FACING] ?: CameraMetadata.LENS_FACING_BACK,
                orientation = c[CameraCharacteristics.SENSOR_ORIENTATION] ?: 90,
                level = c[CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL] ?: -1,
                capabilities = caps,
                activeArray = active,
                pixelArray = c[CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE] ?: Size(active.width(), active.height()),
                physicalSize = c[CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE],
                focalMm = c[CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]?.firstOrNull(),
                aperture = c[CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES]?.firstOrNull(),
                zoom = (zoom?.lower ?: 1f)..(zoom?.upper ?: (c[CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM] ?: 1f)),
                minFocusDiopters = c[CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE] ?: 0f,
                afModes = c[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES]?.toSet().orEmpty(),
                afRegions = c[CameraCharacteristics.CONTROL_MAX_REGIONS_AF] ?: 0,
                aeRegions = c[CameraCharacteristics.CONTROL_MAX_REGIONS_AE] ?: 0,
                fpsRanges = c[CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES]?.toList().orEmpty(),
                fpsIsSessionKey = runCatching { c.availableSessionKeys?.any { it.name == "android.control.aeTargetFpsRange" } }.getOrNull() == true,
                evRange = (ev?.lower ?: 0)..(ev?.upper ?: 0),
                evStep = c[CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP]?.toFloat() ?: 0f,
                isoRange = (iso?.lower ?: 100)..(iso?.upper ?: 3200),
                exposureRange = (exp?.lower ?: 100_000L)..(exp?.upper ?: 200_000_000L),
                stabilized = c[CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION]?.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) == true,
                flash = c[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true,
                faceMode = faces,
                shadingMap = c[CameraCharacteristics.STATISTICS_INFO_AVAILABLE_LENS_SHADING_MAP_MODES]?.contains(CameraMetadata.STATISTICS_LENS_SHADING_MAP_MODE_ON) == true,
                realtimeClock = c[CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE] == CameraMetadata.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME,
                viewfinder = viewfinder,
                liveSize = live,
                jpegSize = map.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height },
                raws = raws,
                cfa = cfa,
                black = FloatArray(4) { p -> pattern?.getOffsetForIndex(p and 1, p shr 1)?.toFloat() ?: 64f },
                white = c[CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL] ?: 1023,
                forwardMatrix = c[CameraCharacteristics.SENSOR_FORWARD_MATRIX1]?.rows(),
                calibration = calibrationOf(c),
                ultraHighResolution = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR in caps,
                physicalIds = c.physicalCameraIds,
                sceneModes = c[CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES]?.toSet().orEmpty(),
            )
        }

        private fun calibrationOf(c: CameraCharacteristics): ColourCalibration? {
            val first = c[CameraCharacteristics.SENSOR_COLOR_TRANSFORM1]?.rows() ?: return null
            val lamp = c[CameraCharacteristics.SENSOR_REFERENCE_ILLUMINANT1] ?: return null
            val other = c[CameraCharacteristics.SENSOR_REFERENCE_ILLUMINANT2]?.toInt()?.and(0xff)
            return ColourCalibration(
                ColourCalibration.lamp(lamp), ColourCalibration.lamp(other ?: lamp), first, if (other == null) null else c[CameraCharacteristics.SENSOR_COLOR_TRANSFORM2]?.rows(),
                c[CameraCharacteristics.SENSOR_FORWARD_MATRIX1]?.rows(), if (other == null) null else c[CameraCharacteristics.SENSOR_FORWARD_MATRIX2]?.rows(),
                c[CameraCharacteristics.SENSOR_CALIBRATION_TRANSFORM1]?.rows(), if (other == null) null else c[CameraCharacteristics.SENSOR_CALIBRATION_TRANSFORM2]?.rows(),
            )
        }

        private fun ColorSpaceTransform.rows() = FloatArray(9) { getElement(it % 3, it / 3).toFloat() }

        /** Camera (balanced) → XYZ D50 by the factory matrix, then → linear sRGB (Bradford to D65). */
        private fun fromForward(fm: FloatArray?): FloatArray {
            if (fm == null) return floatArrayOf(1.6f, -0.45f, -0.15f, -0.2f, 1.5f, -0.3f, 0f, -0.55f, 1.55f)
            val x = floatArrayOf(3.1338561f, -1.6168667f, -0.4906146f, -0.9787684f, 1.9161415f, 0.0334540f, 0.0719453f, -0.2289914f, 1.4052427f)
            return FloatArray(9) { n -> val i = n / 3; val j = n % 3; x[i * 3] * fm[j] + x[i * 3 + 1] * fm[3 + j] + x[i * 3 + 2] * fm[6 + j] }
        }
    }
}
