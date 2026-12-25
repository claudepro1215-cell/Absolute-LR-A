package dev.absolutelr.capabilities

import android.os.Build
import java.util.concurrent.TimeUnit

/** Which phone this is. [hyper] is null when it is not a Xiaomi, or when it does not say. */
data class Handset(val name: String, val code: String, val android: String, val patch: String, val hyper: String?, val xiaomi: Boolean, val build: String) {
    /** How to call the settings of the phone. */
    val settings: String get() = if (xiaomi) "Ajustes de Xiaomi" else "Ajustes de Android"

    companion object {
        /** Known at once, without [hyper]. */
        fun quick() = Handset(
            name = "${Build.MANUFACTURER} ${Build.MODEL}", code = Build.DEVICE, android = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", patch = Build.VERSION.SECURITY_PATCH,
            hyper = null, xiaomi = Build.MANUFACTURER.equals("Xiaomi", true), build = Build.FINGERPRINT,
        )

        /** Starts `getprop`, which any app may read: never from the main thread. */
        fun full(): Handset = quick().let { q -> if (!q.xiaomi) q else q.copy(hyper = (prop("ro.mi.os.version.incremental") ?: prop("ro.mi.os.version.name") ?: prop("ro.miui.ui.version.name"))) }

        private fun prop(name: String): String? = try {
            val p = ProcessBuilder("getprop", name).redirectErrorStream(true).start()
            p.outputStream.close()
            val said = p.inputStream.bufferedReader().readText().trim()
            if (!p.waitFor(1, TimeUnit.SECONDS)) p.destroy()
            said.ifEmpty { null }
        } catch (_: Exception) { null }
    }
}
