package dev.absolutelr.camera.video

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.params.DynamicRangeProfiles
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaRecorder
import android.util.Log
import android.util.Range
import android.util.Size
import dev.absolutelr.camera.live.label
import dev.absolutelr.camera.store.CameraSettings
import dev.absolutelr.camera.store.VideoSize

/** One way of recording. */
data class VideoMode(val size: VideoSize, val width: Int, val height: Int, val fps: Int, val hevc: Boolean, val hdr: Boolean, val stabilization: Int) {
    val mime: String get() = if (hevc) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
    /** Generous on purpose: these are originals. Rises with pixels and frames, but less than in proportion. */
    val bitRate: Int
        get() {
            val mpix = width.toLong() * height * fps / 1e6
            // Mbit/s for HEVC: 1080p30 ≈ 19, 4K30 ≈ 50, 4K60 ≈ 97, 8K24 ≈ 113. At 60 fps each picture gets about the same as at 30:
            // with less, movement (which is why one records at 60) is where the blocks show
            val base = Math.pow(mpix, 0.708) * (if (fps >= 50) 1.2 else 1.0)
            return ((if (hevc) base else base * 1.45) * (if (hdr) 1.15 else 1.0) * 1e6).toInt().coerceAtMost(200_000_000)
        }
    val short: String get() = "${size.label} $fps"
    val label: String get() = listOfNotNull(size.label, "$fps fps", "HDR".takeIf { hdr }, "estabilizado".takeIf { stabilization != CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF }).joinToString(" · ")
}

/**
 * What this phone can really record. An encoder that supports 8K says nothing about the camera, and the other way round:
 * a mode is only offered when the camera publishes a stream of that size at that rate AND an encoder accepts it.
 */
