package dev.absolutelr.gaming.capture

import android.annotation.SuppressLint
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Surface
import kotlin.concurrent.thread

/**
 * Screen and sound of the game to an MP4. The picture goes from the compositor to the video encoder of the chip without
 * passing through the CPU. The sound is the one the game plays, not the microphone; a game may forbid recording it, and then
 * the video is silent.
 */
internal class ScreenRecorder(
    private val projection: MediaProjection, private val file: ParcelFileDescriptor, private val w: Int, private val h: Int, private val fps: Int, private val dpi: Int, private val sound: Boolean, private val onEnd: (Boolean) -> Unit,
) {
    private val muxer = MediaMuxer(file.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private lateinit var video: MediaCodec
    private var surface: Surface? = null
    private var display: VirtualDisplay? = null
    private var threads = emptyList<Thread>()
    @Volatile private var running = false
    private var waiting = 0
    private var started = false
    private var written = false
    private var base = 0L

    fun start() {
        val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (w.toLong() * h * fps / 11).coerceIn(4_000_000, 32_000_000).toInt())
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, fps.toFloat())
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000)
        }
        video = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        video.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        surface = video.createInputSurface()
        val audio = if (sound) audio() else null
        waiting = if (audio != null) 2 else 1
        base = System.nanoTime() / 1000
        running = true
        video.start()
        display = projection.createVirtualDisplay("lr-record", w, h, dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null)
        threads = listOfNotNull(thread(name = "lr-video") { guarded { drain(video) } }, audio?.let { (record, codec) -> thread(name = "lr-audio") { guarded { listen(record, codec) } } })
    }

    private inline fun guarded(block: () -> Unit) { try { block() } catch (e: Exception) { Log.w("LrCapture", "encoder", e); running = false } }

    @SuppressLint("MissingPermission") // checked by the service
    private fun audio(): Pair<AudioRecord, MediaCodec>? = try {
        val config = AudioPlaybackCaptureConfiguration.Builder(projection).addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
        val format = AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
        val size = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT), 32_768)
        val r = AudioRecord.Builder().setAudioPlaybackCaptureConfig(config).setAudioFormat(format).setBufferSizeInBytes(size).build()
        val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        c.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2).apply { setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, 192_000); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384) }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        r to c
    } catch (e: Exception) { Log.w("LrCapture", "no sound: ${e.message}"); null }

    private fun listen(r: AudioRecord, c: MediaCodec) {
        c.start()
        r.startRecording()
        val from = System.nanoTime() / 1000 - base
        var frames = 0L
        val track = intArrayOf(-1)
        val info = MediaCodec.BufferInfo()
        var ended = false
        while (!ended) {
            val i = c.dequeueInputBuffer(10_000)
            if (i >= 0) {
                val b = c.getInputBuffer(i)!!
                val n = if (running) r.read(b, minOf(b.capacity(), 8192)).coerceAtLeast(0) else 0
                val at = from + frames * 1_000_000 / RATE
                frames += n / 4
                if (running) c.queueInputBuffer(i, 0, n, at, 0) else { c.queueInputBuffer(i, 0, 0, at, MediaCodec.BUFFER_FLAG_END_OF_STREAM); ended = true }
            }
            collect(c, info, track, 0) { it }
        }
        while (!collect(c, info, track, 10_000) { it }) Unit
        r.stop(); r.release(); c.stop(); c.release()
    }

    private fun drain(c: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        val track = intArrayOf(-1)
        // the compositor stamps the frames with the same clock as [base]
        while (!collect(c, info, track, 50_000) { it - base }) if (!running && !signalled) { signalled = true; c.signalEndOfInputStream() }
    }
    private var signalled = false

    /** Takes one packet from the encoder to the file. True when it was the last one. */
    private inline fun collect(c: MediaCodec, info: MediaCodec.BufferInfo, track: IntArray, wait: Long, time: (Long) -> Long): Boolean {
        val i = c.dequeueOutputBuffer(info, wait)
        if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) synchronized(muxer) { track[0] = muxer.addTrack(c.outputFormat); if (--waiting == 0) { muxer.start(); started = true } }
        if (i < 0) return false
        val b = c.getOutputBuffer(i)
        val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
        if (b != null && !config && info.size > 0) synchronized(muxer) {
            // what arrives before the other track is ready is lost: a few hundredths of a second
            if (started) { info.presentationTimeUs = time(info.presentationTimeUs).coerceAtLeast(0); muxer.writeSampleData(track[0], b, info); written = true }
        }
        c.releaseOutputBuffer(i, false)
        return info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
    }

    fun stop() {
        running = false
        threads.forEach { it.join(4000) }
        val ok = try { synchronized(muxer) { if (started) muxer.stop() }; written } catch (e: Exception) { Log.w("LrCapture", "muxer", e); false }
        try { muxer.release() } catch (_: Exception) { }
        display?.release()
        try { video.stop() } catch (_: Exception) { }
        video.release(); surface?.release(); file.close()
        onEnd(ok)
    }

    private companion object { const val RATE = 48_000 }
}
