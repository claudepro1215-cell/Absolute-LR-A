package dev.absolutelr.system.phone

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import androidx.compose.runtime.Immutable
import dev.absolutelr.system.App
import dev.absolutelr.system.BuildConfig
import dev.absolutelr.system.link.Link
import dev.absolutelr.system.link.LinkState
import dev.absolutelr.system.panel.PanelService
import dev.absolutelr.system.panel.PanelWindow
import java.io.File
import kotlin.math.roundToInt

@Immutable data class Fact(val name: String, val value: String, val note: String? = null)
@Immutable data class Facts(val title: String, val all: List<Fact>)

/** What this phone lets be changed, asked to the phone itself. It only reads, and what cannot be known is said as such. */
object Audit {
    private const val HIDDEN = "No visible para una app"

    /** Slow (it starts `getprop`): never from the main thread. */
    fun read(app: App): List<Facts> {
        val props = props()
        fun prop(vararg names: String) = names.firstNotNullOfOrNull { props[it]?.takeIf(String::isNotBlank) }
        val r = app.contentResolver
        fun scale(n: String) = Settings.Global.getFloat(r, n, 1f).let { if (it == it.toInt().toFloat()) "${it.toInt()}×" else "$it×" }
        val screen = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val themes = version(app, "com.android.thememanager")
        return listOf(
            Facts("Teléfono", listOf(
                Fact("Modelo", "${Build.MODEL} (${Build.DEVICE})", "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}"),
                Fact("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", "Parche de seguridad ${Build.VERSION.SECURITY_PATCH}"),
                Fact("HyperOS", prop("ro.mi.os.version.name", "ro.miui.ui.version.name") ?: HIDDEN, prop("ro.mi.os.version.incremental") ?: Build.VERSION.INCREMENTAL),
                Fact("Región de la ROM", prop("ro.miui.region", "ro.product.mod_device") ?: HIDDEN),
            )),
            Facts("Acceso al sistema", listOf(
                bootloader(prop("ro.boot.verifiedbootstate"), prop("ro.boot.flash.locked", "ro.secureboot.lockstate")),
                Fact("Root", if (su()) "Hay un «su» instalado" else "No se ve", if (su()) null else "KernelSU y Magisk pueden ocultarlo a las apps"),
                Fact("Shizuku", when (Link.state.value) { LinkState.ABSENT -> "No instalado"; LinkState.STOPPED -> "Instalado, detenido"; LinkState.DENIED -> "Activo, sin permiso para LR System"; LinkState.READY -> "Activo y permitido" }),
            )),
            Facts("Interfaz de HyperOS", listOf(
                Fact("Centro de control", version(app, "miui.systemui.plugin") ?: HIDDEN, "miui.systemui.plugin"),
                Fact("SystemUI", version(app, "com.android.systemui") ?: HIDDEN),
                Fact("Ajustes", version(app, "com.android.settings") ?: HIDDEN),
                Fact("App Temas", themes ?: HIDDEN, "De su versión depende que acepte un tema propio (.mtz)"),
            )),
            Facts("Pantalla y movimiento", listOf(
                Fact("Frecuencias", screen.supportedModes.map { it.refreshRate.roundToInt() }.distinct().sorted().joinToString(", ") + " Hz", "Ahora: ${screen.refreshRate.roundToInt()} Hz"),
                Fact("Desenfoque entre ventanas", if (app.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled) "Disponible" else "No disponible", "El ahorro de batería lo apaga"),
                Fact("Escala de animaciones", "${scale(Settings.Global.WINDOW_ANIMATION_SCALE)} ventana · ${scale(Settings.Global.TRANSITION_ANIMATION_SCALE)} transición · ${scale(Settings.Global.ANIMATOR_DURATION_SCALE)} apps"),
                Fact("Brillo guardado", "${app.phone.brightnessRaw()}", "Rango ${app.phone.brightnessRange}"),
            )),
            Facts("Panel LR", listOf(
                Fact("Servicio", if (PanelService.running.value) "Funcionando" else if (PanelService.enabled(app)) "Activado, sin arrancar" else "Apagado", "LR System ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"),
                PanelWindow.opening?.let { Fact("Última apertura", "Primer cuadro en ${it.firstMs} ms", "${it.late} de ${it.frames} cuadros tarde, a ${it.hz} Hz") } ?: Fact("Última apertura", "Todavía sin medir", "Abrí y cerrá el panel una vez"),
            )),
        )
    }

    private fun bootloader(state: String?, locked: String?) = when {
        state == "orange" || locked == "0" || locked == "unlocked" -> Fact("Bootloader", "Desbloqueado")
        state == "green" || locked == "1" || locked == "locked" -> Fact("Bootloader", "Bloqueado")
        else -> Fact("Bootloader", HIDDEN, "Se ve en Ajustes › Opciones de desarrollador › Estado de Mi Unlock")
    }

    private fun su() = System.getenv("PATH").orEmpty().split(':').any { File(it, "su").exists() }

    private fun version(c: Context, pkg: String): String? = try { c.packageManager.getPackageInfo(pkg, 0).run { versionName ?: longVersionCode.toString() } } catch (_: Exception) { null }

    private fun props(): Map<String, String> = try {
        val p = ProcessBuilder("getprop").redirectErrorStream(true).start()
        p.inputStream.bufferedReader().useLines { parse(it) }
    } catch (_: Exception) { emptyMap() }

    fun parse(lines: Sequence<String>): Map<String, String> = lines.mapNotNull { l ->
        val cut = l.indexOf("]: [")
        if (!l.startsWith("[") || cut < 0) null else l.substring(1, cut) to l.substring(cut + 4).removeSuffix("]")
    }.toMap()

    fun text(all: List<Facts>) = all.joinToString("\n\n") { s -> s.title.uppercase() + "\n" + s.all.joinToString("\n") { "${it.name}: ${it.value}" + (it.note?.let { n -> " ($n)" } ?: "") } }
}
