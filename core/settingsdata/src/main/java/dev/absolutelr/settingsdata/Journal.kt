package dev.absolutelr.settingsdata

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Where something is kept. Reading and writing may take a while: never from the main thread. */
interface Disk {
    fun read(): String?
    fun write(text: String)
}

/**
 * The changes made from LR, the newest first. It only knows what LR did: what is changed in the settings of the phone is not here, and
 * nothing watches it in the background.
 */
class Journal(private val disk: Disk, private val limit: Int = 200) {
    private val _all = MutableStateFlow<List<Change>?>(null)
    /** Null while it has not been read. */
    val all: StateFlow<List<Change>?> = _all

    @Synchronized
    fun load(): List<Change> = _all.value ?: Lines.read(disk.read()).asReversed().toList().also { _all.value = it }

    /** The id of [c] is given here. */
    @Synchronized
    fun add(c: Change): Change {
        val old = load()
        val new = c.copy(id = (old.maxOfOrNull { it.id } ?: 0) + 1)
        keep((listOf(new) + old).take(limit))
        return new
    }

    @Synchronized
    fun edit(id: Long, how: (Change) -> Change) = keep(load().map { if (it.id == id) how(it).copy(id = id) else it })

    @Synchronized
    fun clear() = keep(emptyList())

    /** A number for the changes that are going to be made together. */
    @Synchronized
    fun group(): Long = (load().maxOfOrNull { it.group } ?: 0) + 1

    private fun keep(l: List<Change>) {
        if (l == _all.value) return
        _all.value = l
        disk.write(Lines.write(l.asReversed()))
    }
}
