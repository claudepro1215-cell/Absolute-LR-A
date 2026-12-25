package dev.absolutelr.mc.core.controls

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** Where the actions go: the game, or the screen of the editor when trying a profile. */
interface GameInput {
    fun key(code: Int, down: Boolean)
    fun mouse(button: Int, down: Boolean)

    /** Relative movement of the view, in pixels of the screen, already multiplied by the sensitivity. */
    fun look(dx: Float, dy: Float)

    /** The pointer of the menus, in pixels of the screen. */
    fun cursor(x: Float, y: Float)
    fun scroll(steps: Float)
}

/** What the engine needs from the view that owns it. */
interface TouchHost {
    fun after(timer: Int, ms: Long)
    fun cancel(timer: Int)
    /** A button or an arrow changed how it looks. */
    fun redraw()

    /** Only the thumb of the stick moved: [TouchEngine.knobX] and [TouchEngine.knobY]. */
    fun knob()
    fun haptic(strong: Boolean)

    /** Keyboard and profiles: things that are not keys of the game. */
    fun special(act: Act)
}

/**
 * Turns fingers into keys, buttons and movements of the mouse. It knows nothing of Android, so every case can be tested.
 *
 * Two rules hold everything together:
 * - A key is down while someone holds it. Each hold is counted, so two controls can share a key and neither lets go for the other.
 * - Nothing goes down without an owner, and [releaseAll] empties the owners. That is what leaves no key stuck when the screen
 *   changes, a call comes in or the profile is switched.
 *
 * It does not allocate while playing: fingers, holds and timers live in fixed arrays.
 */
class TouchEngine(private val out: GameInput, private val host: TouchHost) {
    // ---- Setup ----

    var layout: Layout = Presets.of(Preset.CLASSIC); private set
    private var items: Array<Item> = emptyArray()
    private var xs = FloatArray(0); private var ys = FloatArray(0); private var rs = FloatArray(0)
    private var move = -1
    private var screen = Screen(1, 1, 1f)
    private var bindings = Bindings.defaults
    var playing = false; private set

    /** How big the game's own interface is, to know where it draws the hotbar. [unit] is one of its units in screen pixels. */
    private var unit = 0f

    fun setup(layout: Layout, screen: Screen) {
        releaseAll()
        this.layout = layout
        this.screen = screen
        items = layout.items.filter { it.visible }.toTypedArray()
        xs = FloatArray(items.size) { Placer.x(items[it], layout, screen) }
        ys = FloatArray(items.size) { Placer.y(items[it], layout, screen) }
        rs = FloatArray(items.size) { Placer.radius(items[it], layout, screen) }
        fingerOf = IntArray(items.size) { -1 }
        locked = BooleanArray(items.size)
        move = items.indexOfFirst { it.act == Act.MOVE }
        slop = 10f * screen.density
        host.redraw()
    }

    fun bind(b: Bindings) { if (b !== bindings) { releaseAll(); bindings = b } }

    /** The game took the pointer (playing) or gave it back (a menu is open). */
    fun setPlaying(value: Boolean) {
        if (playing == value) return
        releaseAll()
        playing = value
        host.redraw()
    }

    fun setHotbarUnit(pixels: Float) { unit = pixels }

    // ---- For drawing ----

    val count get() = items.size
    fun act(i: Int) = items[i].act
    fun x(i: Int) = xs[i]
    fun y(i: Int) = ys[i]
    fun r(i: Int) = rs[i]
    fun opacity(i: Int) = items[i].opacity * layout.opacity
    fun shown(i: Int) = items[i].act.shows(playing)
    fun pressed(i: Int) = fingerOf[i] >= 0
    fun locked(i: Int) = locked[i]
    var stickX = 0f; private set
    var stickY = 0f; private set
    var knobX = 0f; private set
    var knobY = 0f; private set
    val stickOn get() = moveFinger >= 0

    /** Bits of the directions being walked, for the D-pad: 1 forward, 2 back, 4 left, 8 right. */
    var walking = 0; private set
    val padCentre get() = padSneaks

    // ---- Holds ----

    private val holds = IntArray(256)
    private val downAt = LongArray(256)
    private val pendCode = IntArray(24)
    private val pendAt = LongArray(24)
    private var pending = 0
    private var now = 0L

