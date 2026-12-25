package dev.absolutelr.mc.design

import android.graphics.Path
import dev.absolutelr.mc.core.controls.Act

/**
 * The icons, drawn for this app on a grid of 24 with straight strokes and corners at 45 degrees, like the mark. The interface and
 * the controls over the game use the same ones. A small language: M, L, H, V with absolute numbers, and Z.
 */
object Glyphs {
    const val PLAY = "M7 4L19 12L7 20Z"
    const val LIBRARY = "M4 8L12 4L20 8L12 12Z M4 12L12 16L20 12 M4 16L12 20L20 16"
    const val CONTROLS = "M3 7H21V17H3Z M8 9.5V14.5 M5.5 12H10.5 M14 14H16 M17 10H19"
    const val MEASURE = "M3 13H7L10 5L14 19L17 11H21"
    const val SETTINGS = "M3 7.5H10 M16 7.5H21 M10 4.5H16V10.5H10Z M3 16.5H6 M12 16.5H21 M6 13.5H12V19.5H6Z"
    const val ADD = "M12 5V19 M5 12H19"
    const val BACK = "M14 5L7 12L14 19"
    const val NEXT = "M9 5L16 12L9 19"
    const val TRASH = "M4 7H20 M9 7V4H15V7 M6.5 7V20H17.5V7"
    const val SHARE = "M12 15V4 M8 8L12 4L16 8 M5 13V20H19V13"
    const val IMPORT = "M12 4V15 M8 11L12 15L16 11 M5 13V20H19V13"
    const val CHECK = "M5 12L10 17L19 7"
    const val EDIT = "M5 19V15L15 5L19 9L9 19Z"
    const val RESTORE = "M5 4V10H11 M5 10L9 6H15L19 10V15L15 19H9"
    const val COPY = "M9 9H20V20H9Z M5 15V4H16"
    const val WARN = "M12 4L21 20H3Z M12 10V14.5 M12 16.5V18"
    const val ACCOUNT = "M8 4H16V11H8Z M4 20V17L7 14H17L20 17V20"
    const val SHADERS = "M9 9H15V15H9Z M12 3V5.5 M12 18.5V21 M3 12H5.5 M18.5 12H21 M5.6 5.6L7.4 7.4 M16.6 16.6L18.4 18.4 M18.4 5.6L16.6 7.4 M7.4 16.6L5.6 18.4"
    const val MODS = "M4 9H9V4H15V9H20V20H4Z M9 9H15"
    const val HIDE = "M4 6H20V18H4Z M5 20L19 4"
    const val REPAIR = "M4 12H8L10 8L14 16L16 12H20"
    const val CLOSE = "M6 6L18 18 M18 6L6 18"

    private const val JUMP = "M5 15L12 8L19 15"
    private const val SNEAK = "M5 9L12 16L19 9"
    private const val SPRINT = "M5 12L12 5L19 12 M5 19L12 12L19 19"
    private const val ATTACK = "M20 4L9.5 14.5 M6 11L13 18 M8.5 15.5L4 20"
    private const val USE = "M4 19H20 M8 5H16V13H8Z"
    private const val INVENTORY = "M3 8H21V16H3Z M9 8V16 M15 8V16"
    private const val DROP = "M12 4V14 M8 10L12 14L16 10 M5 19H19"
    private const val SWAP = "M4 9H18 M14 5L18 9L14 13 M20 16H6 M10 12.5L6 16L10 19.5"
    private const val PICK = "M12 3V9 M12 15V21 M3 12H9 M15 12H21"
    private const val PERSPECTIVE = "M2.5 12L8 7H16L21.5 12L16 17H8Z M10.5 10.5H13.5V13.5H10.5Z"
    private const val CHAT = "M4 5H20V16H12L8 20V16H4Z"
    private const val PAUSE = "M9 6V18 M15 6V18"
    private const val KEYBOARD = "M3 7H21V17H3Z M6.5 10.5H8.5 M11 10.5H13 M15.5 10.5H17.5 M8 14H16"
    private const val DEBUG = "M5 19V12 M10 19V5 M15 19V14 M20 19V9"
    private const val QUICK = "M5 5V19 M9 12H20 M16 8L20 12L16 16"
    private const val MOVE = "M12 3V21 M3 12H21 M9 6L12 3L15 6 M9 18L12 21L15 18 M6 9L3 12L6 15 M18 9L21 12L18 15"

    /** The two pieces of the mark on a grid of 96, and the fold that gives the diagonal its own light. */
    const val MARK_L = "M8 8H26V70H88L70 88H8Z"
    const val MARK_Z = "M34 8H88V28L54 62H34L70 26H34Z"
    const val MARK_FOLD = "M88 8V28L54 62H34L70 26Z"

    fun of(a: Act): String = when (a) {
        Act.MOVE -> MOVE; Act.JUMP -> JUMP; Act.SNEAK -> SNEAK; Act.SPRINT -> SPRINT; Act.ATTACK -> ATTACK; Act.USE -> USE; Act.INVENTORY -> INVENTORY
        Act.DROP -> DROP; Act.SWAP -> SWAP; Act.PICK -> PICK; Act.PERSPECTIVE -> PERSPECTIVE; Act.CHAT -> CHAT; Act.PAUSE -> PAUSE; Act.KEYBOARD -> KEYBOARD
        Act.HUD -> HIDE; Act.DEBUG -> DEBUG; Act.QUICK_MOVE -> QUICK; Act.PROFILE -> CONTROLS
    }

    /** Builds a path with its grid turned into [size] pixels, starting at ([left], [top]). */
    fun path(d: String, left: Float, top: Float, size: Float, grid: Float = 24f, into: Path = Path()): Path {
        val k = size / grid
        var i = 0
        var x = 0f; var y = 0f
        fun number(): Float {
            while (d[i] == ' ' || d[i] == ',') i++
            val from = i
            while (i < d.length && (d[i].isDigit() || d[i] == '.' || d[i] == '-')) i++
            return d.substring(from, i).toFloat()
        }
        while (i < d.length) when (d[i++]) {
            'M' -> { x = number(); y = number(); into.moveTo(left + x * k, top + y * k) }
            'L' -> { x = number(); y = number(); into.lineTo(left + x * k, top + y * k) }
            'H' -> { x = number(); into.lineTo(left + x * k, top + y * k) }
            'V' -> { y = number(); into.lineTo(left + x * k, top + y * k) }
            'Z' -> into.close()
            ' ' -> Unit
            else -> error("Dibujo mal escrito: $d")
        }
        return into
    }
}
