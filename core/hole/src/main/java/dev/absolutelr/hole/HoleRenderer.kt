package dev.absolutelr.hole

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30.*
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Draws the hole with OpenGL ES 3, straight to the screen and at its full size. By how often it is needed:
 *
 *  - once: the noise of the disk and the paths of light ([Lens]);
 *  - only when the disk changes shape: its light without the matter, in a small texture;
 *  - every frame: the whole picture in one pass, plus its glow, which is worked out at an eighth of the size.
 *
 * There is no picture in between, of the size of the screen, to write and read again: memory is what a phone pays most for. And nothing
 * depends on the size or on the place, so that moving, getting closer or changing the quality costs the same as standing still.
 *
 * OpenGL and not Vulkan: one full-screen triangle per pass gains nothing from Vulkan's CPU savings. And not AGSL: it cannot
 * keep its own rhythm apart from the interface.
 *
 * Every method runs on the thread of [HoleView]. Once it is going, a frame allocates nothing.
 */
internal class HoleRenderer(private val context: Context) {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var glContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var config: EGLConfig? = null

    /** With the places of what changes in each frame already looked up. */
    private class Program(val id: Int) {
        val params = glGetUniformLocation(id, "uP")
        val step = glGetUniformLocation(id, "uStep")
        val knee = glGetUniformLocation(id, "uKnee")
        val grain = glGetUniformLocation(id, "uGrain")
    }
    private class Target(val fbo: Int, val texture: Int, val w: Int, val h: Int)

    private var whole: Program? = null
    private var little: Program? = null
    private var plate: Program? = null
    private var blur: Program? = null
    private var join: Program? = null
    private var dust: Program? = null
    private var plateTarget: Target? = null
    /** The picture small, two steps of the narrow glow, two of the wide one, and both together. */
    private var small: Target? = null
    private var glowA: Target? = null
    private var glowB: Target? = null
    private var wideA: Target? = null
    private var wideB: Target? = null
    private var halo: Target? = null
    private var ratio = 0f
    private var glowSide = 0
    private var plateElev = Float.NaN
    private var plateOuter = Float.NaN

    private val full = FloatArray(PARAMS * 4)
    private val eighth = FloatArray(PARAMS * 4)
    private val color = intArrayOf(GL_COLOR_ATTACHMENT0)
    private val measure = IntArray(1)

    // time of the graphics chip, only while somebody asks for it
    private var timers = IntArray(0)
    private var asked = 0
    private var answered = 0
    /** Measures how long the graphics chip takes. It is not free, so only while it is being looked at. */
    var timing = false
    /** What it took in some recent frame, in ms, or a negative number if there is nothing new. */
    var gpuMs = -1f; private set
    /** What this thread took to give the orders of the last frame, in ms. */
    var cpuMs = 0f; private set
    var canvasW = 0; private set
    var canvasH = 0; private set

