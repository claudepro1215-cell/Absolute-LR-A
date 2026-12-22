package dev.absolutelr.camera.live

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import android.view.Surface
import kotlinx.coroutines.delay
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs

/** Name and nature of a codec, in the words of the system: Android says whether it runs on hardware, the app does not guess it. */
fun MediaCodecInfo.label(): String = "$name (${if (isHardwareAccelerated) "por hardware, según Android" else "por software"})"

/**
 * LR Live: while LIVE is on, the camera writes straight into the phone's H.264 encoder (no copies through the CPU) and
 * the last seconds stay encoded in memory. On the shutter it waits for the second half and cuts a clip around the
 * moment of the photo. Same codec, container and rotation as the version WhatsApp already recognises.
 */
class LiveEncoder(val size: Size) {
    private val thread = HandlerThread("lr-live").apply { start() }
    private val handler = Handler(thread.looper)
    /** Survives stopping and starting the encoder, so the camera session never has to be rebuilt. */
    val surface: Surface = MediaCodec.createPersistentInputSurface()
    private val ring = SampleRing(KEEP_US)
    private var codec: MediaCodec? = null
    @Volatile private var format: MediaFormat? = null
    @Volatile var running = false
        private set
    val bufferedBytes: Long get() = ring.bytes
    /** The encoder that the system gave, and what it declares about itself. */
    @Volatile var codecName: String? = null
        private set

    private fun build(): MediaCodec {
        val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, size.width, size.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 16_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        return MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
            codecName = runCatching { codecInfo.label() }.getOrNull()
            setCallback(callback, handler)
            configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            setInputSurface(surface)
        }
    }

    /** Gives the surface its size; must succeed before the surface is added to a camera session. */
    fun prepare(): Boolean = try {
        if (codec == null) codec = build()
        true
    } catch (e: Exception) {
        Log.w(TAG, "encoder not available", e)
        false
    }

    @Synchronized fun start(): Boolean {
        if (running) return true
        return try {
            val c = codec ?: build().also { codec = it }
            ring.clear()
            c.start()
            running = true
            true
        } catch (e: Exception) {
            Log.w(TAG, "encoder did not start", e)
            runCatching { codec?.release() }
            codec = null
            false
        }
    }

    /** Call only after the camera stopped writing into [surface]. */
    @Synchronized fun stop() {
        if (!running) return
        running = false
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
        format = null
        ring.clear()
    }

    fun release() {
        stop()
        runCatching { codec?.release() }
        codec = null
        runCatching { surface.release() }
        thread.quitSafely()
    }

    private val callback = object : MediaCodec.Callback() {
        override fun onInputBufferAvailable(c: MediaCodec, index: Int) = Unit
        override fun onOutputFormatChanged(c: MediaCodec, f: MediaFormat) { format = f }
        override fun onError(c: MediaCodec, e: MediaCodec.CodecException) { Log.e(TAG, "encoder error", e) }
        override fun onOutputBufferAvailable(c: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            try {
                val buf = c.getOutputBuffer(index)
                if (buf != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val bytes = ByteArray(info.size)
                    buf.position(info.offset)
                    buf.get(bytes, 0, info.size)
                    ring.add(Sample(bytes, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0))
                }
                c.releaseOutputBuffer(index, false)
            } catch (e: IllegalStateException) {
                if (running) Log.w(TAG, "encoder output", e)
            }
        }
    }

    /** [presentationUs]: position of the photo inside the clip. */
    class Clip(val mp4: ByteArray, val presentationUs: Long, val durationUs: Long)

    /**
     * Clip around the photo whose sensor timestamp is [photoUs]. Suspends until the part after the photo is recorded.
     * [rotation]: clockwise degrees to show it upright.
     */
    suspend fun capture(photoUs: Long, seconds: Int, rotation: Int, cacheDir: File): Clip? {
        if (!running) return null
        val before = 1_500_000L
        val after = (seconds * 1_000_000L - before).coerceAtLeast(500_000L)
        // both clocks are the sensor's; if a device answers with another base, use the newest frame instead
        val now = ring.newestUs
        val shutter = if (now != 0L && abs(now - photoUs) < 4_000_000L) photoUs else now
        if (shutter == 0L) return null
        ring.hold(shutter - before)
        try {
            var waited = 0
            while (ring.newestUs < shutter + after && waited < after / 1000 + 1500) { delay(25); waited += 25 }
            val f = format ?: return null
            val samples = ring.around(shutter, before, after)
            if (samples.size < 5) return null
            return mux(f, samples, shutter, rotation, cacheDir)
        } finally {
            ring.unhold()
        }
    }

    private fun mux(f: MediaFormat, samples: List<Sample>, shutterUs: Long, rotation: Int, cacheDir: File): Clip {
        val first = samples.first().ptsUs
        val file = File(cacheDir, "lr_live_${System.nanoTime()}.mp4")
        try {
            val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                muxer.setOrientationHint(rotation)
                val track = muxer.addTrack(f)
                muxer.start()
                val bi = MediaCodec.BufferInfo()
                for (s in samples) {
                    bi.set(0, s.data.size, s.ptsUs - first, if (s.key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    muxer.writeSampleData(track, ByteBuffer.wrap(s.data), bi)
                }
                muxer.stop()
            } finally {
                runCatching { muxer.release() }
            }
            return Clip(file.readBytes(), (shutterUs - first).coerceAtLeast(0), samples.last().ptsUs - first)
        } finally {
            file.delete()
        }
    }

    private companion object {
        const val TAG = "LrLive"
        const val KEEP_US = 2_300_000L
    }
}