    /** Mouse buttons live at the end of the same table. */
    private fun slot(code: Int) = if (Bindings.isMouse(code)) 240 + Bindings.mouseButton(code) else code

    private fun send(code: Int, down: Boolean) = if (Bindings.isMouse(code)) out.mouse(Bindings.mouseButton(code), down) else out.key(code, down)

    private fun hold(code: Int) {
        if (code == Bindings.NONE) return
        val s = slot(code)
        // Pressed again before its delayed release: the game has to see it go up first, or it would be one long press.
        for (i in 0 until pending) if (pendCode[i] == code) { drop(i); lift(code); break }
        if (holds[s]++ == 0) { downAt[s] = now; send(code, true) }
    }

    private fun lift(code: Int) {
        val s = slot(code)
        if (holds[s] == 0) return
        if (--holds[s] == 0) send(code, false)
    }

    /** The game looks at the keys twenty times a second: one that goes down and up between two looks was never pressed. */
    private fun release(code: Int) {
        if (code == Bindings.NONE) return
        val left = downAt[slot(code)] + MIN_PRESS - now
        if (left <= 0 || pending == pendCode.size) { lift(code); return }
        pendCode[pending] = code; pendAt[pending] = now + left; pending++
        schedule()
    }

    private fun pulse(code: Int) { hold(code); release(code) }

    private fun drop(i: Int) { pending--; pendCode[i] = pendCode[pending]; pendAt[i] = pendAt[pending] }

    private fun schedule() {
        if (pending == 0) { host.cancel(RELEASE); return }
        var first = Long.MAX_VALUE
        for (i in 0 until pending) first = min(first, pendAt[i])
        host.after(RELEASE, (first - now).coerceAtLeast(1))
    }

    private fun flush() {
        var i = 0
        while (i < pending) if (pendAt[i] <= now) { val c = pendCode[i]; drop(i); lift(c) } else i++
        schedule()
    }

    /** Keys and mouse buttons that the game believes are down. Zero means nothing can be stuck. */
    fun heldCount(): Int = holds.count { it > 0 }

    // ---- Fingers ----

    private val ids = IntArray(FINGERS) { -1 }
    private val roles = IntArray(FINGERS)
    private val which = IntArray(FINGERS) // item or slot, by role
    private val fx = FloatArray(FINGERS); private val fy = FloatArray(FINGERS)
    private val gone = FloatArray(FINGERS) // how far it has travelled
    private val since = LongArray(FINGERS)
    private var fingerOf = IntArray(0)
    private var locked = BooleanArray(0)
    private var slop = 10f

    private var moveFinger = -1
    private var padSneaks = false
    private var running = false
    private var lookFinger = -1
    private var breaking = false
    private var hotFinger = -1
    private var mouseFinger = -1
    private var second = -1
    private var mouseCode = Bindings.NONE
    private var scrolling = false

    private fun find(id: Int): Int { for (i in 0 until FINGERS) if (ids[i] == id) return i; return -1 }

    fun down(id: Int, x: Float, y: Float, time: Long) {
        now = time
        val f = find(-1)
        if (f < 0) return
        ids[f] = id; fx[f] = x; fy[f] = y; gone[f] = 0f; since[f] = time; roles[f] = IDLE
        val i = hit(x, y)
        if (i >= 0) { roles[f] = BUTTON; which[f] = i; press(i, f); return }
        if (!playing) { menuDown(f, x, y); return }
        val s = hotbar(x, y)
        if (s >= 0 && hotFinger < 0) {
            roles[f] = HOTBAR; which[f] = s; hotFinger = f
            pulse(bindings[slots[s]]); host.haptic(false)
            if (layout.dropByHolding) host.after(DROP_STACK, DROP_MS)
            return
        }
        if (moveFinger < 0 && startsMove(x, y)) {
            roles[f] = WALK; moveFinger = f
            if (layout.move == MoveStyle.FREE_STICK) { stickX = x; stickY = y } else { stickX = xs[move]; stickY = ys[move] }
            walk(x, y)
            host.redraw()
            return
        }
        if (lookFinger < 0) {
            roles[f] = LOOK; lookFinger = f
            if (layout.aim == Aim.TAP) host.after(BREAK, layout.holdMs.toLong())
        }
    }

