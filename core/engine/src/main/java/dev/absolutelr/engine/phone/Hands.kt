package dev.absolutelr.engine.phone

/**
 * How what Android reserves gets written: by LR itself, if it was given that permission once, or through the bridge to ADB. The engine does not know which one
 * it is, and it does not need to: afterwards it reads and compares, as with everything else. Both throw if it could not be done.
 */
interface Hands {
    enum class Table { GLOBAL, SECURE, SYSTEM }

    /** [value] null: it goes back to not being written, as a new phone has it. */
    fun put(table: Table, key: String, value: String?)
    fun run(vararg order: String)
}
