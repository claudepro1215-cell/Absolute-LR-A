package dev.absolutelr.engine.phone

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.engine.Code
import dev.absolutelr.engine.Control
import dev.absolutelr.engine.Item
import dev.absolutelr.engine.Place
import dev.absolutelr.engine.Setting
import dev.absolutelr.engine.Signal
import java.util.concurrent.ConcurrentHashMap

/**
 * What can be decided about each app. They are settings like any other: they are read back after changing them, they stay in the history and they can be undone.
 * They are made when somebody asks for one: `app:com.foo:back`.
 */
class AppItems(context: Context, private val hands: Hands, /** Apps without which the phone is not a phone. */ private val vital: (String) -> Boolean) {
    private val app = context.applicationContext
    private val pm = app.packageManager
    private val ops = app.getSystemService(AppOpsManager::class.java)
    private val power = app.getSystemService(PowerManager::class.java)
    private val xiaomi = Build.MANUFACTURER.equals("Xiaomi", true)
    private val made = ConcurrentHashMap<String, Setting<Boolean>>()

    fun of(id: String): Item? {
        val p = id.split(':'); if (p.size != 3 || p[0] != "app") return null
        return made.getOrPut(id) { make(p[1], p[2]) ?: return null }
    }

    private fun info(pkg: String): ApplicationInfo? = try { pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS) } catch (_: Exception) { null }

    private fun make(pkg: String, what: String): Setting<Boolean>? {
        val name = info(pkg)?.let { pm.getApplicationLabel(it).toString() } ?: return null
        fun one(title: String, yes: String, no: String, note: String?, here: () -> Boolean = { true }, read: () -> Boolean?, write: (Boolean) -> Unit) = Setting(
            id = "app:$pkg:$what", title = "$name · $title", place = Place.APPS, words = emptyList(), control = Control.Switch, signals = setOf(Signal.APPS), code = Code.FLAG,
            read = read, write = write, text = { if (it) yes else no }, always = Permit.LINK, note = note, here = here, patience = 2500, official = emptyList(),
        )
        return when (what) {
            // the switch that Android itself uses for «Batería › Restringida»
            BACK -> one("segundo plano", "Permitido", "Restringido", "Restringida, no trabaja hasta que la abras: puede retrasar sus avisos", { !vital(pkg) },
                { info(pkg)?.let { mode(OP_BACK, it.uid, pkg) } }, { hands.run("cmd", "appops", "set", "--user", "0", pkg, "RUN_ANY_IN_BACKGROUND", if (it) "allow" else "ignore") })
            AUTO -> one("inicio automático", "Permitido", "No permitido", "De HyperOS: sin esto, no arranca sola ni vuelve si la cierran", { xiaomi && !vital(pkg) },
                { info(pkg)?.let { autostart(app, it.uid, pkg) } }, { hands.run("cmd", "appops", "set", "--user", "0", pkg, "10008", if (it) "allow" else "ignore") })
            DOZE -> one("batería sin restricciones", "Sí", "No", "Puede trabajar también con el teléfono dormido",
                read = { power.isIgnoringBatteryOptimizations(pkg) }, write = { hands.run("cmd", "deviceidle", "whitelist", (if (it) "+" else "-") + pkg) })
            LIVE -> one("app activada", "Activada", "Desactivada", "Desactivada, desaparece como si no estuviera instalada. No se borra nada", { !vital(pkg) },
                { info(pkg)?.enabled }, { hands.run("pm", if (it) "enable" else "disable-user", "--user", "0", pkg) })
            else -> null
        }
    }

    /** Whether [op] lets it work. Checking somebody else's needs no permission. */
    private fun mode(op: String, uid: Int, pkg: String): Boolean? = try { ops.unsafeCheckOpRawNoThrow(op, uid, pkg).let { it != AppOpsManager.MODE_IGNORED && it != AppOpsManager.MODE_ERRORED } } catch (_: Exception) { null }

    companion object {
        const val BACK = "back"; const val AUTO = "auto"; const val DOZE = "doze"; const val LIVE = "live"
        const val OP_BACK = "android:run_any_in_background"
        /** «Inicio automático» of HyperOS. Android has no name for it, so it is asked by number. */
        private const val AUTOSTART = 10008
        fun id(pkg: String, what: String) = "app:$pkg:$what"

        @SuppressLint("DiscouragedPrivateApi")
        fun autostart(c: Context, uid: Int, pkg: String): Boolean? = if (!Build.MANUFACTURER.equals("Xiaomi", true)) null else try {
            val m = AppOpsManager::class.java.getMethod("checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java)
            (m.invoke(c.getSystemService(AppOpsManager::class.java), AUTOSTART, uid, pkg) as Int) == AppOpsManager.MODE_ALLOWED
        } catch (_: Throwable) { null }
    }
}
