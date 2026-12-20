package dev.absolutelr.cameraprobe

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.params.DynamicRangeProfiles
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.util.Size
import dev.absolutelr.media.Dim
import dev.absolutelr.media.SensorModes
import dev.absolutelr.media.UltraResVerdict
import dev.absolutelr.media.UltraResolution
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/** One camera as the framework exposes it to an ordinary app. Facts keep insertion order. */
data class CameraInfo(
    val id: String,
    val facts: LinkedHashMap<String, Any>,
    val vendorKeys: List<String>,
    /** Vendor keys an app may SET in a CaptureRequest: the doorway to Xiaomi-specific features. */
    val vendorRequestKeys: List<String>,
    val ultraRes: UltraResVerdict?,
)

data class ProbeReport(
    val device: String,
    val build: String,
    val auxPackageList: String,
    val cameras: List<CameraInfo>,
    val codecs: LinkedHashMap<String, Any>,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("device", device)
        put("build", build)
        put("probeVersion", 2)
        put("vendor.camera.aux.packagelist", auxPackageList)
        put("codecs", JSONObject().apply { codecs.forEach { (k, v) -> put(k, if (v is List<*>) JSONArray(v) else v) } })
        put("cameras", JSONArray().apply {
            cameras.forEach { cam ->
                put(JSONObject().apply {
                    put("id", cam.id)
                    cam.facts.forEach { (k, v) -> put(k, if (v is List<*>) JSONArray(v) else v) }
                    put("vendorKeys", JSONArray(cam.vendorKeys))
                    put("vendorRequestKeys", JSONArray(cam.vendorRequestKeys))
                    cam.ultraRes?.let { put("ultraResPath", it.path.name); put("ultraResMp", it.megapixels.toDouble()) }
                })
            }
        })
    }
}

/**
 * Reads CameraCharacteristics only — never opens a camera, so it is safe to run
 * next to the system camera and costs no power worth mentioning.
 *
 * Three groups of IDs are probed:
 *  1. the public list (what any app sees),
 *  2. physical sub-cameras of logical multi-cameras,
 *  3. IDs 0–15 not in the list: Qualcomm/Xiaomi builds may hide aux lenses from
 *     apps missing from vendor.camera.aux.packagelist; this shows if they answer anyway.
 */
class CameraProbe(context: Context) {
    private val cm = context.getSystemService(CameraManager::class.java)

    fun run(): ProbeReport {
        val publicIds = try { cm.cameraIdList.toList() } catch (_: Exception) { emptyList() }
        val seen = LinkedHashSet<String>()
        val out = ArrayList<CameraInfo>()

        publicIds.forEach { id -> describe(id, "Pública")?.let { out += it; seen += id } }
        publicIds.forEach { id ->
            val physical = chars(id)?.physicalCameraIds.orEmpty()
            physical.forEach { pid ->
                if (seen.add(pid)) describe(pid, "Física (parte de la lógica $id)")?.let { out += it }
            }
        }
        (0..15).map { it.toString() }.filter { it !in seen }.forEach { id ->
            describe(id, "No listada: responde por ID directo")?.let { out += it; seen += id }
        }

        return ProbeReport(
            device = "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})",
            build = Build.DISPLAY,
            auxPackageList = readProp("vendor.camera.aux.packagelist"),
            cameras = out,
            codecs = probeCodecs(),
        )
    }

    private fun chars(id: String): CameraCharacteristics? = try {
        cm.getCameraCharacteristics(id)
    } catch (_: Exception) {
        null
    }

    private fun describe(id: String, kind: String): CameraInfo? {
        val c = chars(id) ?: return null
        val f = LinkedHashMap<String, Any>()
        f["Tipo"] = kind
        f["Orientación"] = when (c.get(CameraCharacteristics.LENS_FACING)) {
            CameraMetadata.LENS_FACING_FRONT -> "Frontal"
            CameraMetadata.LENS_FACING_BACK -> "Trasera"
            CameraMetadata.LENS_FACING_EXTERNAL -> "Externa"
            else -> "?"
        }
        f["Nivel de hardware"] = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
            CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
            else -> "?"
        }
        f["Capacidades"] = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.map(::capabilityName).orEmpty()
        if (c.physicalCameraIds.isNotEmpty()) f["Cámaras físicas"] = c.physicalCameraIds.toList()