    fun move(id: Int, x: Float, y: Float, time: Long) {
        val f = find(id)
        if (f < 0) return
        val dx = x - fx[f]; val dy = y - fy[f]
        if (dx == 0f && dy == 0f) return
        now = time
        fx[f] = x; fy[f] = y
        gone[f] += hypot(dx, dy)
        when (roles[f]) {
            WALK -> walk(x, y)
            LOOK -> {
                if (gone[f] > slop && !breaking) host.cancel(BREAK)
                turn(dx, dy)
            }
            BUTTON -> if (playing && layout.lookFromButtons && gone[f] > slop * 1.5f && turns(items[which[f]].act)) turn(dx, dy)
            HOTBAR -> {
                val s = hotbar(x, y)
                if (s >= 0 && s != which[f]) { which[f] = s; pulse(bindings[slots[s]]); host.haptic(false); if (layout.dropByHolding) host.after(DROP_STACK, DROP_MS) }
                else if (s < 0) host.cancel(DROP_STACK)
            }
            MOUSE -> if (second < 0) out.cursor(x, y)
            MOUSE2 -> scrollBy(f, dy)
        }
    }

    fun up(id: Int, time: Long) {
        val f = find(id)
        if (f < 0) return
        now = time
        ids[f] = -1
        when (roles[f]) {
            BUTTON -> letGo(which[f], f)
            WALK -> stopWalking()
            LOOK -> {
                lookFinger = -1
                host.cancel(BREAK)
                if (breaking) { breaking = false; release(bindings[GameKey.ATTACK]) }
                else if (layout.aim == Aim.TAP && gone[f] <= slop && time - since[f] < layout.holdMs) pulse(bindings[GameKey.USE])
            }
            HOTBAR -> { hotFinger = -1; host.cancel(DROP_STACK) }
            MOUSE -> menuUp()
            MOUSE2 -> secondUp(f, time)
        }
        roles[f] = IDLE
    }

    fun timer(what: Int, time: Long) {
        now = time
        when (what) {
            RELEASE -> flush()
            BREAK -> if (lookFinger >= 0 && !breaking && gone[lookFinger] <= slop) { breaking = true; hold(bindings[GameKey.ATTACK]); host.haptic(true) }
            DROP_STACK -> if (hotFinger >= 0) { // Control and drop: the whole stack
                hold(Bindings.CONTROL); pulse(bindings[GameKey.DROP]); release(Bindings.CONTROL)
                host.haptic(true)
            }
            CLICK -> if (mouseFinger >= 0 && mouseCode == Bindings.NONE) { mouseCode = LEFT; hold(LEFT) }
            RIGHT_HOLD -> if (second >= 0 && !scrolling && mouseCode == Bindings.NONE) { mouseCode = RIGHT; hold(RIGHT); host.haptic(false) }
        }
    }

    /** Everything up, now. Fingers that are still on the screen count for nothing until they are lifted. */
    fun releaseAll() {
        for (t in 0 until TIMERS) host.cancel(t)
        pending = 0
        for (s in holds.indices) if (holds[s] > 0) { holds[s] = 0; send(if (s >= 240) Bindings.mouse(s - 240) else s, false) }
        for (f in 0 until FINGERS) { roles[f] = IDLE; ids[f] = -1 }
        fingerOf.fill(-1); locked.fill(false)
        moveFinger = -1; padSneaks = false; running = false; walking = 0
        lookFinger = -1; breaking = false; hotFinger = -1
        mouseFinger = -1; second = -1; mouseCode = Bindings.NONE; scrolling = false
        host.redraw()
    }

    // ---- Buttons ----

    /** The closest one, measured in its own size, with a little margin: fingers are thicker than drawings. */
    private fun hit(x: Float, y: Float): Int {
        var best = -1
        var distance = 1f
        for (i in items.indices) {
            if (i == move || !shown(i)) continue
            val d = hypot(x - xs[i], y - ys[i]) / (rs[i] + MARGIN * screen.density)
            if (d < distance) { distance = d; best = i }
        }
        return best
    }

    private fun turns(a: Act) = a == Act.ATTACK || a == Act.USE || a == Act.JUMP || a == Act.SNEAK

