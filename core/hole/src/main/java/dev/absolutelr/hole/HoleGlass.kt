package dev.absolutelr.hole

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The hole as light over transparency, inside an interface and moving with it. It costs more than [HoleView], because each of its
 * frames draws the interface again: it is for something that is looked at for a few seconds.
 *
 * [pose] is where it is and where it stays. [onReady] comes each time that it has a surface again and the first picture is on it.
 */
class HoleGlass(context: Context, pose: Pose, look: HoleLook, onReady: () -> Unit, onUnsupported: () -> Unit) : TextureView(context), TextureView.SurfaceTextureListener {
    private val loop = HoleEngine(context, true, pose, look, { place() }, onReady, onUnsupported)
    private var surface: Surface? = null
    private var released = false
    private var canvasW = 0
    private var canvasH = 0
    val status: HoleStatus get() = loop.status
    /** The last second that was measured, also after stopping. */
    val measured: HoleStatus? get() = loop.measured

    init {
        isOpaque = false
        surfaceTextureListener = this
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        loop.post { rig.aim(pose) }
    }

    /** With transparency it is faded without a layer in between: nothing in it overlaps. */
    override fun hasOverlappingRendering() = false

    fun dress(l: HoleLook) {
        val was = loop.look
        if (l == was) return
        val again = l.power != was.power || l.autoSave != was.autoSave || l.floor != was.floor
        loop.look = l
        loop.post { if (again) budget(); wake() }
    }

    /** How many pictures it has given. */
    val frames: Long get() = loop.frames
    fun restart() = loop.post { restart() }
    fun pulse(strength: Float = 0.5f) = loop.pulse(strength)
    /** The interface that contains it is moving. */
    fun ease(moving: Boolean) { loop.yielding = moving }
    fun show(visible: Boolean) = loop.post { visible(visible) }
    fun trim() = loop.post { if (!shown) renderer.stop() }
    fun release() { if (!released) { released = true; loop.finish() } }

    private fun place() {
        val t = surfaceTexture ?: return
        val s = surface ?: return
        if (width == 0 || height == 0) return
        val (w, h) = scaled(loop.tier, width, height)
        canvasW = w; canvasH = h
        t.setDefaultBufferSize(w, h)
        loop.post { window(s, w, h) }
    }

    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) { surface = Surface(t); place() }
    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) = place()

    /**
     * Hidden and shown again, Android makes the layer anew and gives the canvas the size of the view, without telling anybody
     * (TextureView.getTextureLayer). The hole draws fewer pixels than that and lets the display enlarge them, so it is asked for again.
     */
    override fun onSurfaceTextureUpdated(t: SurfaceTexture) { if (canvasW > 0) t.setDefaultBufferSize(canvasW, canvasH) }

    /** Waits for the thread: the surface stops being valid when this returns. */
    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
        val s = surface
        surface = null
        val done = CountDownLatch(1)
        if (loop.handler.post { loop.windowGone(); done.countDown() }) done.await(300, TimeUnit.MILLISECONDS)
        s?.release()
        return true
    }
}
