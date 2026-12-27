package dev.absolutelr.engine

import dev.absolutelr.capabilities.Permit

enum class Place(val title: String) {
    SCREEN("Pantalla"), SOUND("Sonido"), FLOW("Fluidez"), NETWORK("Conectividad"), BATTERY("Batería"), APPS("Aplicaciones"), PRIVACY("Privacidad y seguridad"), SYSTEM("Sistema")
}

/** What in the phone may have moved, so that only what depends on it is read again. */
enum class Signal { BRIGHTNESS, TIMEOUT, ROTATION, FONT, VOLUME, MODE, QUIET, TONES, TOUCH, DISPLAY, OUTPUT, FLOW, POWER, RADIO, APPS }

/** A screen of the phone, by its public name. [mine]: it needs to be told which app is asking. */
data class Route(val action: String, val mine: Boolean = false)

/**
 * One thing of the catalogue. The page, the search, the history and the list of capabilities all come from here, so a setting is written once.
 *
 * There are three kinds, and the kind decides what can be drawn: only a [Setting] can have a control, and a [Setting] cannot be made without
 * saying how it is read, how it is changed and how it is told whether it changed. What LR cannot change is a [Door] or a [Fact].
 */
sealed interface Item {
    /** It is kept in the history and in the favourites: it never changes. */
    val id: String
    val title: String
    val place: Place
    /** Other words that a person would use for it. */
    val words: List<String>
    /** Its screen in the settings of the phone, always one touch away. */
    val official: List<Route>
}

/** How it is handled. It says nothing about colours or sizes: that belongs to the interface. */
sealed interface Control<T : Any> {
    data object Switch : Control<Boolean>

    /** From less to more. [toPlace] and [toValue] go between the value and where the finger is, 0..1: the eye and the ear are not linear. */
    class Slide(val range: () -> IntRange, val stepped: Boolean, val toPlace: (Int, IntRange) -> Float, val toValue: (Float, IntRange) -> Int) : Control<Int>

    /** One of a few. [ordered]: they go from less to more. */
    class Pick<T : Any>(val ordered: Boolean, val options: () -> List<Option<T>>) : Control<T>

    /** One of the sounds of the phone. The value is its address; empty is silence. */
    class Tone(val sounds: () -> List<Sound>) : Control<String>
}

data class Option<T : Any>(val value: T, val title: String)
data class Sound(val address: String, val title: String)

/** Turns a value into what is kept in the history, and back. */
class Code<T : Any>(val pack: (T) -> String, val open: (String) -> T?) {
    companion object {
        val FLAG = Code<Boolean>({ if (it) "1" else "0" }, { when (it) { "1" -> true; "0" -> false; else -> null } })
        val WHOLE = Code<Int>({ it.toString() }, { it.toIntOrNull() })
        val REAL = Code<Float>({ it.toString() }, { it.toFloatOrNull()?.takeIf(Float::isFinite) })
        val TEXT = Code<String>({ it }, { it })
    }
}

/** The phone said no and it is known why: the message is for the person. */
class Refused(message: String) : Exception(message)

/** Something that LR changes by itself. */
class Setting<T : Any>(
    override val id: String,
    override val title: String,
    override val place: Place,
    override val words: List<String>,
    val control: Control<T>,
    val signals: Set<Signal>,
    val code: Code<T>,
    /** What Android says right now. Null: it does not say. */
    val read: () -> T?,
    /** Asks Android for the change. It may throw what Android throws. */
    val write: (T) -> Unit,
    /** Whether what Android says after a change is what was asked. */
    val same: (T, T) -> Boolean = { a, b -> a == b },
    val text: (T) -> String,
    /** Which permission is needed to go from one value to another. */
    val asks: (now: T?, want: T) -> Permit? = { _, _ -> null },
    /** Without it, not even the control can be used. */
    val always: Permit? = null,
    /** A value next to this one, so small that nobody notices, to try the setting and leave it as it was. Null: it is only tried when it is used. */
    val beside: ((T) -> T?)? = null,
    /** What the person has to know about it on this phone. */
    val note: String? = null,
    /** Whether this phone has it at all. What it does not have is not shown. */
    val here: () -> Boolean = { true },
    /** How long Android may take to do it, if it is one of the slow ones. */
    val patience: Long = 1500,
    /** How it will be when the moment passes. Some things come on by themselves and go off by themselves: that is not how the person has the phone. */
    val lasting: (T) -> T = { it },
    override val official: List<Route>,
) : Item

/** Something that is only changed in the settings of the phone. [state]: how it is now, if Android tells. */
class Door(
    override val id: String,
    override val title: String,
    override val place: Place,
    override val words: List<String>,
    override val official: List<Route>,
    val signals: Set<Signal> = emptySet(),
    val state: (() -> String?)? = null,
) : Item

/** Something that is only read. */
class Fact(
    override val id: String,
    override val title: String,
    override val place: Place,
    override val words: List<String>,
    val signals: Set<Signal>,
    val read: () -> String?,
    override val official: List<Route> = emptyList(),
) : Item
