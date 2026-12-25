package dev.absolutelr.mc.game

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import com.tungsten.fcl.game.sdl.SdlBridge
import com.tungsten.fclauncher.keycodes.FCLKeycodes
import dev.absolutelr.mc.App
import dev.absolutelr.mc.BuildConfig
import dev.absolutelr.mc.controls.ControlPainter
import dev.absolutelr.mc.core.controls.Act
import dev.absolutelr.mc.core.controls.Bindings
import dev.absolutelr.mc.core.controls.Book
import dev.absolutelr.mc.core.controls.GameInput
import dev.absolutelr.mc.core.controls.LatencyMeter
import dev.absolutelr.mc.core.controls.MoveStyle
import dev.absolutelr.mc.core.controls.Screen
import dev.absolutelr.mc.core.controls.TouchEngine
import dev.absolutelr.mc.core.controls.TouchHost
import dev.absolutelr.mc.core.controls.TouchStats
import org.libsdl.app.SDLActivity
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import kotlin.math.min

/**
 * The controls over the game: receives the fingers, hands them to [TouchEngine] and sends what comes out to Minecraft's process
 * through the engine's bridge. What a finger means is decided there; here is only what belongs to Android.
 *
 * The buttons are drawn again only when one changes. The thumb of the stick is a layer of its own that is moved without drawing.
 */
@SuppressLint("ViewConstructor")
class TouchControls(context: Context, private val instance: String) : FrameLayout(context), GameInput, TouchHost {
    private val app = App.get(context)
    private val dp = resources.displayMetrics.density
    private val main = Handler(Looper.getMainLooper())
    private val painter = ControlPainter(dp)
    private val engine = TouchEngine(this, this)
    private val meter = LatencyMeter()
    private var book: Book = app.controls.load()
    private var gameW = 1
    private var gameH = 1