    private fun code(a: Act): Int = when (a) {
        Act.JUMP -> bindings[GameKey.JUMP]
        Act.SNEAK -> bindings[GameKey.SNEAK]
        Act.SPRINT -> bindings[GameKey.SPRINT]
        Act.ATTACK -> bindings[GameKey.ATTACK]
        Act.USE -> bindings[GameKey.USE]
        Act.INVENTORY -> bindings[GameKey.INVENTORY]
        Act.DROP -> bindings[GameKey.DROP]
        Act.SWAP -> bindings[GameKey.SWAP]
        Act.PICK -> bindings[GameKey.PICK]
        Act.PERSPECTIVE -> bindings[GameKey.PERSPECTIVE]
        Act.CHAT -> bindings[GameKey.CHAT]
        Act.PAUSE -> Bindings.ESCAPE
        Act.HUD -> Bindings.F1
        Act.DEBUG -> Bindings.F3
        Act.QUICK_MOVE -> Bindings.SHIFT
        Act.MOVE, Act.KEYBOARD, Act.PROFILE -> Bindings.NONE
    }

    private fun locks(a: Act) = a == Act.SPRINT || a == Act.QUICK_MOVE || (a == Act.SNEAK && layout.sneakLocks)

    private fun press(i: Int, f: Int) {
        val a = items[i].act
        if (fingerOf[i] >= 0) return
        fingerOf[i] = f
        // The key first and the vibration after: asking for it can take a moment.
        when {
            a == Act.KEYBOARD || a == Act.PROFILE -> host.special(a)
            locks(a) -> { locked[i] = !locked[i]; if (locked[i]) hold(code(a)) else release(code(a)) }
            else -> hold(code(a))
        }
        host.haptic(false)
        host.redraw()
    }

    private fun letGo(i: Int, f: Int) {
        if (i >= fingerOf.size || fingerOf[i] != f) return
        fingerOf[i] = -1
        val a = items[i].act
        if (!locks(a)) release(code(a))
        host.redraw()
    }

    // ---- Walking ----

    private fun startsMove(x: Float, y: Float): Boolean {
        if (move < 0) return false
        if (layout.move == MoveStyle.FREE_STICK) return x < screen.left + (screen.width - screen.left - screen.right) * 0.42f && y > screen.top + (screen.height - screen.top) * 0.25f
        // Around the control too: a finger that misses it by a little wants to walk, not to break the ground.
        val r = rs[move] * 1.22f
        return if (layout.move == MoveStyle.DPAD) abs(x - xs[move]) < r && abs(y - ys[move]) < r else hypot(x - xs[move], y - ys[move]) < r
    }

    private fun walk(x: Float, y: Float) {
        val r = rs[move]
        val dx = x - stickX; val dy = y - stickY
        val d = hypot(dx, dy)
        val before = walking
        val sneakBefore = padSneaks
        if (layout.move == MoveStyle.DPAD) {
            // Nine squares: the sides walk, the corners walk both ways and the centre crouches. Sliding goes from one to another.
            val third = r / 3f
            var w = 0
            if (dy < -third) w = w or UP; if (dy > third) w = w or DOWN
            if (dx < -third) w = w or LEFTWARD; if (dx > third) w = w or RIGHTWARD
            val first = moveFinger >= 0 && gone[moveFinger] == 0f
            if (w == 0 && first) { padSneaks = !padSneaks; if (padSneaks) hold(bindings[GameKey.SNEAK]) else release(bindings[GameKey.SNEAK]) }
            directions(w)
            knobX = x; knobY = y
            if (before != walking || sneakBefore != padSneaks) { host.haptic(false); host.redraw() }
            return
        }
        val k = if (d > r) r / d else 1f
        knobX = stickX + dx * k; knobY = stickY + dy * k
        var w = 0
        if (d > r * DEAD) {
            // Eight directions: a side counts from 22.5 degrees on.
            if (dy < -0.383f * d) w = w or UP; if (dy > 0.383f * d) w = w or DOWN
            if (dx < -0.383f * d) w = w or LEFTWARD; if (dx > 0.383f * d) w = w or RIGHTWARD
        }
        directions(w)
        host.knob()
        if (layout.sprintByPushing) {
            // Not the same distance to start and to stop, or it would flicker at the border.
            val want = w and UP != 0 && d > r * (if (running) 0.8f else 0.96f)
            if (want != running) { running = want; if (want) hold(bindings[GameKey.SPRINT]) else release(bindings[GameKey.SPRINT]) }
        }
    }

