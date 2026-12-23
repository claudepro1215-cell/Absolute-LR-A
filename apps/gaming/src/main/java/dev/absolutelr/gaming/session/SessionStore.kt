package dev.absolutelr.gaming.session

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** The sessions kept on the phone. Nothing leaves it. */
class SessionStore(root: File) {
    private val dir = File(root, "sessions").apply { mkdirs() }
    private val _heads = MutableStateFlow<List<SessionHead>>(emptyList())
    /** Newest first. */
    val heads: StateFlow<List<SessionHead>> = _heads

    suspend fun load() = withContext(Dispatchers.IO) {
        _heads.value = dir.listFiles { f -> f.extension == "lrs" }.orEmpty().mapNotNull { SessionFile.head(it) }.sortedByDescending { it.start }
    }

    suspend fun save(d: SessionData) = withContext(Dispatchers.IO) {
        SessionFile.write(File(dir, "${d.head.id}.lrs"), d)
        synchronized(this@SessionStore) { _heads.value = (_heads.value.filter { it.id != d.head.id } + d.head).sortedByDescending { it.start } }
    }

    suspend fun open(id: String): SessionData? = withContext(Dispatchers.IO) { SessionFile.read(File(dir, "$id.lrs")) }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) { File(dir, "$id.lrs").delete(); synchronized(this@SessionStore) { _heads.value = _heads.value.filter { it.id != id } } }
}
