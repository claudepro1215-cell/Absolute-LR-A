package dev.absolutelr.mc.design

/**
 * Every colour of the app, once. The interface (Compose) and what is drawn over the game (Canvas) read them from here.
 *
 * True black is the background because an AMOLED panel turns it off. Ultramarine marks what can be done or is on. Copper marks
 * what is being tried or edited, and never means that something is wrong: that is what the three states are for.
 */
object Hues {
    const val BLACK = 0xFF000000.toInt()
    const val PLATE = 0xFF0B0F1A.toInt()
    const val RAISED = 0xFF151C2D.toInt()
    const val LINE = 0xFF242D43.toInt()

    const val ACCENT = 0xFF4A63FF.toInt()
    const val ACCENT_DEEP = 0xFF3449D6.toInt()
    const val ACCENT_TEXT = 0xFF9DADFF.toInt()
    const val COPPER = 0xFFE8965C.toInt()

    const val OK = 0xFF5CC79A.toInt()
    const val WARN = 0xFFE6C34A.toInt()
    const val ERROR = 0xFFFF6B62.toInt()

    const val TEXT = 0xFFF2F4FA.toInt()
    const val SOFT = 0xFFA9B2C8.toInt()
    const val FAINT = 0xFF7F89A3.toInt()
}
