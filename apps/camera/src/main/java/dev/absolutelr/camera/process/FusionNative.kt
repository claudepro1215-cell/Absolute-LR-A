package dev.absolutelr.camera.process

import android.graphics.Bitmap
import androidx.annotation.Keep
import java.nio.ByteBuffer

/** Receives the small rendering that the engine makes before the full picture. Called on the developing thread. */
@Keep
fun interface PreviewListener {
    fun onPreview(width: Int, height: Int, rgba: ByteArray)
}

/** Bridge to LR Fusion 2 (cpp/fusion_jni.cpp). Every handle must be destroyed by whoever holds it. */
@Keep
object FusionNative {
    init { System.loadLibrary("lrfusion") }

    @JvmStatic external fun create(srcW: Int, srcH: Int, cropX: Int, cropY: Int, w: Int, h: Int): Long
    @JvmStatic external fun add(burst: Long, buffer: ByteBuffer, rowStride: Int, bits: Int, ev: Float, noiseS: Float, noiseO: Float, reference: Boolean): Int
    @JvmStatic external fun count(burst: Long): Int
    @JvmStatic external fun bytes(burst: Long): Long
    @JvmStatic external fun size(burst: Long, out: IntArray)
    @JvmStatic external fun trim(burst: Long, frames: Int)
    @JvmStatic external fun destroy(burst: Long)
    @JvmStatic external fun save(burst: Long, fd: Int): Boolean
    /** Writes a rectangle of every frame, in the same format as [save]. */
    @JvmStatic external fun saveWindow(burst: Long, x: Int, y: Int, w: Int, h: Int, fd: Int): Boolean
    @JvmStatic external fun load(fd: Int): Long

    @JvmStatic external fun develop(
        burst: Long, sensor: FloatArray, cfa: Int, lsc: FloatArray?, lscW: Int, lscH: Int, params: FloatArray, faces: IntArray?,
        exif: ByteArray?, xmp: String?, fd: Int, shared: ByteBuffer?, listener: PreviewListener?, neural: Long, stats: FloatArray,
        /** The phone's own photo of the same scene, upright and in Display P3 (RGBA 8888), to be fused with ours. */
        phone: Bitmap? = null,
    ): Int

    /** How much real detail this burst holds beyond the resolution of one frame (likeness of two independent halves, 0..1). */
    @JvmStatic external fun superEvidence(burst: Long, sensor: FloatArray, cfa: Int): Float

    @JvmStatic external fun setThreads(n: Int)
    @JvmStatic external fun cores(): Int
    @JvmStatic external fun clippedFraction(buffer: ByteBuffer, rowStride: Int, bits: Int, w: Int, h: Int, cfa: Int, white: Int): Float

    @JvmStatic external fun netCreate(param: String, weights: ByteArray, backend: Int, threads: Int): Long
    @JvmStatic external fun netDestroy(net: Long)
    @JvmStatic external fun netDevice(net: Long): String
    @JvmStatic external fun netProbe(net: Long, reference: Long): FloatArray

    @JvmStatic external fun cpuMs(): Long
    @JvmStatic external fun synthetic(w: Int, h: Int, frames: Int): Long
}