    /** Returns false if this device cannot draw it; the interface then shows the still version. */
    fun start(window: Surface): Boolean = try {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        val want = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 0, EGL14.EGL_NONE)
        check(EGL14.eglChooseConfig(display, want, 0, configs, 0, 1, n, 0) && n[0] > 0) { "eglChooseConfig" }
        config = configs[0]
        // low priority: the interface, and whatever else is on screen, go first
        glContext = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, 0x3100, 0x3103, EGL14.EGL_NONE), 0)
        if (glContext == EGL14.EGL_NO_CONTEXT) glContext = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        check(glContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext" }
        attach(window)
        prepare()
        true
    } catch (e: Exception) {
        Log.w(TAG, "The hole cannot be drawn here: ${e.message}")
        stop()
        false
    }

    fun attach(window: Surface) {
        detach()
        surface = EGL14.eglCreateWindowSurface(display, config, window, intArrayOf(EGL14.EGL_NONE), 0)
        check(surface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface" }
        check(EGL14.eglMakeCurrent(display, surface, surface, glContext)) { "eglMakeCurrent" }
    }

    val attached: Boolean get() = surface != EGL14.EGL_NO_SURFACE
    val alive: Boolean get() = glContext != EGL14.EGL_NO_CONTEXT

    /** Lets go of the surface and keeps everything else, so that coming back home does not start from nothing. */
    fun detach() {
        if (surface == EGL14.EGL_NO_SURFACE) return
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, surface)
        surface = EGL14.EGL_NO_SURFACE
    }

    /** Leaves nothing behind: textures, context and surface. */
    fun stop() {
        if (display == EGL14.EGL_NO_DISPLAY) return
        // destroying the context frees its textures, also when there is no surface to make it current with
        detach()
        if (glContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, glContext)
        EGL14.eglReleaseThread()
        glContext = EGL14.EGL_NO_CONTEXT
        display = EGL14.EGL_NO_DISPLAY
        whole = null; little = null; plate = null; blur = null; join = null; dust = null; plateTarget = null
        forgetSmall()
        plateElev = Float.NaN; plateOuter = Float.NaN
        timers = IntArray(0); asked = 0; answered = 0; gpuMs = -1f
    }

    private fun forgetSmall() { small = null; glowA = null; glowB = null; wideA = null; wideB = null; halo = null; ratio = 0f; glowSide = 0 }

    private fun prepare() {
        val ext = glGetString(GL_EXTENSIONS).orEmpty()
        check(ext.contains("GL_EXT_color_buffer_float") || ext.contains("GL_EXT_color_buffer_half_float")) { "no floating point targets" }
        fun text(name: String) = context.assets.open("hole/$name").bufferedReader().use { it.readText() }
        val quad = text("quad.vert")
        val hole = text("hole.frag")
        // almost every phone can blend between the cells of the table by itself; if not, the shader does it
        val filters = ext.contains("GL_OES_texture_float_linear")
        val how = if (filters) "#define FILTERS\n" else ""
        val noise = link(quad, text("noise.frag"))
        whole = link(quad, hole, how)
        little = link(quad, hole, how + "#define SMALL\n")
        plate = link(quad, text("plate.frag"))
        blur = link(quad, text("blur.frag"))
        join = link(quad, text("halo.frag"))
        dust = link(text("dust.vert"), text("dust.frag"))
        val v = IntArray(1)
        glGenVertexArrays(1, v, 0); glBindVertexArray(v[0])
        glDisable(GL_DEPTH_TEST); glDisable(GL_DITHER); glDisable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE)

        val lens = texture(LENS, Lens.WIDTH, Lens.HEIGHT, GL_RGBA32F, if (filters) GL_LINEAR else GL_NEAREST)
        val cells = Lens.table()
        val bytes = ByteBuffer.allocateDirect(cells.size * 4).order(ByteOrder.nativeOrder())
        bytes.asFloatBuffer().put(cells)
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, Lens.WIDTH, Lens.HEIGHT, GL_RGBA, GL_FLOAT, bytes)
        check(lens != 0)

        val grain = Target(0, texture(NOISE, 1024, 512, GL_RGBA8, GL_LINEAR, repeatX = true, repeatY = true, levels = 10), 1024, 512).withBuffer()
        glUseProgram(noise.id)
        cover(grain)
        glDeleteFramebuffers(1, intArrayOf(grain.fbo), 0); glDeleteProgram(noise.id)
        glActiveTexture(GL_TEXTURE0 + NOISE); glGenerateMipmap(GL_TEXTURE_2D)

        plateTarget = Target(0, texture(PLATE, 128, 256, GL_RGBA16F, GL_LINEAR, repeatX = true, levels = 9), 128, 256).withBuffer()
        timers = if (ext.contains("GL_EXT_disjoint_timer_query")) IntArray(4).also { glGenQueries(4, it, 0) } else IntArray(0)
        problem("prepare")
    }

    private fun link(vertex: String, fragment: String, how: String = ""): Program {
        fun compile(kind: Int, src: String): Int {
            val s = glCreateShader(kind)
            glShaderSource(s, src); glCompileShader(s)
            val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "shader: " + glGetShaderInfoLog(s) }
            return s
        }
        val a = compile(GL_VERTEX_SHADER, vertex)
        val b = compile(GL_FRAGMENT_SHADER, if (how.isEmpty()) fragment else fragment.replaceFirst("\n", "\n" + how)) // after #version, which has to be first
        val p = glCreateProgram()
        glAttachShader(p, a); glAttachShader(p, b); glLinkProgram(p)
        val ok = IntArray(1); glGetProgramiv(p, GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "program: " + glGetProgramInfoLog(p) }
        glDeleteShader(a); glDeleteShader(b)
        // each texture has its place for good: nothing to say again in every frame
        glUseProgram(p)
        fun seat(name: String, unit: Int) { val at = glGetUniformLocation(p, name); if (at >= 0) glUniform1i(at, unit) }
        seat("uLens", LENS); seat("uNoise", NOISE); seat("uPlate", PLATE); seat("uHalo", HALO); seat("uSmall", SMALL); seat("uTex", FREE); seat("uGlow", FREE); seat("uWide", WIDE)
        return Program(p)
    }

    /** Leaves it in its [unit]. */
    private fun texture(unit: Int, w: Int, h: Int, format: Int, filter: Int, repeatX: Boolean = false, repeatY: Boolean = false, levels: Int = 1): Int {
        val t = IntArray(1)
        glGenTextures(1, t, 0); glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(GL_TEXTURE_2D, t[0])
        glTexStorage2D(GL_TEXTURE_2D, levels, format, w, h)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, if (levels > 1) GL_LINEAR_MIPMAP_LINEAR else filter)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, if (repeatX) GL_REPEAT else GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, if (repeatY) GL_REPEAT else GL_CLAMP_TO_EDGE)
        return t[0]
    }

    private fun Target.withBuffer(): Target {
        val f = IntArray(1)
        glGenFramebuffers(1, f, 0); glBindFramebuffer(GL_FRAMEBUFFER, f[0])
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0)
        val s = glCheckFramebufferStatus(GL_FRAMEBUFFER)
        check(s == GL_FRAMEBUFFER_COMPLETE) { "framebuffer 0x${s.toString(16)}" }
        return Target(f[0], texture, w, h)
    }

    private fun release(t: Target?) { if (t != null) { glDeleteFramebuffers(1, intArrayOf(t.fbo), 0); glDeleteTextures(1, intArrayOf(t.texture), 0) } }

    /** The glow is always as wide on the screen, whatever the quality: its textures only depend on the shape of the screen. */
    private fun shape(w: Int, h: Int) {
        val r = w.toFloat() / h
        val long = minOf(GLOW, maxOf(w, h) / 4) // on a tiny canvas it would cost more than the picture
        if (long == glowSide && abs(r - ratio) < 0.004f) return
        release(small); release(glowA); release(glowB); release(wideA); release(wideB); release(halo)
        val gh = (if (r < 1f) long else (long / r).toInt()).coerceAtLeast(32)
        val gw = (gh * r).toInt().coerceAtLeast(32)
        fun make(unit: Int, a: Int, b: Int) = Target(0, texture(unit, a, b, GL_RGBA16F, GL_LINEAR), a, b).withBuffer()
        small = make(SMALL, gw, gh)
        glowA = make(FREE, gw, gh); glowB = make(FREE, gw, gh)
        wideA = make(FREE, gw / 4, gh / 4); wideB = make(WIDE, gw / 4, gh / 4)
        halo = make(HALO, gw, gh)
        ratio = r; glowSide = long
        problem("shape")
    }

    /** One triangle over everything that there is. What was there before is not needed: a phone would bring it back from memory for nothing. */
    private fun cover(t: Target) {
        glBindFramebuffer(GL_FRAMEBUFFER, t.fbo); glViewport(0, 0, t.w, t.h)
        glInvalidateFramebuffer(GL_FRAMEBUFFER, 1, color, 0)
        glDrawArrays(GL_TRIANGLES, 0, 3)
    }

    private fun blur(p: Program, from: Target, to: Target, x: Float, y: Float) {
        glActiveTexture(GL_TEXTURE0 + FREE); glBindTexture(GL_TEXTURE_2D, from.texture)
        glUniform2f(p.step, x / to.w, y / to.h)
        cover(to)
    }

    private fun side(what: Int, otherwise: Int): Int = if (EGL14.eglQuerySurface(display, surface, what, measure, 0) && measure[0] > 0) measure[0] else otherwise

    private fun put(at: Int, x: Float, y: Float, z: Float = 0f, w: Float = 0f) { full[at * 4] = x; full[at * 4 + 1] = y; full[at * 4 + 2] = z; full[at * 4 + 3] = w }
    private fun put(at: Int, c: FloatArray) = put(at, c[0], c[1], c[2])

    /** What the shaders have to know, in the order of hole.frag. Clocks are kept in Double and arrive here already folded into one turn. */
    private fun fill(rig: Rig, look: HoleLook, w: Int, h: Int) {
        val pose = rig.pose
        put(0, pose.cx * w, (1f - pose.cy) * h, pose.shadow * h / 2.598f * rig.zoom, if (pose.under) -1f else 1f) // the shadow of a hole is 2.6 times its horizon
        put(1, cos(pose.roll), sin(pose.roll), sin(pose.elev), cos(pose.elev))
        put(2, pose.outer, rig.reveal, rig.wave, rig.energy)
        val cycle = rig.spin / WIND
        val a = cycle - floor(cycle)
        val b = cycle + 0.5 - floor(cycle + 0.5)
        val mix = abs(2 * a - 1)
        put(3, ((a - 0.5) * WIND).toFloat(), ((b - 0.5) * WIND).toFloat(), (mix * mix * (3 - 2 * mix)).toFloat(), (rig.time % HOUR).toFloat())
        val drift = rig.time * 0.0035
        put(4, (0.13 * floor(cycle) % 1.0).toFloat(), ((0.13 * floor(cycle + 0.5) + 0.31) % 1.0).toFloat(), cos(drift).toFloat(), sin(drift).toFloat())
        put(5, pose.gain * look.intensity, rig.black, pose.reach, if (look.stars) pose.sky else 0f)
        put(6, pose.left, pose.right, pose.top, pose.bottom)
        put(7, 1f / w, 1f / h)
        val t = look.tone
        put(8, t.cold); put(9, t.mid); put(10, t.hot); put(11, t.white); put(12, t.ring[0], t.ring[1], t.ring[2], rig.visitors.gather); put(13, t.nebula[0], t.nebula[1], t.nebula[2], if (t.blueDust) 1f else 0f)
    }

    /** The worlds, in radii of the hole. The one that lives there moves a little, slowly; what [Visitors] says comes ready. */
    private fun worlds(rig: Rig, w: Int, h: Int) {
        val pose = rig.pose
        if (pose.moon > 0f) {
            val u = pose.shadow / 2.598f
            val x = pose.moonX + 0.006f * sin(rig.time * MOON * 11).toFloat(); val y = pose.moonY + 0.004f * cos(rig.time * MOON * 8).toFloat()
            put(14, (x - pose.cx) * w / h / u, -(y - pose.cy) / u, pose.moon / u, -3f)
            put(15, 0.5f, 0.2f + ((rig.time * 0.01) % 1.0).toFloat(), 1f, 0.4f)
        } else { put(14, 0f, 0f, 1f); put(15, 0f, 0f) }
        System.arraycopy(rig.visitors.worlds, 0, full, 64, 16)
    }

    /** Draws one frame, to be seen at the time [due] in ns (0 = as soon as possible). Returns false if the surface or the context is gone. */
    fun draw(rig: Rig, look: HoleLook, tier: Tier, due: Long): Boolean {
        if (surface == EGL14.EGL_NO_SURFACE) return false
        val begun = System.nanoTime()
        // the canvas that there is, whatever was asked for: it changes some frames later
        val w = side(EGL14.EGL_WIDTH, canvasW)
        val h = side(EGL14.EGL_HEIGHT, canvasH)
        if (w <= 0 || h <= 0) return false
        canvasW = w; canvasH = h
        shape(w, h)
        fill(rig, look, w, h)
        worlds(rig, w, h)
        val timed = clockStart()

        val pose = rig.pose
        if (pose.elev != plateElev || pose.outer != plateOuter) {
            plateElev = pose.elev; plateOuter = pose.outer
            glUseProgram(plate!!.id); glUniform4fv(plate!!.params, PARAMS, full, 0)
            cover(plateTarget!!)
            glActiveTexture(GL_TEXTURE0 + PLATE); glGenerateMipmap(GL_TEXTURE_2D)
        }

        val s = small!!
        System.arraycopy(full, 0, eighth, 0, full.size)
        val k = s.h.toFloat() / h
        eighth[0] = full[0] * s.w / w; eighth[1] = full[1] * k; eighth[2] = full[2] * k
        eighth[28] = 1f / s.w; eighth[29] = 1f / s.h
        glUseProgram(little!!.id); glUniform4fv(little!!.params, PARAMS, eighth, 0)
        cover(s)
        val b = blur!!
        glUseProgram(b.id)
        glUniform1f(b.knee, 0.9f); blur(b, s, glowA!!, 1f, 0f)
        glUniform1f(b.knee, 0f); blur(b, glowA!!, glowB!!, 0f, 1f)
        blur(b, glowB!!, wideA!!, 1f, 0f); blur(b, wideA!!, wideB!!, 0f, 1f)
        blur(b, wideB!!, wideA!!, 1.35f, 0f); blur(b, wideA!!, wideB!!, 0f, 1.35f)
        glBindTexture(GL_TEXTURE_2D, glowB!!.texture)
        glUseProgram(join!!.id)
        cover(halo!!)

        glUseProgram(whole!!.id); glUniform4fv(whole!!.params, PARAMS, full, 0)
        glBindFramebuffer(GL_FRAMEBUFFER, 0); glViewport(0, 0, w, h)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        if (tier.dust > 0 && look.dust && look.power != Power.STILL) {
            val d = dust!!
            glUseProgram(d.id); glUniform4fv(d.params, PARAMS, full, 0); glUniform4f(d.grain, minOf(w, h) / 330f, tier.dust.toFloat(), if (rig.pose.low) 0.735f else 0.5f, if (rig.pose.low) 0.29f else 0.885f)
            glEnable(GL_BLEND)
            glDrawArrays(GL_POINTS, 0, tier.dust)
            glDisable(GL_BLEND)
        }
        if (timed) { glEndQuery(ELAPSED); asked++ }
        if (due > 0L) EGLExt.eglPresentationTimeANDROID(display, surface, due)
        cpuMs = (System.nanoTime() - begun) / 1e6f
        return EGL14.eglSwapBuffers(display, surface)
    }

    /** Never waits for an answer: it picks up the ones that are ready, and does not ask again until there is room. */
    private fun clockStart(): Boolean {
        gpuMs = -1f
        if (timers.isEmpty()) return false
        if (answered < asked) {
            val q = timers[answered % timers.size]
            glGetQueryObjectuiv(q, GL_QUERY_RESULT_AVAILABLE, measure, 0)
            if (measure[0] != 0) {
                glGetQueryObjectuiv(q, GL_QUERY_RESULT, measure, 0)
                answered++
                val ms = (measure[0].toLong() and 0xffffffffL) / 1e6f
                glGetIntegerv(DISJOINT, measure, 0) // the chip changed its speed or was taken away in the middle: that one does not count
                if (measure[0] == 0 && ms > 0f && ms < 500f) gpuMs = ms
            }
        }
        if (!timing || asked - answered >= timers.size) return false
        glBeginQuery(ELAPSED, timers[asked % timers.size])
        return true
    }

    private fun problem(where: String) { val e = glGetError(); check(e == GL_NO_ERROR) { "$where: 0x${e.toString(16)}" } }

    private companion object {
        const val TAG = "LrHole"
        const val PARAMS = 20
        /** Long side of the glow: an eighth of a tall screen. */
        const val GLOW = 340
        /** Seconds that a copy of the matter goes round before starting again. */
        const val WIND = 26.0
        /** Everything that repeats fits a whole number of times in it (dust.vert, hole.frag). */
        const val HOUR = 3600.0
        /** Whole turns in an hour, too. */
        const val MOON = 2 * PI / HOUR * 6
        // the place of each texture
        const val LENS = 0; const val NOISE = 1; const val PLATE = 2; const val HALO = 3; const val SMALL = 4; const val FREE = 5; const val WIDE = 6
        // GL_EXT_disjoint_timer_query
        const val ELAPSED = 0x88BF; const val DISJOINT = 0x8FBB
    }
}
