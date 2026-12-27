package dev.absolutelr.system.phone

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import androidx.compose.runtime.Immutable
import dev.absolutelr.hole.Brake
import dev.absolutelr.system.App
import dev.absolutelr.system.BuildConfig
import dev.absolutelr.system.link.Link
import dev.absolutelr.system.data.Zone
import dev.absolutelr.system.link.LinkState
import dev.absolutelr.system.panel.IslandRoom
import dev.absolutelr.system.panel.Diary
import dev.absolutelr.system.panel.PanelService
import dev.absolutelr.system.panel.Place
import dev.absolutelr.system.panel.PanelWindow
import dev.absolutelr.system.panel.Trail
import dev.absolutelr.wall.HoleWallpaper
import android.app.WallpaperManager
import dev.absolutelr.system.ui.HoleReport
import java.io.File
import java.util.Locale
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
            service(app),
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
                Fact("Grabador de Xiaomi", version(app, "com.miui.screenrecorder") ?: HIDDEN, app.phone.recorder.report),
                Fact("App Temas", themes ?: HIDDEN, "De su versión depende que acepte un tema propio (.mtz)"),
            )),
            Facts("Pantalla y movimiento", listOf(
                Fact("Frecuencias", screen.supportedModes.map { it.refreshRate.roundToInt() }.distinct().sorted().joinToString(", ") + " Hz", "Ahora: ${screen.refreshRate.roundToInt()} Hz"),
                Fact("Desenfoque entre ventanas", if (app.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled) "Disponible" else "No disponible", "El ahorro de batería lo apaga"),
                Fact("Escala de animaciones", "${scale(Settings.Global.WINDOW_ANIMATION_SCALE)} ventana · ${scale(Settings.Global.TRANSITION_ANIMATION_SCALE)} transición · ${scale(Settings.Global.ANIMATOR_DURATION_SCALE)} apps"),
                Fact("Brillo guardado", "${app.phone.brightnessRaw()}", "Rango ${app.phone.brightnessRange}"),
            )),
            Facts("Panel LR", listOf(
                Fact("Versión", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"),
                PanelWindow.fluid.let { f -> if (f == null) Fact("Movimiento", "Todavía sin medir", "Abrí y cerrá el panel una vez") else Fact("Movimiento", f.text(), "Primer cuadro en ${f.firstMs} ms, a ${f.hz} Hz") },
                PanelWindow.trial.let { t -> if (t == null) Fact("Prueba de fluidez", "Sin hacer") else Fact("Prueba de fluidez (${t.cycles} veces)", t.fluid?.text() ?: "Sin datos", "Memoria de la app: ${t.memoryBefore} MB antes, ${t.memoryAfter} MB después") },
                HoleReport.last.let { h -> if (h == null) Fact("Agujero negro", "Sin medir", "Dejá el panel abierto un par de segundos") else Fact("Agujero negro", "${h.fps} cuadros por segundo a ${h.width} × ${h.height}", String.format(Locale("es", "AR"), "%.1f ms por cuadro", h.cost) + when (h.brake) { Brake.NONE -> ""; Brake.BATTERY -> ", bajado por la batería"; Brake.HEAT -> ", bajado por el calor"; Brake.SLOW -> ", bajado para no trabar" } + if (HoleReport.stumbles > 0) "; se detuvo y volvió a arrancar ${HoleReport.stumbles} veces" else "") },
                island(app),
                Fact("Pantalla de bloqueo", if (app.prefs.look.value.lock) "El panel también responde" else "Ahí responde HyperOS", Veil.read(app, true).let { v -> if (!v.any) "Android: sin notificaciones" else if (v.private) "Android: notificaciones con su contenido" else "Android: notificaciones sin su contenido" }),
                Fact("Fondo animado", wallpaper(app)),
                Fact("Notificaciones LR", if (!app.notices.allowed()) "Sin acceso" else if (app.prefs.look.value.notices) "Con acceso, página activa" else "Con acceso, página apagada", if (!app.notices.allowed()) null else if (NoticeAccess.live != null) "Android la tiene conectada" else "Android no la tiene conectada"),
            )),
            Facts("Modos de batería", modes(app.phone.modes)),
            Facts("Últimos movimientos del panel", listOf(Fact("Registro", Trail.text().ifEmpty { "Nada todavía" }))),
        )
    }

    /** Where Android has the animated wallpaper of LR. */
    fun wallpaper(app: App): String = try {
        val m = app.getSystemService(WallpaperManager::class.java)
        val me = HoleWallpaper.name(app)
        fun has(where: Int) = if (Build.VERSION.SDK_INT >= 34) m.getWallpaperInfo(where)?.component == me else m.wallpaperInfo?.component == me
        val home = has(WallpaperManager.FLAG_SYSTEM)
        val lock = Build.VERSION.SDK_INT >= 34 && has(WallpaperManager.FLAG_LOCK)
        // without one of its own, the lock screen of Android shows the one of the home
        when { lock && home -> "Puesto en el inicio y en el bloqueo"; lock -> "Puesto en la pantalla de bloqueo"; home -> "Puesto en el inicio; en el bloqueo también, si no tiene uno propio"; else -> "Sin poner" }
    } catch (_: Exception) { "No se pudo saber" }

    /** Whose is the middle of the bar right now, and why. */
    private fun island(app: App): Fact {
        val look = app.prefs.look.value
        val why = app.island.why()
        val free = look.room == IslandRoom.ALWAYS || look.room == IslandRoom.AUTO && why != null
        return Fact(
            "Lugar de la isla", if (look.zone == Zone.OFF) "Libre: LR no usa la barra" else if (free) "Libre" else "Cubierto por la franja de LR",
            listOfNotNull(look.room.title, if (look.room == IslandRoom.AUTO) why ?: "nada indica que haya una isla" else null, PanelWindow.span).joinToString(" · "),
        )
    }

    /** The permission, the connection and the work, each one asked to whoever knows it; and what ended it the last times. */
    private fun service(app: App): Facts {
        val on = PanelService.enabled(app)
        val seen = PanelService.seen(app)
        val d = app.diary
        fun yes(b: Boolean?) = when (b) { true -> "Permitido"; false -> "No permitido"; null -> HIDDEN }
        return Facts("Servicio del panel", buildList {
            add(Fact("Permiso de accesibilidad", if (on) "Dado" else "No dado"))
            add(Fact("Conexión", if (PanelService.running.value) "Conectado desde ${Diary.date(d.since)}" else if (on) "Sin conexión: Android lo llama «No funciona correctamente»" else "Apagado", if (seen != null) "Android también lo tiene conectado" else "Android no lo tiene conectado"))
            add(Fact("Trabajo", when (PanelService.place.value) { Place.LISTENING -> "Esperando el gesto"; Place.RESTING -> "Apartado a propósito"; Place.PREPARING -> "Preparándose"; Place.FAILED -> "No pudo mostrarse"; null -> "Ninguno" }))
            // see res/xml/panel_service.xml
            if (seen != null) add(Fact("Tipo que ve Android", "${seen.feedbackType}", if (seen.feedbackType and 7 != 0) "Entra en la lista de apps que el limpiador de Xiaomi no cierra" else "Queda fuera de la lista de apps que el limpiador de Xiaomi no cierra: apagá y prendé el servicio"))
            if (Xiaomi.here) add(Fact("Inicio automático", yes(Xiaomi.autostart(app)), "Sin él, HyperOS no deja que Android reinicie el servicio"))
            add(Fact("Batería", if (app.getSystemService(ActivityManager::class.java).isBackgroundRestricted) "Uso de fondo restringido" else "Sin restricción de fondo de Android"))
            if (d.cardless) add(Fact("Tarjeta en recientes", "LR System ya no la deja", "En este teléfono, sacarla cerraba el panel"))
            val all = d.exits()
            if (all.isEmpty()) add(Fact("Cierres de la app", "Ninguno registrado por Android"))
            all.take(6).forEachIndexed { i, x ->
                add(Fact(if (i == 0) "Último cierre, ${Diary.date(x.at)}" else "Cierre anterior, ${Diary.date(x.at)}", x.cause.title, listOfNotNull("código ${x.reason}", x.said.ifEmpty { null }, x.connected?.let { if (it) "con el servicio conectado" else "sin el servicio" }, x.trace).joinToString(" · ")))
            }
            d.fault?.let { add(Fact("Último error propio", it)) }
        })
    }

    private fun modes(m: Modes): List<Fact> {
        fun last(id: String) = m.last[id]?.let { o ->
            val what = if (o.want) "prender" else "apagar"
            buildString {
                append("Último intento, $what: ")
                append(if (o.done) "hecho" else if (o.denied) "HyperOS no lo permite sin «Depuración USB (ajustes de seguridad)»" else "no funcionó")
                append(" en ${o.ms} ms")
                if (o.way != null) append(", por ${o.way.title}")
                if (id == "saver" && o.way == Way.KEY) append(if (o.reacted) "; HyperOS prendió o apagó el resto por su cuenta" else "; el ahorro de Android se cambió aparte")
                if (id == "performance") append(if (o.before.isEmpty()) "; Android no muestra los límites del procesador" else "; límites del procesador: ${Modes.ghz(o.before)} → ${Modes.ghz(o.after)}")
            }
        } ?: "Sin usar desde que arrancó la app"
        fun state(on: Boolean) = if (on) "Activado" else "Desactivado"
        return listOf(
            Fact("Origen", if (m.native) "Los de Xiaomi (centro de batería de HyperOS)" else "Este teléfono no tiene los de Xiaomi: se usa el ahorro de Android"),
            Fact("Ahorro de batería", state(m.saver), last("saver")),
            Fact("Rendimiento", if (m.native) state(m.performance) else "No existe acá", last("performance")),
            Fact("Ahorro extremo", state(m.extreme), "LR System lo muestra y nunca lo cambia"),
            Fact("Límite actual del procesador", Modes.ghz(Modes.limits()), "Lo decide HyperOS. LR System solo lo lee"),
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
