package dev.absolutelr.hole

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30.*
import android.util.Log
import android.view.Surface

/**
 * Draws the hole with OpenGL ES 3. Three kinds of work, by how often they are needed:
 *
 *  - once: the noise of the disk;
 *  - only when the composition moves: the path of light around the hole for every pixel (the expensive part), kept in textures;
 *  - every frame: matter, stars and glow, which are only texture reads.
 *
 * OpenGL and not Vulkan: one full-screen triangle per pass gains nothing from Vulkan's CPU savings. And not AGSL: it cannot
 * keep the paths of light between frames, nor draw at a lower resolution than the interface.
 *
 * Every method runs on the thread of [HoleView]. Born in LR Gaming (apps/gaming); here it learned tones, portrait screens and to
 * keep its context while the launcher is out of sight.
 */
internal class HoleRenderer(private val context: Context, private val glass: Boolean = false) {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var glContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var config: EGLConfig? = null

    private class Program(val id: Int) {
        private val places = HashMap<String, Int>()
        fun at(name: String) = places.getOrPut(name) { glGetUniformLocation(id, name) }
    }
    private class Target(val fbo: Int, val textures: IntArray, val w: Int, val h: Int)

    private var programs = emptyMap<String, Program>()
    private var noise = 0
    private var paths: Target? = null
    private var scene: Target? = null
    private var glow = emptyList<Target>()
    private var wide = emptyList<Target>()
    private var vao = 0
    private var width = 0
    private var height = 0
    private var light = GL_R11F_G11F_B10F

    // -1 = nothing pending; otherwise, next strip to redo with fine sampling
    private var strip = 0

