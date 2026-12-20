package dev.absolutelr.camera.engine

import android.graphics.Bitmap
import java.nio.ByteBuffer

/** JNI bridge to lr_engine.cpp. See that file for the algorithm. */
internal object NativeEngine {
    init {
        System.loadLibrary("lrengine")
    }

    @JvmStatic external fun nativeCreate(width: Int, height: Int, maxFrames: Int): Long

    @JvmStatic external fun nativeAddFrame(
        handle: Long, y: ByteBuffer, yRowStride: Int, u: ByteBuffer, v: ByteBuffer, uvRowStride: Int, uvPixelStride: Int,
    ): Int

    @JvmStatic external fun nativeProcess(
        handle: Long, out: Bitmap, rotation: Int,
        shadowLift: Float, maxGain: Float, shoulder: Float, sharpen: Float, chromaDenoise: Float, targetLuma: Float,
        stats: IntArray,
    ): Int

    @JvmStatic external fun nativeDestroy(handle: Long)

    @JvmStatic external fun nativeCopyPlane(
        src: ByteBuffer, srcRowStride: Int, srcPixelStride: Int,
        dst: ByteBuffer, dstRowStride: Int, dstPixelStride: Int, width: Int, height: Int,
    )
}