        c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)?.let { f["Matriz de píxeles"] = sizeWithMp(it) }
        c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION)?.let { f["Matriz en máxima resolución"] = sizeWithMp(it) }
        c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE_MAXIMUM_RESOLUTION)?.let { f["Área activa en máxima resolución"] = "${it.width()} × ${it.height()}" }
        c.get(CameraCharacteristics.SENSOR_INFO_BINNING_FACTOR)?.let { f["Factor de binning"] = "${it.width}×${it.height}" }
        val phys = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        phys?.let { f["Sensor físico"] = String.format(Locale.ROOT, "%.2f × %.2f mm", it.width, it.height) }

        c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.let { focals ->
            f["Distancia focal"] = focals.map { fl ->
                val eq = phys?.let { Optics.equivalentFocal35(fl, it.width, it.height) }
                if (eq != null) String.format(Locale.ROOT, "%.2f mm (≈ %.0f mm eq.)", fl, eq)
                else String.format(Locale.ROOT, "%.2f mm", fl)
            }
        }
        c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.let { a ->
            f["Apertura"] = a.map { String.format(Locale.ROOT, "f/%.2f", it) }
        }
        c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)?.let { d ->
            f["Enfoque mínimo"] = Optics.minFocusCm(d)?.let { String.format(Locale.ROOT, "≈ %.1f cm", it) } ?: "Foco fijo"
        }
        c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)?.let { f["ISO"] = "${it.lower} – ${it.upper}" }
        c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.let {
            f["Exposición"] = "${Optics.exposureLabel(it.lower)} – ${Optics.exposureLabel(it.upper)}"
        }
        c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let {
            f["Rango de zoom"] = String.format(Locale.ROOT, "%.2f× – %.2f×", it.lower, it.upper)
        }
        c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)?.let { modes ->
            f["OIS"] = if (modes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)) "Sí" else "No"
        }
        c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)?.let { modes ->
            f["Estabilización de video"] = modes.map {
                when (it) {
                    CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF -> "OFF"
                    CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON -> "ON"
                    CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION -> "PREVIEW"
                    else -> "modo $it"
                }
            }
        }
        c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.let { modes ->
            f["Modos AF"] = modes.map {
                when (it) {
                    CameraMetadata.CONTROL_AF_MODE_OFF -> "OFF"
                    CameraMetadata.CONTROL_AF_MODE_AUTO -> "AUTO"
                    CameraMetadata.CONTROL_AF_MODE_MACRO -> "MACRO"
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO -> "CONT_VIDEO"
                    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE -> "CONT_PICTURE"
                    CameraMetadata.CONTROL_AF_MODE_EDOF -> "EDOF"
                    else -> "modo $it"
                }
            }
        }

        c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.let { map ->
            map.largest(ImageFormat.JPEG)?.let { f["JPEG máx."] = sizeWithMp(it) }
            map.largest(ImageFormat.YUV_420_888)?.let { f["YUV máx."] = sizeWithMp(it) }
            map.largest(ImageFormat.PRIVATE)?.let { f["PRIVATE máx. (preview/video)"] = sizeWithMp(it) }
            val raw = sizes(map, ImageFormat.RAW_SENSOR)
            f["RAW_SENSOR"] = if (raw.isEmpty()) listOf("No") else raw.map(::sizeWithMp)
            val highSpeed = try {
                map.highSpeedVideoSizes.map { s ->
                    val fps = map.getHighSpeedVideoFpsRangesFor(s).maxOfOrNull { it.upper } ?: 0
                    "${s.width}×${s.height} @ $fps"
                }
            } catch (_: Exception) {
                emptyList()
            }
            if (highSpeed.isNotEmpty()) f["Video alta velocidad"] = highSpeed
        }
        c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION)?.let { map ->
            map.largest(ImageFormat.JPEG)?.let { f["JPEG en máxima resolución"] = sizeWithMp(it) }
            map.largest(ImageFormat.RAW_SENSOR)?.let { f["RAW en máxima resolución"] = sizeWithMp(it) }
        }
        c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.let { r ->
            f["Rangos de FPS"] = r.map { "${it.lower}–${it.upper}" }.distinct()
        }
        c.get(CameraCharacteristics.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES)?.let { p ->
            f["Perfiles de rango dinámico"] = p.supportedProfiles.sorted().map(::dynamicRangeName)
        }
        f["Extensiones Camera2"] = try {
            cm.getCameraExtensionCharacteristics(id).supportedExtensions.map(::extensionName).ifEmpty { listOf("Ninguna") }
        } catch (_: Exception) {
            listOf("No consultable")
        }

        c.get(CameraCharacteristics.SCALER_AVAILABLE_STREAM_USE_CASES)?.let { uc ->
            f["Stream use cases"] = uc.map(::useCaseName)
        }

        val requestKeys = c.availableCaptureRequestKeys.map { it.name }
        f["Acepta SENSOR_PIXEL_MODE"] = if ("android.sensor.pixelMode" in requestKeys) "Sí" else "No"
        val vendorRequest = requestKeys.filterNot { it.startsWith("android.") }.sorted()
        f["Claves de request de vendor"] = vendorRequest.size

        val ultra = ultraResVerdict(c)
        ultra?.let { f["Veredicto resolución completa"] = String.format(Locale.ROOT, "%s · %.1f MP · %s", it.path.name, it.megapixels, it.explanation) }

        val vendor = c.keys.map { it.name }.filterNot { it.startsWith("android.") }.sorted()
        f["Claves de vendor"] = vendor.size
        return CameraInfo(id, f, vendor, vendorRequest, ultra)
    }

    private fun ultraResVerdict(c: CameraCharacteristics): UltraResVerdict? {
        val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toSet().orEmpty()
        val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val maxMap = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION)
        val modes = SensorModes(
            pixelArray = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)?.dim(),
            pixelArrayMaxRes = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION)?.dim(),
            defaultJpeg = map?.largest(ImageFormat.JPEG)?.dim(),
            maxResJpeg = maxMap?.largest(ImageFormat.JPEG)?.dim(),
            maxResYuv = maxMap?.largest(ImageFormat.YUV_420_888)?.dim(),
            maxResRaw = maxMap?.largest(ImageFormat.RAW_SENSOR)?.dim(),
            hasUltraHighResCapability = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR in caps,
            acceptsPixelModeRequest = c.availableCaptureRequestKeys.any { it.name == "android.sensor.pixelMode" },
            hasRemosaicReprocessing = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_REMOSAIC_REPROCESSING in caps,
        )
        if (modes.pixelArray == null && modes.pixelArrayMaxRes == null) return null
        return UltraResolution.evaluate(modes)
    }

    private fun Size.dim() = Dim(width, height)

    /** Encoder limits decide video modes as much as the camera does (8K, HDR10+). */
    private fun probeCodecs(): LinkedHashMap<String, Any> {
        val out = LinkedHashMap<String, Any>()
        val encoders = try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder }
        } catch (_: Exception) {
            return out.also { it["error"] = "MediaCodecList no disponible" }
        }
        for (mime in listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC)) {
            val list = encoders.filter { info -> info.supportedTypes.any { it.equals(mime, ignoreCase = true) } }
            out["$mime encoders"] = list.map { it.name + if (it.isHardwareAccelerated) " (HW)" else " (SW)" }
            val caps = list.mapNotNull { runCatching { it.getCapabilitiesForType(mime) }.getOrNull() }
            out["$mime 8K24"] = if (caps.any { it.videoCapabilities?.areSizeAndRateSupported(7680, 4320, 24.0) == true }) "Sí" else "No"
            out["$mime 4K60"] = if (caps.any { it.videoCapabilities?.areSizeAndRateSupported(3840, 2160, 60.0) == true }) "Sí" else "No"
            if (mime == MediaFormat.MIMETYPE_VIDEO_HEVC) {
                val profiles = caps.flatMap { cap -> cap.profileLevels.map { it.profile } }.toSet()
                out["HEVC Main10"] = if (MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 in profiles) "Sí" else "No"
                out["HEVC HDR10"] = if (MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 in profiles) "Sí" else "No"
                out["HEVC HDR10+"] = if (MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus in profiles) "Sí" else "No"
            }
        }
        return out
    }

    private fun sizes(map: StreamConfigurationMap, format: Int): List<Size> = try {
        map.getOutputSizes(format)?.sortedByDescending { it.width.toLong() * it.height }.orEmpty()
    } catch (_: Exception) {
        emptyList()
    }

    private fun StreamConfigurationMap.largest(format: Int): Size? = sizes(this, format).firstOrNull()

    private fun sizeWithMp(s: Size) =
        String.format(Locale.ROOT, "%d × %d (%.1f MP)", s.width, s.height, s.width.toLong() * s.height / 1e6)

    /** Best effort: SELinux may deny reading vendor_ props from an untrusted app. */
    private fun readProp(name: String): String = try {
        val p = ProcessBuilder("getprop", name).redirectErrorStream(true).start()
        val text = p.inputStream.bufferedReader().readText().trim()
        if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroy()
        text.ifEmpty { "(vacía o no legible)" }
    } catch (e: Exception) {
        "(no legible: ${e.javaClass.simpleName})"
    }

    private fun capabilityName(c: Int): String = when (c) {
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE -> "BACKWARD_COMPATIBLE"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR -> "MANUAL_SENSOR"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING -> "MANUAL_POST_PROCESSING"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW -> "RAW"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_PRIVATE_REPROCESSING -> "PRIVATE_REPROCESSING"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_READ_SENSOR_SETTINGS -> "READ_SENSOR_SETTINGS"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE -> "BURST_CAPTURE"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_YUV_REPROCESSING -> "YUV_REPROCESSING"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT -> "DEPTH_OUTPUT"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO -> "HIGH_SPEED_VIDEO"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MOTION_TRACKING -> "MOTION_TRACKING"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA -> "LOGICAL_MULTI_CAMERA"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MONOCHROME -> "MONOCHROME"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_SECURE_IMAGE_DATA -> "SECURE_IMAGE_DATA"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_SYSTEM_CAMERA -> "SYSTEM_CAMERA"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_OFFLINE_PROCESSING -> "OFFLINE_PROCESSING"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR -> "ULTRA_HIGH_RESOLUTION_SENSOR"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_REMOSAIC_REPROCESSING -> "REMOSAIC_REPROCESSING"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT -> "10_BIT"
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_STREAM_USE_CASE -> "STREAM_USE_CASE"
        20 -> "COLOR_SPACE_PROFILES"
        else -> "CAP_$c"
    }

    private fun dynamicRangeName(p: Long): String = when (p) {
        DynamicRangeProfiles.STANDARD -> "SDR"
        DynamicRangeProfiles.HLG10 -> "HLG10"
        DynamicRangeProfiles.HDR10 -> "HDR10"
        DynamicRangeProfiles.HDR10_PLUS -> "HDR10+"
        else -> "0x" + java.lang.Long.toHexString(p)
    }

    private fun useCaseName(u: Long): String = when (u) {
        0L -> "DEFAULT"
        1L -> "PREVIEW"
        2L -> "STILL_CAPTURE"
        3L -> "VIDEO_RECORD"
        4L -> "PREVIEW_VIDEO_STILL"
        5L -> "VIDEO_CALL"
        6L -> "CROPPED_RAW"
        else -> "0x" + java.lang.Long.toHexString(u)
    }

    private fun extensionName(e: Int): String = when (e) {
        0 -> "AUTO"
        1 -> "FACE_RETOUCH"
        2 -> "BOKEH"
        3 -> "HDR"
        4 -> "NIGHT"
        else -> "EXT_$e"
    }
}
