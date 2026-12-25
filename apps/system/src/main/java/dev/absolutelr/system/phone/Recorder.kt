package dev.absolutelr.system.phone

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ComponentInfo
import android.content.pm.PackageManager
import android.util.Log
import dev.absolutelr.system.link.Awake
import dev.absolutelr.system.link.Link
import dev.absolutelr.system.link.Orders
import kotlinx.coroutines.delay

/** How a touch on "Grabar" ended. */
enum class Took(val title: String) {
    BUTTON("respondió el botón de Xiaomi"),
    SCREEN("el botón de Xiaomi no respondió y se abrió su grabador"),
    NOTHING("Shizuku no pudo ni tocar el botón ni abrir el grabador"),
}

/** What [press] needs of the phone. Apart, to be able to test the order of the steps. */
interface Hands {
    suspend fun run(order: String): Boolean
    /** Null: it cannot be known. */
    suspend fun look(): Awake?
    suspend fun rest(ms: Long)
    /** Where the button did not answer the last time. */
    var deaf: String?
}

/**
 * One touch on the button of the recorder, with its answer checked. Android only hands it over if it has that button connected, which is
 * while the panel of the system is open and for half a minute after. If not, it keeps the touch without saying anything, and answers "well": that is
 * what 0.2.3 and 0.2.4 did. So the panel is opened, and the button is only touched once it is connected.
 *
 * If it does not answer, the recorder itself is opened, and the next time it goes straight there, until the recorder is updated or its button is
 * put in or taken out of the panel.
 */
suspend fun press(h: Hands, button: String?, screen: String?, version: Long): Took {
    val before = h.look()
    val here = "$version/${before?.listed}"
    val touch = button?.let(Orders::recorder)
    if (touch != null && before != null && h.deaf != here) {
        suspend fun until(times: Int, ms: Long, what: (Awake) -> Boolean): Boolean { repeat(times) { h.rest(ms); if (h.look()?.let(what) == true) return true }; return false }
        val reacted = { a: Awake -> a.parts != before.parts }
        h.rest(450) // the panel of LR leaves first
        h.run(Orders.PANEL_OPEN)
        var yes = false
        var touched = false
        if (until(10, 200) { it.holds(button) }) {
            h.rest(300)
            touched = h.run(touch)
            yes = until(12, 250, reacted)
        }
        // if the recorder was asleep, Android may lose it on waking it up and connect it again five seconds later, with the touch still kept:
        // until then nobody can say that it did not answer
        val lost = touched && !yes && h.look()?.holds(button) == false
        h.run(Orders.PANEL_CLOSE)
        // some buttons wait for the panel to leave
        if (!yes) yes = until(if (lost) 20 else 4, 250, reacted)
        if (yes) { h.deaf = null; return Took.BUTTON }
        h.deaf = here
    }
    return if (screen != null && h.run(screen)) Took.SCREEN else Took.NOTHING
}

/** The recorder that the phone brings, as the phone itself declares it. There is none of our own. */
class Recorder(private val c: Context, private val memory: SharedPreferences) {
    private class Found(val version: Long, val button: String?, val screen: ComponentName?, val settings: Intent?)

    private val found: Found? by lazy {
        val m = c.packageManager
        try {
            val p = m.getPackageInfo(Orders.RECORDER, 0)
            val prefs = Intent("android.service.quicksettings.action.QS_TILE_PREFERENCES").setPackage(Orders.RECORDER)
            Found(
                p.longVersionCode,
                m.queryIntentServices(Intent("android.service.quicksettings.action.QS_TILE").setPackage(Orders.RECORDER), 0).firstOrNull()?.serviceInfo?.name,
                m.getLaunchIntentForPackage(Orders.RECORDER)?.component,
                m.queryIntentActivities(prefs, 0).firstOrNull { it.activityInfo.exported }?.let { prefs.setClassName(Orders.RECORDER, it.activityInfo.name) },
            )
        } catch (_: Exception) { null }
    }
    val here: Boolean get() = found != null
    /** Its button can be touched, and the last time it answered: only then "Grabar" promises to do it by itself. */
    val answers: Boolean get() = found?.button != null && hands.deaf == null

    /** Where it is recorded from, and where it is adjusted. Each one is the other's second choice. */
    private fun home() = found?.screen?.let { Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(it) }
    val screens: List<Intent> get() = listOfNotNull(home(), found?.settings)
    val settings: List<Intent> get() = listOfNotNull(found?.settings, home())

    private val hands = object : Hands {
        override suspend fun run(order: String) = Link.run(order).also { Log.i("LrRecorder", "$order: $it") }
        override suspend fun look() = Link.recorder().also { Log.i("LrRecorder", "$it") }
        override suspend fun rest(ms: Long) = delay(ms)
        override var deaf: String?
            get() = memory.getString(DEAF, null)
            set(v) { memory.edit().putString(DEAF, v).apply() }
    }

    private var last: Took? = null

    suspend fun touch(): Took {
        val f = found ?: return Took.NOTHING
        return press(hands, f.button, f.screen?.className?.let(Orders::recorderScreen), f.version).also { last = it }
    }

    // ------------------------------------------------------------ the report of the phone

    /** What was found, without deciding anything: with it one knows which doors this version of the recorder has. */
    val report: String get() {
        val f = found ?: return "no está"
        return listOfNotNull(
            "botón ${f.button?.short() ?: "no declarado"}", "pantalla ${f.screen?.className?.short() ?: "no declarada"}",
            last?.let { "último toque: ${it.title}" } ?: memory.getString(DEAF, null)?.let { "su botón no respondió antes" },
            doors().ifEmpty { null }?.let { "abierto a otras apps: $it" },
        ).joinToString("; ")
    }

    private fun String.short() = removePrefix(Orders.RECORDER)

    private fun doors(): String = try {
        val p = c.packageManager.getPackageInfo(Orders.RECORDER, PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS)
        fun all(kind: String, l: Array<out ComponentInfo>?, needs: (ComponentInfo) -> String?) =
            l.orEmpty().filter { it.exported }.map { "$kind ${it.name.short()}" + (needs(it)?.let { n -> " (${n.substringAfterLast('.')})" } ?: "") }
        (all("pantalla", p.activities) { (it as android.content.pm.ActivityInfo).permission } +
            all("servicio", p.services) { (it as android.content.pm.ServiceInfo).permission } +
            all("receptor", p.receivers) { (it as android.content.pm.ActivityInfo).permission }).joinToString(", ")
    } catch (_: Exception) { "" }

    private companion object { const val DEAF = "recorder.deaf" }
}
