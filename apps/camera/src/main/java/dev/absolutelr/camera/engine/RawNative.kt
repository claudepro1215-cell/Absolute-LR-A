package dev.absolutelr.camera.engine

import android.graphics.Bitmap
import java.nio.ByteBuffer

/** JNI surface of the RAW engine (cpp/raw). One handle = one burst; single use. */
internal object RawNative {
    init {
        System.loadLibrary("lrengine")
    }

    @JvmStatic external fun create(srcW: Int, srcH: Int, cropX: Int, cropY: Int, w: Int, h: Int, maxFrames: Int): Long

    /** Copies one RAW_SENSOR plane. Returns the number of frames held, or a negative error. */
    @JvmStatic external fun add(handle: Long, buffer: ByteBuffer, rowStride: Int): Int

    @JvmStatic external fun process(
        handle: Long, bitmap: Bitmap, meta: FloatArray, lsc: FloatArray?, ints: IntArray, params: FloatArray, stats: FloatArray,
    ): Int

    @JvmStatic external fun destroy(handle: Long)
}
