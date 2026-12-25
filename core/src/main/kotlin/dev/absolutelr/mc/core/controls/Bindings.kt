package dev.absolutelr.mc.core.controls

/** What the controls can ask the game for. [option] is its name in options.txt and [code] the key it has if nobody changed it. */
enum class GameKey(val option: String, val code: Int) {
    FORWARD("key.forward", 17), BACK("key.back", 31), LEFT("key.left", 30), RIGHT("key.right", 32),
    JUMP("key.jump", 57), SNEAK("key.sneak", 42), SPRINT("key.sprint", 29),
    INVENTORY("key.inventory", 18), DROP("key.drop", 16), SWAP("key.swapOffhand", 33), CHAT("key.chat", 20), PERSPECTIVE("key.togglePerspective", 63),
    ATTACK("key.attack", -1), USE("key.use", -2), PICK("key.pickItem", -3),
    SLOT1("key.hotbar.1", 2), SLOT2("key.hotbar.2", 3), SLOT3("key.hotbar.3", 4), SLOT4("key.hotbar.4", 5), SLOT5("key.hotbar.5", 6),
    SLOT6("key.hotbar.6", 7), SLOT7("key.hotbar.7", 8), SLOT8("key.hotbar.8", 9), SLOT9("key.hotbar.9", 10),
}

/**
 * The keys the player has in Minecraft, read from the game's own options.txt, so that a button does what it says even if the
 * keys were changed inside the game. Codes are the engine's: Linux ones for keys, negative for the mouse.
 */
class Bindings private constructor(private val codes: IntArray) {
    operator fun get(k: GameKey): Int = codes[k.ordinal]

    companion object {
        const val NONE = Int.MIN_VALUE
        const val ESCAPE = 1
        const val CONTROL = 29
        const val SHIFT = 42
        const val F1 = 59
        const val F3 = 61

        fun mouse(button: Int) = -1 - button
        fun isMouse(code: Int) = code < 0 && code != NONE
        fun mouseButton(code: Int) = -1 - code

        val defaults = Bindings(IntArray(GameKey.entries.size) { GameKey.entries[it].code })

        fun read(options: Sequence<String>): Bindings {
            val codes = IntArray(GameKey.entries.size) { GameKey.entries[it].code }
            val byOption = GameKey.entries.associateBy { "key_" + it.option }
            for (line in options) {
                if (!line.startsWith("key_")) continue
                val key = byOption[line.substringBefore(':')] ?: continue
                // Since 1.16 with Forge a modifier can follow: key.keyboard.x:NONE
                parse(line.substringAfter(':').trim().substringBefore(':'))?.let { codes[key.ordinal] = it }
            }
            return Bindings(codes)
        }

        /** "key.keyboard.w" since 1.13, a number of LWJGL 2 before. Null = not understood, the default stays. */
        fun parse(value: String): Int? {
            value.toIntOrNull()?.let { n ->
                return when {
                    n in -100..-85 -> mouse(n + 100)
                    n == 0 -> NONE
                    n in 1..88 -> n // the same numbers as Linux in this range
                    else -> old[n]
                }
            }
            if (value == "key.keyboard.unknown") return NONE
            if (value.startsWith("key.mouse.")) return when (val b = value.removePrefix("key.mouse.")) {
                "left" -> mouse(0); "right" -> mouse(1); "middle" -> mouse(2)
                else -> b.toIntOrNull()?.takeIf { it in 1..8 }?.let { mouse(it - 1) }
            }
            return names[value.removePrefix("key.keyboard.")]
        }

        private val old = mapOf(156 to 96, 157 to 97, 181 to 98, 184 to 100, 199 to 102, 200 to 103, 201 to 104, 203 to 105, 205 to 106, 207 to 107, 208 to 108, 209 to 109, 210 to 110, 211 to 111)

        private val names: Map<String, Int> = buildMap {
            fun row(keys: String, first: Int) = keys.forEachIndexed { i, c -> put(c.toString(), first + i) }
            row("1234567890", 2); row("qwertyuiop", 16); row("asdfghjkl", 30); row("zxcvbnm", 44)
            for (i in 1..10) put("f$i", 58 + i)
            put("f11", 87); put("f12", 88)
            putAll(
                mapOf(
                    "escape" to 1, "minus" to 12, "equal" to 13, "backspace" to 14, "tab" to 15, "left.bracket" to 26, "right.bracket" to 27, "enter" to 28,
                    "left.control" to 29, "semicolon" to 39, "apostrophe" to 40, "grave.accent" to 41, "left.shift" to 42, "backslash" to 43,
                    "comma" to 51, "period" to 52, "slash" to 53, "right.shift" to 54, "left.alt" to 56, "space" to 57, "caps.lock" to 58,
                    "right.control" to 97, "right.alt" to 100, "home" to 102, "up" to 103, "page.up" to 104, "left" to 105, "right" to 106, "end" to 107,
                    "down" to 108, "page.down" to 109, "insert" to 110, "delete" to 111,
                    "keypad.7" to 71, "keypad.8" to 72, "keypad.9" to 73, "keypad.subtract" to 74, "keypad.4" to 75, "keypad.5" to 76, "keypad.6" to 77, "keypad.add" to 78,
                    "keypad.1" to 79, "keypad.2" to 80, "keypad.3" to 81, "keypad.0" to 82, "keypad.decimal" to 83, "keypad.enter" to 96, "keypad.divide" to 98, "keypad.multiply" to 55,
                ),
            )
        }
    }
}
