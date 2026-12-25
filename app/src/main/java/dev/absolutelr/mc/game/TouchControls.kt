package dev.absolutelr.mc.game

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.tungsten.fcl.game.sdl.SdlBridge
import com.tungsten.fclauncher.keycodes.FCLKeycodes
import com.tungsten.fclauncher.keycodes.LwjglGlfwKeycode
import dev.absolutelr.mc.App
import dev.absolutelr.mc.core.Settings
import org.libsdl.app.SDLActivity
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * On-screen controls. While playing: stick on the left, look on the right, tap to use or place, hold to break. In menus
 * the finger is the mouse and two fingers are the right button.
 *
 * It is one view that draws itself, and only when a button changes: moving the stick or the view does not redraw anything
 * but the knob.
 */
@SuppressLint("ViewConstructor")
class TouchControls(context: Context, private val settings: Settings) : View(context) {
    private val dp = resources.displayMetrics.density
    private val main = Handler(Looper.getMainLooper())
    private var grabbed = false
    private var gameW = 1
    private var gameH = 1

    private inner class Key(val label: String, val code: Int, val toggles: Boolean = false, val inMenus: Boolean = false, val action: (() -> Unit)? = null) {
        val box = RectF()
        var pointer = -1
        var on = false
    }

    private val jump = Key("▲", FCLKeycodes.KEY_SPACE)
    private val sneak = Key("▼", FCLKeycodes.KEY_LEFTSHIFT, toggles = true)
    private val inventory = Key("E", FCLKeycodes.KEY_E, inMenus = true)
    private val drop = Key("Q", FCLKeycodes.KEY_Q)
    private val view = Key("F5", FCLKeycodes.KEY_F5)
    private val debug = Key("F3", FCLKeycodes.KEY_F3)
    private val menu = Key("≡", FCLKeycodes.KEY_ESC, inMenus = true)
    private val text = Key("⌨", 0, inMenus = true) { toggleKeyboard() }
    private val keys = listOf(jump, sneak, inventory, drop, view, debug, menu, text)

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    fun setGameSize(w: Int, h: Int) { gameW = w; gameH = h }

    fun setGrabbed(value: Boolean) {
        if (grabbed == value) return
        releaseAll()
        grabbed = value
        if (value) guiScale = readScale()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val s = 52 * dp
        val gap = 10 * dp
        val edge = 24 * dp
        fun put(k: Key, cx: Float, cy: Float, size: Float = s) = k.box.set(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2)
        put(jump, w - edge - s / 2 - 8 * dp, h - edge - s * 1.6f, s * 1.25f)
        put(sneak, w - edge - s / 2 - 8 * dp, h - edge - s / 2)
        put(inventory, w - edge - s * 1.7f - gap, h - edge - s / 2)
        put(drop, w - edge - s * 1.7f - gap, h - edge - s * 1.6f, s * 0.8f)
        val top = edge / 2 + s * 0.35f
        val small = s * 0.7f
        put(menu, edge + small / 2, top, small)
        put(text, edge + small * 1.5f + gap, top, small)
        put(view, edge + small * 2.5f + gap * 2, top, small)
        put(debug, edge + small * 3.5f + gap * 3, top, small)
    }

    // ---- Drawing ----

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    override fun onDraw(c: Canvas) {
        val alpha = settings.controlsOpacity.coerceIn(10, 100) * 255 / 100
        for (k in keys) {
            if (!grabbed && !k.inMenus) continue
            fill.color = if (k.on || k.pointer >= 0) 0xFF3D5AE0.toInt() else 0xFF10182C.toInt()
            fill.alpha = if (k.on || k.pointer >= 0) alpha else alpha * 3 / 4
            c.drawRoundRect(k.box, 14 * dp, 14 * dp, fill)
            glyph.color = 0xFFE9EEFF.toInt()
            glyph.alpha = min(255, alpha + 60)
            glyph.textSize = k.box.height() * 0.36f
            c.drawText(k.label, k.box.centerX(), k.box.centerY() + glyph.textSize * 0.36f, glyph)
        }
        if (grabbed && stick >= 0) {
            fill.color = 0xFF10182C.toInt(); fill.alpha = alpha * 3 / 4
            c.drawCircle(stickX, stickY, STICK * dp, fill)
            fill.color = 0xFF3D5AE0.toInt(); fill.alpha = alpha
            c.drawCircle(knobX, knobY, 24 * dp, fill)
        }
    }

