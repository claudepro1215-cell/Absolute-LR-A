package dev.absolutelr.mc.game

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.annotation.Keep
import com.tungsten.fcl.game.sdl.SdlBridge
import com.tungsten.fclauncher.keycodes.EfficientAndroidLWJGLKeycode
import com.tungsten.fclauncher.keycodes.FCLKeycodes
import com.tungsten.fclauncher.keycodes.LwjglGlfwKeycode
import dev.absolutelr.mc.App
import dev.absolutelr.mc.BuildConfig
import dev.absolutelr.mc.activePacks
import dev.absolutelr.mc.core.JvmPolicy
import dev.absolutelr.mc.core.LaunchPlanner
import dev.absolutelr.mc.core.LaunchRequest
import dev.absolutelr.mc.core.Loader
import dev.absolutelr.mc.core.Milestones
import dev.absolutelr.mc.core.Player
import dev.absolutelr.mc.core.SessionMeta
import dev.absolutelr.mc.core.SurfaceMode
import dev.absolutelr.mc.engine.GameLauncher
import dev.absolutelr.mc.engine.PerfRecorder
import dev.absolutelr.mc.ui.MainActivity
import org.libsdl.app.SDLActivity
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import java.io.Writer
import java.util.Locale
import java.util.TimeZone

/** The game. Lives in :game, starts Java once and ends with it. */
class GameActivity : Activity(), GameLauncher.Listener {
    private lateinit var container: FrameLayout
    private lateinit var status: TextView
    private lateinit var controls: TouchControls
    private val main = Handler(Looper.getMainLooper())
    private var launcher: GameLauncher? = null
    @Volatile private var recorder: PerfRecorder? = null
    private var log: Writer? = null
    private var gameWidth = 0
    private var gameHeight = 0