    private fun directions(w: Int) {
        val changed = w xor walking
        if (changed == 0) return
        walking = w
        for (i in 0 until 4) if (changed and (1 shl i) != 0) if (w and (1 shl i) != 0) hold(bindings[steps[i]]) else release(bindings[steps[i]])
    }

    private fun stopWalking() {
        moveFinger = -1
        directions(0)
        if (running) { running = false; release(bindings[GameKey.SPRINT]) }
        host.redraw()
    }

    // ---- Looking ----

    private fun turn(dx: Float, dy: Float) = out.look(dx * layout.sensitivity, if (layout.invertY) -dy * layout.sensitivity else dy * layout.sensitivity)

    /** The game draws the hotbar 182 by 22 units, centred at the bottom of the whole screen. */
    private fun hotbar(x: Float, y: Float): Int {
        if (unit <= 0f) return -1
        val left = (screen.width - 182 * unit) / 2f
        if (x < left || x >= left + 182 * unit || y < screen.height - 22 * unit) return -1
        return ((x - left) / (182 * unit / 9f)).toInt().coerceIn(0, 8)
    }

    // ---- Menus: the finger is the mouse ----

    private fun menuDown(f: Int, x: Float, y: Float) {
        if (mouseFinger < 0) {
            // The second finger can outlive the first and still be holding its button.
            if (mouseCode != Bindings.NONE) { release(mouseCode); mouseCode = Bindings.NONE }
            roles[f] = MOUSE; mouseFinger = f
            out.cursor(x, y)
            // The game reads the position once per frame: the click waits for it, or it lands where the finger was before.
            host.after(CLICK, CLICK_MS)
        } else if (second < 0) {
            // A second finger: a quick tap is the right button, holding it drags with the right button, sliding it scrolls.
            roles[f] = MOUSE2; second = f; scrolling = false
            host.cancel(CLICK)
            if (mouseCode != Bindings.NONE) { release(mouseCode); mouseCode = Bindings.NONE }
            host.after(RIGHT_HOLD, RIGHT_MS)
        }
    }

    private fun menuUp() {
        mouseFinger = -1
        if (mouseCode != Bindings.NONE) { release(mouseCode); mouseCode = Bindings.NONE }
        else if (second < 0 && !scrolling) { host.cancel(CLICK); pulse(LEFT) } // shorter than the wait
        scrolling = false
    }

    private fun scrollBy(f: Int, dy: Float) {
        if (mouseCode != Bindings.NONE) return
        if (!scrolling && gone[f] > slop) { scrolling = true; host.cancel(RIGHT_HOLD) }
        if (scrolling) out.scroll(dy / (28f * screen.density))
    }

    private fun secondUp(f: Int, time: Long) {
        second = -1
        host.cancel(RIGHT_HOLD)
        if (mouseCode != Bindings.NONE) { release(mouseCode); mouseCode = Bindings.NONE }
        else if (!scrolling && gone[f] <= slop && time - since[f] < RIGHT_MS) pulse(RIGHT)
        scrolling = mouseFinger >= 0 // lifting the first one after this is not a click
    }

    companion object {
        private const val FINGERS = 10
        private const val IDLE = 0; private const val BUTTON = 1; private const val WALK = 2; private const val LOOK = 3
        private const val HOTBAR = 4; private const val MOUSE = 5; private const val MOUSE2 = 6

        const val RELEASE = 0; const val BREAK = 1; const val DROP_STACK = 2; const val CLICK = 3; const val RIGHT_HOLD = 4
        const val TIMERS = 5

        /** A little more than one of the game's twenty looks per second. */
        const val MIN_PRESS = 55L
        const val CLICK_MS = 34L
        const val RIGHT_MS = 200L
        const val DROP_MS = 1200L
        private const val DEAD = 0.24f
        private const val MARGIN = 5f

        const val UP = 1; const val DOWN = 2; const val LEFTWARD = 4; const val RIGHTWARD = 8
        private val steps = arrayOf(GameKey.FORWARD, GameKey.BACK, GameKey.LEFT, GameKey.RIGHT)
        private val slots = Array(9) { GameKey.entries[GameKey.SLOT1.ordinal + it] }
        private val LEFT = Bindings.mouse(0)
        private val RIGHT = Bindings.mouse(1)
    }
}