class VideoModes private constructor(
    val cameraId: String, /** What the camera can be told about the purpose of each stream (Android 13). */ val useCases: Set<Long>, private val streams: Map<VideoSize, Double>, private val fpsRanges: List<Range<Int>>, private val encoders: Map<String, MediaCodecInfo.VideoCapabilities>,
    val hdr: Boolean, private val stabModes: Set<Int>, val highSpeed: List<String>, private val codecs: List<Pair<String, String>>,
) {
    /** Frames per second offered for a size, by what the system declares. */
    fun rates(s: VideoSize): List<Int> = RATES.filter { fps -> camera(s, fps) && (encoder(HEVC, s, fps) || encoder(AVC, s, fps)) }
    val sizes: List<VideoSize> get() = VideoSize.entries.filter { rates(it).isNotEmpty() }

    private fun camera(s: VideoSize, fps: Int): Boolean {
        val top = streams[s] ?: return false
        return fps <= top * 1.02 && range(fps) != null
    }
    private fun encoder(mime: String, s: VideoSize, fps: Int): Boolean = encoders[mime]?.let { c -> runCatching { c.areSizeAndRateSupported(s.width, s.height, fps.toDouble()) }.getOrDefault(false) } ?: false

    /** The rate does not depend on the light: what is measured is what the phone can do. */
    fun steady(fps: Int) = fpsRanges.any { it.lower == fps && it.upper == fps }

    /** Fixed range: the rate of a video must not change with the light. */
    fun range(fps: Int): Range<Int>? = fpsRanges.firstOrNull { it.lower == fps && it.upper == fps } ?: fpsRanges.filter { it.upper == fps }.maxByOrNull { it.lower } ?: if (fps == 24) fpsRanges.filter { it.contains(24) }.minByOrNull { it.upper } else null

    /** A camera may publish a cautious duration and still deliver 60: it is tried if the exposure control offers that rate, and then measured. */
    private fun mightReach(s: VideoSize, fps: Int) = fps !in rates(s) && s in streams && range(fps)?.upper == fps && s != VideoSize.UHD8K && (encoder(HEVC, s, fps) || encoder(AVC, s, fps))

    /** What is worth measuring on this phone: each published size at its rates, largest first, and 60 fps where it might work. */
    fun trials(): List<Pair<VideoSize, Int>> = sizes.reversed().flatMap { s ->
        (rates(s).filter { it >= 30 || rates(s).max() < 30 } + listOf(60).filter { mightReach(s, it) }).sortedDescending().map { s to it }
    }.take(7)

    /** From what was asked for to the simplest thing that surely works. */
    fun ladder(s: CameraSettings): List<VideoMode> {
        val size = s.videoSize.takeIf { it in streams } ?: sizes.lastOrNull { it != VideoSize.UHD8K } ?: return emptyList()
        val stab = if (!s.videoStabilization) 0 else if (CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION in stabModes) CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION else if (CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON in stabModes) CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON else 0
        fun mode(sz: VideoSize, fps: Int, hdr: Boolean, st: Int): VideoMode {
            // 10-bit HDR only exists in HEVC
            val hevc = hdr || (s.videoHevc && encoder(HEVC, sz, fps)) || !encoder(AVC, sz, fps)
            return VideoMode(sz, sz.width, sz.height, fps, hevc, hdr, st)
        }
        val wantHdr = s.videoHdr && hdr
        val rates = rates(size)
        val hopeful = s.videoFps.takeIf { mightReach(size, it) }
        val fps = s.videoFps.takeIf { it in rates } ?: rates.filter { it <= s.videoFps }.maxOrNull() ?: rates.maxOrNull() ?: 30
        return buildList {
            if (hopeful != null) add(mode(size, hopeful, false, 0))
            add(mode(size, fps, wantHdr, stab))
            if (stab != 0) add(mode(size, fps, wantHdr, 0))
            if (wantHdr) { add(mode(size, fps, false, stab)); add(mode(size, fps, false, 0)) }
            if (fps > 30) { add(mode(size, 30, false, stab)); add(mode(size, 30, false, 0)) }
            if (size != VideoSize.FHD && VideoSize.FHD in streams) add(mode(VideoSize.FHD, 30, false, 0))
        }.distinct()
    }

    /** For the diagnostics screen. */
    fun describe(): List<Pair<String, String>> = VideoSize.entries.map { s ->
        val top = streams[s]
        s.label to when {
            top == null -> "la cámara no publica este tamaño" + if (encoder(HEVC, s, 24)) " (el codificador sí lo admite)" else ""
            rates(s).isEmpty() -> "la cámara da hasta ${top.toInt()} fps, sin codificador compatible"
            else -> rates(s).joinToString(" / ") + " fps" + if (encoder(HEVC, s, rates(s).max())) " · HEVC" else " · solo H.264"
        }
    } + listOf(
        "HDR de 10 bits" to if (hdr) "HLG, publicado por la cámara" else "no publicado",
        "Estabilización electrónica" to when { CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION in stabModes -> "video y visor"; CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON in stabModes -> "solo video"; else -> "no publicada" },
        "Alta velocidad" to highSpeed.ifEmpty { listOf("no publicada") }.joinToString(", "),
    ) + codecs

    companion object {
        private const val HEVC = MediaFormat.MIMETYPE_VIDEO_HEVC
        private const val AVC = MediaFormat.MIMETYPE_VIDEO_AVC
        val RATES = listOf(24, 30, 60)

        fun read(context: Context, cameraId: String): VideoModes? = runCatching {
            val c = context.getSystemService(CameraManager::class.java).getCameraCharacteristics(cameraId)
            val map = c[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP] ?: return null
            val published = map.getOutputSizes(MediaRecorder::class.java).orEmpty().toSet()
            val streams = LinkedHashMap<VideoSize, Double>()
            for (s in VideoSize.entries) {
                val z = Size(s.width, s.height)
                if (z !in published) continue
                val ns = runCatching { map.getOutputMinFrameDuration(MediaRecorder::class.java, z) }.getOrDefault(0L)
                streams[s] = if (ns > 0) 1e9 / ns else 30.0
            }
            // hardware first; software only on a phone without it, where it is better than no video
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder }.sortedByDescending { it.isHardwareAccelerated }
            val best = listOf(HEVC, AVC).mapNotNull { mime -> list.firstOrNull { i -> i.supportedTypes.any { it.equals(mime, true) } }?.let { mime to it } }
            val enc = best.mapNotNull { (mime, i) -> i.getCapabilitiesForType(mime)?.videoCapabilities?.let { mime to it } }.toMap()
            val caps = c[CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES]?.toSet().orEmpty()
            val ten = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT in caps &&
                c[CameraCharacteristics.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES]?.supportedProfiles?.contains(DynamicRangeProfiles.HLG10) == true
            val fast = runCatching { map.highSpeedVideoSizes.orEmpty().sortedByDescending { it.width * it.height }.take(3).map { s -> "${s.height}p a ${map.getHighSpeedVideoFpsRangesFor(s).maxOf { it.upper }}" } }.getOrDefault(emptyList())
            val uses = c[CameraCharacteristics.SCALER_AVAILABLE_STREAM_USE_CASES]?.toSet().orEmpty()
            VideoModes(cameraId, uses, streams, c[CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES]?.toList().orEmpty(), enc, ten, c[CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES]?.toSet().orEmpty(), fast,
                best.map { (mime, i) -> "Codificador ${if (mime == HEVC) "HEVC" else "H.264"}" to i.label() })
        }.onFailure { Log.w("LrVideo", "modes of $cameraId", it) }.getOrNull()
    }
}
