package dev.absolutelr.camera.preview

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * The viewfinder: a SurfaceView that receives camera buffers directly. The display hardware scales and shows them, so
 * there is no GPU work and no extra frame of delay between the sensor and the screen.
 */
class ViewfinderView(context: Context) : SurfaceView(context), SurfaceHolder.Callback {
    private class Ready(val surface: Surface, val w: Int, val h: Int)

    private val ready = MutableStateFlow<Ready?>(null)
    private val copyThread = HandlerThread("lr-viewcopy").apply { start() }
    private val copyHandler = Handler(copyThread.looper)

    init { holder.addCallback(this) }

    /** Waits for a surface with buffers of [size]. */
    suspend fun surface(size: Size): Surface {
        withContext(Dispatchers.Main.immediate) { holder.setFixedSize(size.width, size.height) }
        return ready.filterNotNull().first { it.w == size.width && it.h == size.height && it.surface.isValid }.surface
    }

    override fun surfaceCreated(h: SurfaceHolder) = Unit
    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hgt: Int) { ready.value = Ready(h.surface, w, hgt) }
    override fun surfaceDestroyed(h: SurfaceHolder) { ready.value = null }

    /** Copies what is on the viewfinder right now into [into] (scaled, upright). False if there is nothing to copy. */
    suspend fun copy(into: Bitmap): Boolean {
        if (ready.value?.surface?.isValid != true) return false
        return suspendCancellableCoroutine { cont ->
            try {
                PixelCopy.request(this, into, { r -> if (cont.isActive) cont.resume(r == PixelCopy.SUCCESS) }, copyHandler)
            } catch (_: IllegalArgumentException) {
                if (cont.isActive) cont.resume(false)
            }
        }
    }
}
