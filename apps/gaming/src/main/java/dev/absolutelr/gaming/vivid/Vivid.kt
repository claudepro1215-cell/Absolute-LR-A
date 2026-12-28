package dev.absolutelr.gaming.vivid

import android.content.Context
import dev.absolutelr.gaming.data.VividConfig
import dev.absolutelr.gaming.link.Link
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** How this phone can have more intense colours. */
enum class Paint(val title: String, val about: String, val dial: Boolean) {
    EXPERT("Ajustes avanzados de HyperOS", "Mueve la saturación y el contraste del panel, los mismos deslizadores que tiene HyperOS. No le cuesta nada a la GPU y no toca el brillo.", true),
    SCHEME("Esquema Saturado de HyperOS", "El que trae Xiaomi: se prende o se apaga, sin intensidad.", false),
    ROOT("Compositor de Android", "La saturación que Android reserva para el sistema: solo con root.", true),
    NONE("No disponible", "Este sistema no le deja cambiar los colores a una app, ni con Shizuku.", false),
}

/**
 * Intense colours for the whole screen, with the real controls of the panel: no filter is painted over the game, so nothing gets darker and the GPU does
 * not notice. Android's own saturation was tried first, on an Android 15: it answers «Operation not permitted» to ADB, so without root it is not offered.
 */
class Vivid(c: Context) {
    private val prefs = c.getSharedPreferences("lr-vivid", Context.MODE_PRIVATE)
    /** Turning on and off never cross: what the person had is written once, and erased only after it is back. */ private val one = Mutex()
    private fun get(key: String): String? = Link.run("settings", "get", "system", key).let { if (it.ok && it.text != "null" && it.text.isNotBlank()) it.text else null }
    private fun put(key: String, v: String): Boolean { Link.run("settings", "put", "system", key, v); return get(key).let { it == v || key == DATA && Expert.same(it, v) } }

    /** null = the link is not there, and it cannot be known. */
    suspend fun ask(): Paint? = withContext(Dispatchers.IO) { if (Link.ready(1500)) way() else null }

    private fun way(): Paint = when {
        get(SCHEME) == null -> if (Link.uid == 0) Paint.ROOT else Paint.NONE
        Expert.knows(prefs.getString(DATA, null) ?: get(DATA)) -> Paint.EXPERT
        else -> Paint.SCHEME
    }

    /** null = done and checked; otherwise, why not. [intensity]: 0–100. */
    suspend fun on(intensity: Int, simple: Boolean = false): String? = one.withLock { withContext(Dispatchers.IO) { paint(intensity, simple) } }

    private suspend fun paint(intensity: Int, simple: Boolean): String? {
        if (!Link.ready()) return "Falta Shizuku"
        return when (way().let { if (simple && it == Paint.EXPERT) Paint.SCHEME else it }) {
            Paint.EXPERT -> {
                // always from what the person had, so that moving the slider does not add up
                val was = prefs.getString(DATA, null) ?: get(DATA) ?: return "HyperOS no contestó"
                keep(SCHEME, get(SCHEME)); keep(DATA, was)
                val want = Expert.with(was, intensity) ?: return "HyperOS guarda estos ajustes de una forma que LR no conoce"
                if (get(SCHEME) == ADVANCED && Expert.same(get(DATA), want)) return null // already like that
                if (get(SCHEME) == ADVANCED) put(SCHEME, prefs.getString(SCHEME, null)?.takeIf { it != ADVANCED } ?: "1") // it only looks at the sliders when the scheme changes
                if (put(DATA, want) && put(SCHEME, ADVANCED)) null else "HyperOS no lo permitió"
            }
            Paint.SCHEME -> { keep(SCHEME, get(SCHEME)); if (put(SCHEME, SATURATED)) null else "HyperOS no lo permitió" }
            Paint.ROOT -> { keep(ROOT, "1"); if (Link.saturation(1f + intensity.coerceIn(0, 100) / 100f) == 0) null else "El compositor no lo aceptó" }
            Paint.NONE -> "Este sistema no deja cambiar los colores"
        }
    }

    private fun keep(key: String, v: String?) { if (v != null && !prefs.contains(key)) prefs.edit().putString(key, v).commit() }

    /** Puts back what the person had, and forgets it only once it is there. false = not yet: it stays written down for the next time. */
    suspend fun off(): Boolean = one.withLock { withContext(Dispatchers.IO) { clean() } }

    private suspend fun clean(): Boolean {
        if (!touched) return true
        if (!Link.ready()) return false
        if (prefs.contains(ROOT) && Link.saturation(1f) == -2) return false // refused is as good as done: without root it could not be on
        var ok = prefs.getString(DATA, null)?.let { put(DATA, it) } ?: true
        prefs.getString(SCHEME, null)?.let { was -> if (get(SCHEME) == was) put(SCHEME, if (was == "1") "3" else "1"); ok = put(SCHEME, was) && ok }
        if (ok) prefs.edit().clear().commit()
        return ok
    }
    val touched: Boolean get() = prefs.all.isNotEmpty()

    /** For the colours that are wanted always. */
    suspend fun settle(v: VividConfig, always: Boolean) { if (always) on(v.level, v.simple) else off() }

    private companion object { const val SCHEME = "screen_optimize_mode"; const val DATA = "expert_data"; const val ROOT = "root"; /** HyperOS's «Saturado». */ const val SATURATED = "2"; const val ADVANCED = "4" }
}