    // ---- Touch ----

    private var stick = -1
    private var stickX = 0f; private var stickY = 0f
    private var knobX = 0f; private var knobY = 0f
    private val held = HashSet<Int>()

    private var look = -1
    private var lookX = 0f; private var lookY = 0f
    private var travelled = 0f
    private var lookSince = 0L
    private var breaking = false
    private val startBreaking = Runnable {
        if (look >= 0 && travelled < SLOP * dp) {
            breaking = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            CallbackBridge.sendMouseButton(LEFT, true)
        }
    }

    private var mouse = -1
    private var mouseButton = LEFT
    private var mousePressed = false
    private val pressMouse = Runnable { mousePressed = true; CallbackBridge.sendMouseButton(mouseButton, true) }

    private fun releaseMouse() {
        main.removeCallbacks(pressMouse)
        if (mousePressed) CallbackBridge.sendMouseButton(mouseButton, false)
        mousePressed = false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> down(e.getPointerId(i), e.getX(i), e.getY(i))
            MotionEvent.ACTION_MOVE -> for (p in 0 until e.pointerCount) move(e.getPointerId(p), e.getX(p), e.getY(p))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(e.getPointerId(i))
            MotionEvent.ACTION_CANCEL -> releaseAll()
        }
        return true
    }

    private fun down(id: Int, x: Float, y: Float) {
        keys.firstOrNull { (grabbed || it.inMenus) && it.box.contains(x, y) }?.let { k ->
            k.pointer = id
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            when {
                k.action != null -> k.action.invoke()
                k.toggles -> { k.on = !k.on; key(k.code, k.on) }
                else -> key(k.code, true)
            }
            invalidate()
            return
        }
        if (!grabbed) {
            if (mouse >= 0) { // second finger: right button where the first one is
                releaseMouse()
                mouseButton = RIGHT
                pressMouse.run()
                return
            }
            mouse = id
            mouseButton = LEFT
            cursor(x, y)
            // The game reads the position once per frame: the click waits for it, or it lands where the finger was before.
            main.postDelayed(pressMouse, 34)
            return
        }
        hotbarSlot(x, y)?.let { tap(FCLKeycodes.KEY_1 + it); return }
        if (x < width * 0.42f && stick < 0) {
            stick = id; stickX = x; stickY = y; knobX = x; knobY = y
            invalidate()
        } else if (look < 0) {
            look = id; lookX = x; lookY = y; travelled = 0f; lookSince = System.nanoTime()
            main.postDelayed(startBreaking, 280)
        }
    }

    private fun move(id: Int, x: Float, y: Float) {
        when (id) {
            stick -> moveStick(x, y)
            look -> {
                val dx = x - lookX
                val dy = y - lookY
                travelled += hypot(dx, dy)
                lookX = x; lookY = y
                if (travelled > SLOP * dp && !breaking) main.removeCallbacks(startBreaking)
                val s = settings.lookSensitivity / 100f * gameW / width
                CallbackBridge.sendCursorDelta(dx * s, dy * s)
            }
            mouse -> cursor(x, y)
        }
    }

    private fun up(id: Int) {
        keys.firstOrNull { it.pointer == id }?.let { k ->
            k.pointer = -1
            if (k.action == null && !k.toggles) key(k.code, false)
            invalidate()
            return
        }
        when (id) {
            stick -> { stick = -1; walk(emptySet()); invalidate() }
            look -> {
                look = -1
                main.removeCallbacks(startBreaking)
                if (breaking) { breaking = false; CallbackBridge.sendMouseButton(LEFT, false) }
                else if (travelled < SLOP * dp && System.nanoTime() - lookSince < 250_000_000) click(RIGHT)
            }
            mouse -> {
                mouse = -1
                if (mousePressed) releaseMouse() else { // shorter than the wait: it still has to press before letting go
                    main.removeCallbacks(pressMouse)
                    click(mouseButton)
                }
            }
        }
    }

    private fun moveStick(x: Float, y: Float) {
        val r = STICK * dp
        val d = hypot(x - stickX, y - stickY)
        val k = if (d > r) r / d else 1f
        knobX = stickX + (x - stickX) * k
        knobY = stickY + (y - stickY) * k
        val nx = (x - stickX) / r
        val ny = (y - stickY) / r
        walk(buildSet {
            if (d < r * 0.28f) return@buildSet
            // Eight directions: a side counts from 22.5° on.
            if (ny < -0.38f * d / r) add(FCLKeycodes.KEY_W)
            if (ny > 0.38f * d / r) add(FCLKeycodes.KEY_S)
            if (nx < -0.38f * d / r) add(FCLKeycodes.KEY_A)
            if (nx > 0.38f * d / r) add(FCLKeycodes.KEY_D)
            if (ny < -1.15f && abs(nx) < 0.9f) add(FCLKeycodes.KEY_LEFTCTRL) // pushed past the ring: run
        })
        invalidate()
    }

    private fun walk(wanted: Set<Int>) {
        (held - wanted).forEach { key(it, false) }
        (wanted - held).forEach { key(it, true) }
        held.clear(); held.addAll(wanted)
    }

    private fun cursor(x: Float, y: Float) = CallbackBridge.sendCursorPos(x * gameW / width, y * gameH / height)

    private fun key(code: Int, down: Boolean) {
        if (code == FCLKeycodes.KEY_LEFTSHIFT) CallbackBridge.holdingShift = down
        if (code == FCLKeycodes.KEY_LEFTCTRL) CallbackBridge.holdingCtrl = down
        CallbackBridge.sendKeyPress(code, CallbackBridge.getCurrentMods(), down)
    }

    fun tap(code: Int) { key(code, true); main.postDelayed({ key(code, false) }, 40) }

    private fun click(button: Int) {
        CallbackBridge.sendMouseButton(button, true)
        main.postDelayed({ CallbackBridge.sendMouseButton(button, false) }, 40)
    }

    fun releaseAll() {
        main.removeCallbacks(startBreaking)
        walk(emptySet())
        keys.forEach { k -> if ((k.pointer >= 0 && k.action == null) || k.on) key(k.code, false); k.pointer = -1; k.on = false }
        if (breaking) CallbackBridge.sendMouseButton(LEFT, false)
        releaseMouse()
        breaking = false; stick = -1; look = -1; mouse = -1
        invalidate()
    }

    /** The game draws the hotbar 182×22 units wide at the bottom; a unit is the interface scale in game pixels. */
    private fun hotbarSlot(x: Float, y: Float): Int? {
        val auto = min(gameW / 320, gameH / 240).coerceAtLeast(1)
        val scale = guiScale.let { if (it == 0) auto else min(it, auto) }
        val gx = x * gameW / width - (gameW - 182 * scale) / 2f
        val gy = y * gameH / height
        if (gx < 0 || gx >= 182 * scale || gy < gameH - 22 * scale) return null
        return (gx / (182 * scale / 9f)).toInt().coerceIn(0, 8)
    }

    /** Read when the game takes the pointer: the options menu, if it was open, has just been closed and saved. */
    private var guiScale = 0
    private fun readScale(): Int {
        val id = (context as GameActivity).intent.getStringExtra(GameActivity.INSTANCE) ?: return 0
        val file = File(App.get(context).instances.gameDir(id), "options.txt")
        return runCatching { file.readLines().firstOrNull { it.startsWith("guiScale:") }?.substringAfter(':')?.trim()?.toInt() }.getOrNull() ?: 0
    }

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

    private companion object {
        const val STICK = 58
        val LEFT = LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT.toInt()
        val RIGHT = LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT.toInt()
        const val SLOP = 10
    }
}
