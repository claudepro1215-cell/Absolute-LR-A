package dev.absolutelr.camera.engine

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.delay
import java.io.File

/**
 * LR Live: keeps the last ~1.6 s of video always encoded (H.264, in memory) while the
 * LIVE mode is on. On shutter it waits ~1.5 s more, then cuts a clip around the shutter
 * moment, starting at a keyframe, and muxes it to MP4 for the Motion Photo.
 *
 * Encoding runs only in LIVE mode, from the ImageAnalysis stream (no second camera session).
 */
class LiveRecorder {
    private class Sample(val data: ByteArray, val ptsUs: Long, val key: Boolean)

    private val lock = Any()
    private var codec: MediaCodec? = null
    private var outFormat: MediaFormat? = null
    private var width = 0
    private var height = 0
    @Volatile var rotation = 0
        private set
    private val ring = ArrayDeque<Sample>()
    @Volatile private var latestPtsUs = 0L
    private val info = MediaCodec.BufferInfo()
    @Volatile private var holdFromUs = Long.MAX_VALUE // while a capture is pending, nothing newer than this is trimmed

    fun onFrame(image: ImageProxy) {
        synchronized(lock) {
            val w = image.width and 1.inv()
            val h = image.height and 1.inv()
            if (codec == null || w != width || h != height) start(w, h)
            val c = codec ?: return
            rotation = image.imageInfo.rotationDegrees
            val ptsUs = image.imageInfo.timestamp / 1000
            try {
                val index = c.dequeueInputBuffer(0)
                if (index >= 0) {
                    val input = c.getInputImage(index)
                    if (input != null) {
                        val src = image.planes
                        val dst = input.planes
                        NativeEngine.nativeCopyPlane(src[0].buffer, src[0].rowStride, src[0].pixelStride, dst[0].buffer, dst[0].rowStride, dst[0].pixelStride, w, h)
                        for (p in 1..2) {
                            NativeEngine.nativeCopyPlane(src[p].buffer, src[p].rowStride, src[p].pixelStride, dst[p].buffer, dst[p].rowStride, dst[p].pixelStride, w / 2, h / 2)
                        }
                        c.queueInputBuffer(index, 0, w * h * 3 / 2, ptsUs, 0)
                    } else {
                        c.queueInputBuffer(index, 0, 0, ptsUs, 0)
                    }
                }
                drain(c)
                latestPtsUs = ptsUs
            } catch (e: Exception) {
                Log.w(TAG, "Encoder error, restarting", e)
                release()
            }
        }
    }

    private fun start(w: Int, h: Int) {
        release()
        width = w
        height = h
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 12_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec = try {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Cannot start AVC encoder ${w}x$h", e)
            null
        }
    }

    private fun drain(c: MediaCodec) {
        while (true) {
            val idx = c.dequeueOutputBuffer(info, 0)
            when {
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> outFormat = c.outputFormat
                idx < 0 -> return
                else -> {
                    val buf = c.getOutputBuffer(idx)
                    if (buf != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val bytes = ByteArray(info.size)
                        buf.position(info.offset)
                        buf.get(bytes, 0, info.size)
                        ring.addLast(Sample(bytes, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0))
                    }
                    c.releaseOutputBuffer(idx, false)
                }
            }
            trim()
        }
    }

    /** Drops everything older than the last keyframe before (newest − KEEP_US), unless a capture holds it. */
    private fun trim() {
        if (ring.isEmpty()) return
        val cutoff = minOf(ring.last().ptsUs - KEEP_US, holdFromUs)
        var lastKeyBeforeCutoff = -1
        ring.forEachIndexed { i, s -> if (s.key && s.ptsUs <= cutoff) lastKeyBeforeCutoff = i }
        repeat(lastKeyBeforeCutoff.coerceAtLeast(0)) { ring.removeFirst() }
    }

    class Clip(val mp4: ByteArray, val presentationUs: Long, val durationUs: Long)

    /** Call right when the still is taken. Suspends ~1.5 s to record the "after" part. */
    suspend fun capture(cacheDir: File): Clip? {
        val shutterUs = latestPtsUs
        if (shutterUs == 0L) return null
        holdFromUs = shutterUs - BEFORE_US
        try {
            var waited = 0
            while (latestPtsUs < shutterUs + AFTER_US && waited < 3_000) { delay(30); waited += 30 }
            val samples: List<Sample>
            val format: MediaFormat
            val rot: Int
            synchronized(lock) {
                format = outFormat ?: return null
                val all = ring.toList()
                val startIdx = all.indexOfLast { it.key && it.ptsUs <= shutterUs - BEFORE_US }.let { if (it >= 0) it else all.indexOfFirst { s -> s.key } }
                if (startIdx < 0) return null
                samples = all.subList(startIdx, all.size).filter { it.ptsUs <= shutterUs + AFTER_US }
                rot = rotation
            }
            if (samples.size < 5) return null
            val first = samples.first().ptsUs
            val file = File(cacheDir, "lr_live_${System.nanoTime()}.mp4")
            val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                muxer.setOrientationHint(rot)
                val track = muxer.addTrack(format)
                muxer.start()
                val bi = MediaCodec.BufferInfo()
                for (s in samples) {
                    bi.set(0, s.data.size, s.ptsUs - first, if (s.key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    muxer.writeSampleData(track, java.nio.ByteBuffer.wrap(s.data), bi)
                }
                muxer.stop()
            } finally {
                runCatching { muxer.release() }
            }
            val bytes = file.readBytes()
            file.delete()
            return Clip(bytes, (shutterUs - first).coerceAtLeast(0), samples.last().ptsUs - first)
        } finally {
            holdFromUs = Long.MAX_VALUE
        }
    }

    fun release() {
        synchronized(lock) {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            codec = null
            outFormat = null
            ring.clear()
            latestPtsUs = 0
        }
    }

    private companion object {
        const val TAG = "LrLive"
        const val KEEP_US = 1_700_000L
        const val BEFORE_US = 1_500_000L
        const val AFTER_US = 1_500_000L
    }
}
