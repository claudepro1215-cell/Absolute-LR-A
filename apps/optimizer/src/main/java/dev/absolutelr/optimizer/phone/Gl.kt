package dev.absolutelr.optimizer.phone

import android.content.Context
import android.content.pm.PackageManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import androidx.compose.runtime.Immutable

/** What the graphics card says of itself. */
@Immutable class Card(val name: String?, val driver: String?, val gles: String?, val vulkan: String?)

object Gl {
    /** Opens a drawing of one point that nobody sees, asks, and closes it: some milliseconds, away from the main thread. */
    fun read(c: Context): Card {
        val vulkan = c.packageManager.systemAvailableFeatures.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }?.version?.let { "${it shr 22 and 0x7f}.${it shr 12 and 0x3ff}.${it and 0xfff}" }
        val d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2)
        try {
            if (!EGL14.eglInitialize(d, v, 0, v, 1)) return Card(null, null, null, vulkan)
            val configs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
            EGL14.eglChooseConfig(d, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE), 0, configs, 0, 1, n, 0)
            val x = EGL14.eglCreateContext(d, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            val s = EGL14.eglCreatePbufferSurface(d, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            EGL14.eglMakeCurrent(d, s, s, x)
            val version = GLES20.glGetString(GLES20.GL_VERSION)
            val card = Card(GLES20.glGetString(GLES20.GL_RENDERER), version?.substringAfter("V@", "")?.substringBefore(' ')?.takeIf { it.isNotEmpty() }?.let { "V@$it" }, version?.removePrefix("OpenGL ES ")?.substringBefore(' '), vulkan)
            EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(d, s); EGL14.eglDestroyContext(d, x); EGL14.eglReleaseThread()
            return card
        } catch (_: Exception) { return Card(null, null, null, vulkan) }
    }
}