    private val buttons = object : View(context) {
        override fun onDraw(c: Canvas) = painter.draw(c, engine)
    }
    private val knob = object : View(context) {
        override fun onDraw(c: Canvas) {
            val i = (0 until engine.count).firstOrNull { engine.act(it) == Act.MOVE } ?: return
            painter.drawKnob(c, width / 2f, height / 2f, width / 2f - 2 * dp, engine.opacity(i), engine.stickOn)
        }
    }
    private var knobSize = 0

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        addView(buttons, LayoutParams(-1, -1))
        addView(knob, LayoutParams(1, 1))
    }

    // ---- Profile ----

    val profile get() = book.current.name
    fun stats(): TouchStats? = meter.stats()

    /** The launcher may have changed them while the game was in the background. */
    fun reload() {
        val now = app.controls.load()
        if (now == book) return
        book = now
        place()
    }

    private fun place() {
        if (width == 0 || height == 0) return
        val cut = if (Build.VERSION.SDK_INT >= 30) rootWindowInsets?.getInsets(WindowInsets.Type.displayCutout()) else null
        val screen = Screen(width, height, dp, cut?.left ?: 0, cut?.top ?: 0, cut?.right ?: 0, cut?.bottom ?: 0)
        engine.setup(book.current, screen)
        painter.build(engine)
        knobSize = (painter.stickRadius * 0.86f).toInt()
        knob.layoutParams = LayoutParams(knobSize, knobSize)
        setHotbar()
        redraw()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w, h, oldw, oldh); post(::place) }
    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets { post(::place); return super.onApplyWindowInsets(insets) }

    private fun chooseProfile() {
        val names = book.layouts.map { it.name }.toTypedArray()
        AlertDialog.Builder(context, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Controles")
            .setSingleChoiceItems(names, book.layouts.indexOfFirst { it.id == book.active }) { d, i ->
                book = app.controls.update { it.use(book.layouts[i].id) }
                place()
                d.dismiss()
            }
            .setNegativeButton("Cerrar", null).show()
    }

    // ---- What the game says ----

    fun setGameSize(w: Int, h: Int) { gameW = w; gameH = h; setHotbar() }

    fun setGrabbed(playing: Boolean) {
        if (playing) readOptions() // the options menu, if it was open, has just been closed and saved
        engine.setPlaying(playing)
    }

    /** Keys and interface size, from the game's own file. Read again only when the file changed. */
    private var optionsAt = -1L
    private var guiScale = 0
    private fun readOptions() {
        val file = File(app.instances.gameDir(instance), "options.txt")
        val at = file.lastModified()
        if (at == optionsAt || at == 0L) return
        optionsAt = at
        val lines = runCatching { file.readLines() }.getOrNull() ?: return
        guiScale = lines.firstOrNull { it.startsWith("guiScale:") }?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
        engine.bind(Bindings.read(lines.asSequence()))
        setHotbar()
    }

    private fun setHotbar() {
        val auto = min(gameW / 320, gameH / 240).coerceAtLeast(1)
        val scale = if (guiScale == 0) auto else min(guiScale, auto)
        if (gameW > 1) engine.setHotbarUnit(scale.toFloat() * width / gameW)
    }

    fun releaseAll() = engine.releaseAll()

    fun tap(code: Int) { key(code, true); main.postDelayed({ key(code, false) }, TouchEngine.MIN_PRESS) }

    // ---- Fingers ----

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val start = System.nanoTime()
        val t = e.eventTime
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // Without this Android keeps the movements until the next frame of the interface.
                requestUnbufferedDispatch(e)
                engine.down(e.getPointerId(i), e.getX(i), e.getY(i), t)
            }
            MotionEvent.ACTION_MOVE -> for (p in 0 until e.pointerCount) engine.move(e.getPointerId(p), e.getX(p), e.getY(p), t)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> engine.up(e.getPointerId(i), t)
            MotionEvent.ACTION_CANCEL -> engine.releaseAll()
        }
        val end = System.nanoTime()
        meter.add(end - if (Build.VERSION.SDK_INT >= 34) e.eventTimeNanos else t * 1_000_000, end - start)
        return true
    }

    // ---- What comes out of the engine ----

    override fun key(code: Int, down: Boolean) {
        if (code == FCLKeycodes.KEY_LEFTSHIFT) CallbackBridge.holdingShift = down
        if (code == FCLKeycodes.KEY_LEFTCTRL) CallbackBridge.holdingCtrl = down
        CallbackBridge.sendKeyPress(code, CallbackBridge.getCurrentMods(), down)
        if (BuildConfig.DEBUG) android.util.Log.i("LR-input", (if (down) "+" else "-") + code)
    }

    override fun mouse(button: Int, down: Boolean) {
        CallbackBridge.sendMouseButton(button, down)
        if (BuildConfig.DEBUG) android.util.Log.i("LR-input", (if (down) "+" else "-") + "mouse$button")
    }
    override fun look(dx: Float, dy: Float) { val k = gameW.toFloat() / width; CallbackBridge.sendCursorDelta(dx * k, dy * k) }
    override fun cursor(x: Float, y: Float) = CallbackBridge.sendCursorPos(x * gameW / width, y * gameH / height)
    override fun scroll(steps: Float) = CallbackBridge.sendScroll(0.0, steps.toDouble())

    private val timers = Array(TouchEngine.TIMERS) { Runnable { engine.timer(it, SystemClock.uptimeMillis()) } }
    override fun after(timer: Int, ms: Long) { main.removeCallbacks(timers[timer]); main.postDelayed(timers[timer], ms) }
    override fun cancel(timer: Int) = main.removeCallbacks(timers[timer])

    override fun redraw() {
        buttons.invalidate()
        val stick = engine.playing && engine.layout.move != MoveStyle.DPAD && painter.stickRadius > 0
        knob.visibility = if (stick) VISIBLE else GONE
        if (stick) { knob(); knob.invalidate() }
    }

    override fun knob() {
        knob.translationX = (if (engine.stickOn) engine.knobX else painter.stickX) - knobSize / 2f
        knob.translationY = (if (engine.stickOn) engine.knobY else painter.stickY) - knobSize / 2f
    }

    override fun haptic(strong: Boolean) {
        if (engine.layout.haptics) performHapticFeedback(if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.VIRTUAL_KEY)
    }

    override fun special(act: Act) { if (act == Act.PROFILE) post(::chooseProfile) else if (act == Act.KEYBOARD) toggleKeyboard() }

    // ---- Keyboard ----

    private var keyboard = false

    private fun toggleKeyboard() {
        if (SdlBridge.sdlEnabled && SdlBridge.isSdlRenderActive()) {
            if (SDLActivity.isSDLEditKeyboardShown()) SDLActivity.disableSDLEditKeyboard() else SDLActivity.enableSDLEditKeyboard()
            return
        }
        val ime = context.getSystemService(InputMethodManager::class.java)
        keyboard = !keyboard
        if (keyboard) { requestFocus(); ime.showSoftInput(this, 0) } else ime.hideSoftInputFromWindow(windowToken, 0)
    }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(out: EditorInfo): InputConnection {
        // Without suggestions the keyboard sends each letter when it is pressed, which is how the game wants them.
        out.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        out.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_DONE
        return object : BaseInputConnection(this, false) {
            override fun commitText(t: CharSequence, cursor: Int): Boolean { t.forEach { CallbackBridge.sendChar(it, 0) }; return true }
            override fun deleteSurroundingText(before: Int, after: Int): Boolean { repeat(before) { tap(FCLKeycodes.KEY_BACKSPACE) }; return true }
            override fun performEditorAction(action: Int): Boolean { tap(FCLKeycodes.KEY_ENTER); return true }
            override fun sendKeyEvent(e: KeyEvent): Boolean {
                val code = when (e.keyCode) { KeyEvent.KEYCODE_DEL -> FCLKeycodes.KEY_BACKSPACE; KeyEvent.KEYCODE_ENTER -> FCLKeycodes.KEY_ENTER; else -> return super.sendKeyEvent(e) }
                if (e.action == KeyEvent.ACTION_DOWN) tap(code)
                return true
            }
        }
    }
}
