package dev.absolutelr.camera.store

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * What the engine measured while developing each photo (frames merged, noise, times). It is only known once the photo is
 * finished, so it lives next to the app instead of inside the file. Keeps the last [LIMIT].
 */
class HistoryStore(context: Context) {
    private val file = File(context.filesDir, "history.json")
    private val lock = Any()
    private var cache: LinkedHashMap<String, JSONObject>? = null

    private fun all(): LinkedHashMap<String, JSONObject> = cache ?: LinkedHashMap<String, JSONObject>().also { m ->
        runCatching { val j = JSONObject(file.readText()); for (k in j.keys()) m[k] = j.getJSONObject(k) }
        cache = m
    }

    fun put(name: String, data: JSONObject) = synchronized(lock) {
        val m = all()
        m.remove(name)
        m[name] = data
        while (m.size > LIMIT) m.remove(m.keys.first())
        runCatching {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(JSONObject(m as Map<*, *>).toString())
            tmp.renameTo(file)
        }
        Unit
    }

    fun get(name: String): JSONObject? = synchronized(lock) { all()[name] }

    private companion object { const val LIMIT = 400 }
}