    /** Returns false if this device cannot draw it; the interface then shows the still version. */
    fun start(window: Surface): Boolean = try {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        val want = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, if (glass) 8 else 0, EGL14.EGL_NONE)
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
        programs = emptyMap(); noise = 0; vao = 0; width = 0; height = 0; strip = 0; ready = false
        paths = null; scene = null; glow = emptyList(); wide = emptyList()
    }

    private fun prepare() {
        val ext = glGetString(GL_EXTENSIONS).orEmpty()
        light = when {
            ext.contains("GL_EXT_color_buffer_float") -> GL_R11F_G11F_B10F
            ext.contains("GL_EXT_color_buffer_half_float") -> GL_RGBA16F
            else -> error("no floating point targets")
        }
        fun text(name: String) = context.assets.open("hole/$name").bufferedReader().use { it.readText() }
        val quad = text("quad.vert")
        programs = mapOf(
            "noise" to link(quad, text("noise.frag")), "geo" to link(quad, text("geodesic.frag")), "scene" to link(quad, text("scene.frag")),
            "blur" to link(quad, text("blur.frag")), "final" to link(quad, text("final.frag")), "dust" to link(text("dust.vert"), text("dust.frag")),
        )
        val v = IntArray(1)
        glGenVertexArrays(1, v, 0); vao = v[0]; glBindVertexArray(vao)
        glDisable(GL_DEPTH_TEST); glDisable(GL_DITHER)
        noise = texture(512, 256, GL_RGBA8, GL_LINEAR, repeat = true, levels = 9)
        val f = framebuffer(intArrayOf(noise))
        glUseProgram(programs.getValue("noise").id)
        cover(f, 512, 256)
        glDeleteFramebuffers(1, intArrayOf(f), 0)
        glBindTexture(GL_TEXTURE_2D, noise); glGenerateMipmap(GL_TEXTURE_2D)
        problem("prepare")
    }

    private fun link(vertex: String, fragment: String): Program {
        fun compile(kind: Int, src: String): Int {
            val s = glCreateShader(kind)
            glShaderSource(s, src); glCompileShader(s)
            val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "shader: " + glGetShaderInfoLog(s) }
            return s
        }
        val a = compile(GL_VERTEX_SHADER, vertex)
        val b = compile(GL_FRAGMENT_SHADER, fragment)
        val p = glCreateProgram()
        glAttachShader(p, a); glAttachShader(p, b); glLinkProgram(p)
        val ok = IntArray(1); glGetProgramiv(p, GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "program: " + glGetProgramInfoLog(p) }
        glDeleteShader(a); glDeleteShader(b)
        return Program(p)
    }

    private fun texture(w: Int, h: Int, format: Int, filter: Int, repeat: Boolean = false, levels: Int = 1): Int {
        val t = IntArray(1)
        glGenTextures(1, t, 0); glBindTexture(GL_TEXTURE_2D, t[0])
        glTexStorage2D(GL_TEXTURE_2D, levels, format, w, h)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, if (levels > 1) GL_LINEAR_MIPMAP_LINEAR else filter)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter)
        val wrap = if (repeat) GL_REPEAT else GL_CLAMP_TO_EDGE
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrap); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrap)
        return t[0]
    }

    private fun framebuffer(textures: IntArray): Int {
        val f = IntArray(1)
        glGenFramebuffers(1, f, 0); glBindFramebuffer(GL_FRAMEBUFFER, f[0])
        textures.forEachIndexed { i, t -> glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + i, GL_TEXTURE_2D, t, 0) }
        glDrawBuffers(textures.size, IntArray(textures.size) { GL_COLOR_ATTACHMENT0 + it }, 0)
        val s = glCheckFramebufferStatus(GL_FRAMEBUFFER)
        check(s == GL_FRAMEBUFFER_COMPLETE) { "framebuffer 0x${s.toString(16)}" }
        return f[0]
    }

    private fun target(w: Int, h: Int, filter: Int, vararg formats: Int): Target {
        val t = IntArray(formats.size) { texture(w, h, formats[it], filter) }
        return Target(framebuffer(t), t, w, h)
    }

    private fun release(t: Target?) { if (t != null) { glDeleteFramebuffers(1, intArrayOf(t.fbo), 0); glDeleteTextures(t.textures.size, t.textures, 0) } }

    private fun freeTargets() {
        release(paths); release(scene); (glow + wide).forEach(::release)
        paths = null; scene = null; glow = emptyList(); wide = emptyList()
    }

    private fun resize(w: Int, h: Int) {
        freeTargets()
        width = w; height = h
        paths = target(w, h, GL_NEAREST, GL_RGBA16F, if (light == GL_RGBA16F) GL_RGBA16F else GL_RG16F, GL_RGBA8)
        // the coverage is also read enlarged, by the glow
        glBindTexture(GL_TEXTURE_2D, paths!!.textures[2])
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        scene = target(w, h, GL_LINEAR, light)
        glow = List(2) { target(maxOf(w / 4, 1), maxOf(h / 4, 1), GL_LINEAR, light) }
        wide = List(2) { target(maxOf(w / 16, 1), maxOf(h / 16, 1), GL_LINEAR, light) }
        strip = 0
        problem("resize")
    }

    private fun cover(fbo: Int, w: Int, h: Int) { glBindFramebuffer(GL_FRAMEBUFFER, fbo); glViewport(0, 0, w, h); glDrawArrays(GL_TRIANGLES, 0, 3) }

    private fun bind(p: Program, vararg textures: Pair<String, Int>) = textures.forEachIndexed { i, (name, t) ->
        glActiveTexture(GL_TEXTURE0 + i); glBindTexture(GL_TEXTURE_2D, t); glUniform1i(p.at(name), i)
    }

    private fun Program.f(name: String, v: Float) = glUniform1f(at(name), v)
    private fun Program.f(name: String, x: Float, y: Float) = glUniform2f(at(name), x, y)
    private fun Program.f(name: String, v: FloatArray) = glUniform3f(at(name), v[0], v[1], v[2])

    /** Draws one frame of [w]×[h] pixels. Returns false if the surface or the context is gone. */
    fun draw(rig: Rig, look: HoleLook, w: Int, h: Int, tier: Tier): Boolean {
        if (surface == EGL14.EGL_NO_SURFACE || w <= 0 || h <= 0) return false
        val begun = System.nanoTime()
        val fresh = w != width || h != height
        if (fresh) resize(w, h)
        val pose = rig.pose
        val cx = pose.cx * w
        val cy = (1f - pose.cy) * h
        val unit = pose.shadow * h / 2.598f // the shadow of a hole is 2.6 times its horizon
        light(rig, tier, fresh, cx, cy, unit, w, h)
        if (glass && !ready) { // still working out where the light goes: nothing to see yet, and hardly anything to do
            glBindFramebuffer(GL_FRAMEBUFFER, 0); glViewport(0, 0, w, h); glClearColor(0f, 0f, 0f, 0f); glClear(GL_COLOR_BUFFER_BIT)
            return hand(begun)
        }

        val p = paths!!
        val s = scene!!
        glDisable(GL_BLEND)
        programs.getValue("scene").run {
            glUseProgram(id)
            f("uTime", rig.time); f("uSpin", rig.spin); f("uEnergy", rig.energy); f("uShift", 0f); f("uWave", rig.wave); f("uReveal", rig.reveal)
            f("uOuter", pose.outer); f("uElev", pose.elev); f("uSkyGain", if (look.stars) pose.sky else 0f)
            val t = look.tone
            f("uCold", t.cold); f("uMid", t.mid); f("uHot", t.hot); f("uWhite", t.white); f("uRing", t.ring); f("uNebula", t.nebula)
            bind(this, "uHits" to p.textures[0], "uSky" to p.textures[1], "uCover" to p.textures[2], "uNoise" to noise)
        }
        glBindFramebuffer(GL_FRAMEBUFFER, s.fbo)
        glInvalidateFramebuffer(GL_FRAMEBUFFER, 1, intArrayOf(GL_COLOR_ATTACHMENT0), 0)
        cover(s.fbo, w, h)
        if (tier.dust > 0 && look.dust && look.power != Power.STILL) programs.getValue("dust").run {
            glUseProgram(id)
            f("uRes", w.toFloat(), h.toFloat()); f("uCenter", cx, cy); f("uScale", unit); f("uRoll", pose.roll); f("uElev", pose.elev); f("uTime", rig.time); f("uEnergy", rig.energy); f("uSize", minOf(w, h) / 330f)
            glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE)
            glDrawArrays(GL_POINTS, 0, tier.dust)
            glDisable(GL_BLEND)
        }
        blur(s.textures[0], glow[0], 1f, 0f, 0.9f); blur(glow[0].textures[0], glow[1], 0f, 1f)
        blur(glow[1].textures[0], wide[0], 1f, 0f); blur(wide[0].textures[0], wide[1], 0f, 1f)
        blur(wide[1].textures[0], wide[0], 1.35f, 0f); blur(wide[0].textures[0], wide[1], 0f, 1.35f)
        programs.getValue("final").run {
            glUseProgram(id)
            f("uGlass", if (glass) look.intensity.coerceIn(0.001f, 1f) else 0f); f("uGain", pose.gain * (if (glass) 1f else look.intensity) * rig.breath); f("uBlack", rig.black); f("uReach", pose.reach)
            glUniform3f(at("uZoom"), pose.cx, 1f - pose.cy, rig.zoom)
            glUniform4f(at("uShade"), pose.left, pose.right, pose.top, pose.bottom)
            bind(this, "uScene" to s.textures[0], "uGlow" to glow[1].textures[0], "uWide" to wide[1].textures[0], "uCover" to p.textures[2])
        }
        // the last pass covers the canvas that there is, whatever its size: it belongs to whoever shows it, and it can change without a word
        val cw = side(EGL14.EGL_WIDTH, w)
        val ch = side(EGL14.EGL_HEIGHT, h)
        if (cw != canvasW || ch != canvasH) { canvasW = cw; canvasH = ch; Log.i(TAG, "canvas $cw×$ch for a picture of $w×$h") }
        cover(0, cw, ch)
        return hand(begun)
    }

    private val measure = IntArray(1)
    private var canvasW = 0
    private var canvasH = 0
    private fun side(which: Int, otherwise: Int) = if (EGL14.eglQuerySurface(display, surface, which, measure, 0) && measure[0] > 0) measure[0] else otherwise

    /** What the last frame took, drawn and finished, in ms. Only known inside an interface; 0 = not measured. */
    var cost = 0f; private set

    /**
     * Gives the frame to whoever shows it. Inside an interface, only once it is really finished: handed over before, the
     * interface would have to wait for it in the middle of its own frame, and it is the one that must never be late.
     */
    private fun hand(begun: Long): Boolean {
        if (glass) {
            val done = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
            glClientWaitSync(done, GL_SYNC_FLUSH_COMMANDS_BIT, 400_000_000L)
            glDeleteSync(done)
            cost = (System.nanoTime() - begun) / 1e6f
        }
        return EGL14.eglSwapBuffers(display, surface)
    }

    /**
     * The paths of light. While the hole travels, one sample per pixel in every frame; when it stops, the same picture is
     * refined strip by strip over the next frames, so that no single frame pays for all of it.
     */
    private fun light(rig: Rig, tier: Tier, fresh: Boolean, cx: Float, cy: Float, unit: Float, w: Int, h: Int) {
        if (fresh) ready = false
        // little by little from the beginning, or a first picture at once and then finer
        val moving = rig.moved || (fresh && (!glass || eager))
        val strips = if (glass) STRIPS * 2 else STRIPS
        if (moving || fresh) strip = 0
        if (!moving && strip >= strips) return
        val pose = rig.pose
        programs.getValue("geo").run {
            glUseProgram(id)
            f("uRes", w.toFloat(), h.toFloat()); f("uCenter", cx, cy); f("uScale", unit); f("uElev", pose.elev); f("uRoll", pose.roll); f("uOuter", pose.outer)
            glUniform1i(at("uSteps"), if (moving) minOf(tier.steps, 110) else tier.steps + 60)
            glUniform1i(at("uSamples"), if (moving) 1 else tier.samples)
        }
        glDisable(GL_BLEND)
        if (!moving) {
            glEnable(GL_SCISSOR_TEST)
            val top = h * strip / strips
            glScissor(0, top, w, h * (strip + 1) / strips - top)
            strip++
        }
        cover(paths!!.fbo, w, h)
        glDisable(GL_SCISSOR_TEST)
        if (moving || strip >= strips) ready = true
    }

    /** Somebody is already looking: with a new size, everything at once instead of a hole that vanishes for a moment. */
    var eager = false

    /** Every pixel knows where its light comes from. */
    var ready = false; private set

    /** True when the picture is as good as it is going to get: the still mode can stop here. */
    val refined: Boolean get() = strip >= if (glass) STRIPS * 2 else STRIPS

    private fun blur(from: Int, to: Target, x: Float, y: Float, knee: Float = 0f) = programs.getValue("blur").run {
        glUseProgram(id)
        f("uStep", x / to.w, y / to.h); f("uKnee", knee)
        bind(this, "uTex" to from)
        cover(to.fbo, to.w, to.h)
    }

    private fun problem(where: String) { val e = glGetError(); check(e == GL_NO_ERROR) { "$where: 0x${e.toString(16)}" } }

    private companion object { const val TAG = "LrHole"; const val STRIPS = 10 }
}