    private val instance by lazy { App.get(this).instances[intent.getStringExtra(INSTANCE)!!]!! }
    private val sessionId by lazy { intent.getStringExtra(SESSION)!! }
    private val sessionDir by lazy { App.get(this).sessions.dir(sessionId) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android brought the screen back after the process died: there is no game to go back to.
        if (savedInstanceState != null) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 30) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        container = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        status = TextView(this).apply {
            setTextColor(0xFF8E9AB8.toInt()); textSize = 14f; text = "Preparando Java"
            layoutParams = FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)
        }
        controls = TouchControls(this, App.get(this).settings.load())
        container.addView(renderView(), FrameLayout.LayoutParams(-1, -1))
        container.addView(status)
        container.addView(controls, FrameLayout.LayoutParams(-1, -1))
        setContentView(container)
        hideBars()
    }

    // ---- Screen ----

    private fun renderView(): View = when (instance.surface) {
        SurfaceMode.SURFACE -> SurfaceView(this).apply {
            holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(h: SurfaceHolder) = Unit
                override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hh: Int) {
                    val (gw, gh) = scaled(this@apply.width, this@apply.height)
                    if (w != gw || hh != gh) { h.setFixedSize(gw, gh); return } // comes back with the asked size
                    onSurface(h.surface, gw, gh)
                }
                override fun surfaceDestroyed(h: SurfaceHolder) { launcher?.surfaceLost() }
            })
        }
        SurfaceMode.TEXTURE -> TextureView(this).apply {
            isOpaque = true
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                private var surface: Surface? = null
                override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) {
                    val (gw, gh) = scaled(w, h)
                    t.setDefaultBufferSize(gw, gh)
                    surface = Surface(t).also { onSurface(it, gw, gh) }
                }
                override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) {
                    val (gw, gh) = scaled(w, h)
                    t.setDefaultBufferSize(gw, gh)
                    setSize(gw, gh)
                    launcher?.resized(gw, gh)
                }
                override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { launcher?.surfaceLost(); return true }
                override fun onSurfaceTextureUpdated(t: SurfaceTexture) = Unit
            }
        }
    }

    private fun scaled(w: Int, h: Int): Pair<Int, Int> = (w * instance.scalePercent / 100 and 1.inv()) to (h * instance.scalePercent / 100 and 1.inv())

    private fun setSize(w: Int, h: Int) {
        gameWidth = w; gameHeight = h
        controls.setGameSize(w, h)
    }

    private fun onSurface(surface: Surface, w: Int, h: Int) {
        setSize(w, h)
        askForSpeed(surface)
        val running = launcher
        if (running != null) running.surfaceReplaced(surface, container, w, h) else begin(surface, w, h)
    }

    /** Asks for the fastest mode of the screen: HyperOS drops games to 60 Hz when nobody does. */
    private fun askForSpeed(surface: Surface) {
        val display = if (Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
        val now = display?.mode ?: return
        val best = display.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxBy { it.refreshRate }
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
        if (Build.VERSION.SDK_INT >= 31) surface.setFrameRate(best.refreshRate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT, Surface.CHANGE_FRAME_RATE_ALWAYS)
    }

    // ---- Start and end ----

    private fun begin(surface: Surface, w: Int, h: Int) {
        val app = App.get(this)
        val gameDir = app.instances.gameDir(instance.id).apply { mkdirs() }
        sessionDir.mkdirs()
        log = File(sessionDir, "log.txt").bufferedWriter()
        try {
            val version = app.installer.load(instance)
            val account = app.account.load()
            val player = account?.let { Player.Account(it.name, it.uuid, it.minecraftToken) } ?: Player.Demo
            val heap = instance.heapMb ?: JvmPolicy.heapMb(app.device(), instance.loader != Loader.VANILLA)
            val plan = LaunchPlanner.plan(
                LaunchRequest(
                    instance, version, gameDir, sessionDir, player, heap, w, h, Locale.getDefault().language, Locale.getDefault().country, TimeZone.getDefault().id,
                    intent.getStringExtra(WORLD),
                ),
                app.runtimes.paths, app.paths,
            )
            File(app.runtimes.paths.cache, "cds").mkdirs()
            recorder = PerfRecorder(
                this, sessionDir,
                SessionMeta(
                    sessionId, System.currentTimeMillis(), instance, plan.renderer, plan.java, heap, w, h, "${Build.MANUFACTURER} ${Build.MODEL}",
                    Build.VERSION.RELEASE, "${BuildConfig.VERSION_NAME} ${BuildConfig.COMMIT.take(7)}", player is Player.Demo, activePacks(gameDir),
                ),
            ).also { it.start(); it.milestone("jvmStart") }
            launcher = GameLauncher(this, plan, app.runtimes.paths, gameDir, this).also { it.start(surface, container, w, h) }
            main.postDelayed(::watchFirstFrame, 300)
        } catch (e: Exception) {
            onLogLine("Absolute LR: $e")
            onGameEnded(-1)
            finish()
        }
    }

    private fun watchFirstFrame() {
        val seen = recorder?.meta?.milestones.orEmpty()
        if ("firstFrame" in seen) { status.visibility = View.GONE; return }
        status.text = if ("bootstrap" in seen) "Abriendo Minecraft" else "Preparando Java"
        main.postDelayed(::watchFirstFrame, 300)
    }

    override fun onLogLine(line: String) {
        Milestones.of(line)?.let { recorder?.milestone(it) }
        Milestones.graphicsOf(line)?.let { recorder?.graphics(it) }
        log?.apply { write(line); write("\n"); flush() }
        if (BuildConfig.DEBUG) android.util.Log.i("LR-game", line)
    }

    override fun onGrabChanged(grabbed: Boolean) = main.post { controls.setGrabbed(grabbed) }.let { }

    override fun onGameEnded(code: Int) {
        recorder?.finish(code)
        log?.close()
        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.ENDED_SESSION, sessionId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    // ---- Window ----

    private fun hideBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply {
                hide(WindowInsets.Type.systemBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else @Suppress("DEPRECATION") {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
        if (launcher == null) return
        CallbackBridge.nativeSetWindowAttrib(LwjglGlfwKeycode.GLFW_FOCUSED, if (hasFocus) 1 else 0)
        if (!hasFocus) { controls.releaseAll(); CallbackBridge.resetInputState() }
    }

    private fun setActive(active: Boolean) {
        if (launcher == null) return
        CallbackBridge.nativeSetWindowAttrib(LwjglGlfwKeycode.GLFW_FOCUSED, if (active) 1 else 0)
        CallbackBridge.nativeSetWindowAttrib(LwjglGlfwKeycode.GLFW_HOVERED, if (active) 1 else 0)
        if (SdlBridge.sdlEnabled) SDLActivity.nativeFocusChanged(active)
    }

    override fun onPause() { setActive(false); super.onPause() }
    override fun onResume() { super.onResume(); setActive(true) }

    /** SDL asks for the orientation of its window and may ask for portrait. */
    @SuppressLint("SourceLockedOrientationActivity")
    override fun setRequestedOrientation(requested: Int) = super.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (launcher == null) return super.dispatchKeyEvent(event)
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return super.dispatchKeyEvent(event)
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) controls.tap(FCLKeycodes.KEY_ESC)
            return true
        }
        val index = EfficientAndroidLWJGLKeycode.getIndexByKey(event.keyCode)
        if (index < 0 || !EfficientAndroidLWJGLKeycode.containsIndex(index)) return super.dispatchKeyEvent(event)
        EfficientAndroidLWJGLKeycode.execKey(event, index)
        return true
    }

    /** SDL looks this up by name on the activity to show its message boxes. */
    @Keep
    @Suppress("unused")
    fun messageboxShowMessageBox(flags: Int, title: String?, message: String?, buttonFlags: IntArray, buttonIds: IntArray, buttonTexts: Array<String>, colors: IntArray?): Int =
        SDLActivity.messageboxShowMessageBox(this, flags, title, message, buttonFlags, buttonIds, buttonTexts, colors)

    companion object {
        const val INSTANCE = "instance"
        const val SESSION = "session"
        const val WORLD = "world"
        fun intent(context: android.content.Context, instance: String, session: String): Intent = Intent(context, GameActivity::class.java).putExtra(INSTANCE, instance).putExtra(SESSION, session)
    }
}
