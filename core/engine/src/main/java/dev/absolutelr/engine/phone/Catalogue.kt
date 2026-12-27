package dev.absolutelr.engine.phone

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.Settings
import dev.absolutelr.engine.Door
import dev.absolutelr.engine.Item
import dev.absolutelr.engine.Place
import dev.absolutelr.engine.Route

/** Everything that LR knows about, in the order in which it is shown. */
class Catalogue(context: Context, hands: Hands) {
    private val app = context.applicationContext
    private val flow = FlowItems(app, hands)
    /** The highest frequency that this screen gives. */
    val top: Int get() = flow.top()
    val items: List<Item> = ScreenItems(app).all + SoundItems(app).all + flow.all + PowerItems(app, hands).all + doors()

    /** The screens of the phone for what LR does not change yet. They open; they are never shown as a control. */
    private fun doors(): List<Item> = listOf(
        door("network", "Conectividad", Place.NETWORK, "redes conexiones internet inalámbricas", Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS),
        door("network.wifi", "Wi‑Fi", Place.NETWORK, "wifi internet red inalámbrica router", Settings.ACTION_WIFI_SETTINGS),
        door("network.bluetooth", "Bluetooth", Place.NETWORK, "auriculares parlante emparejar vincular dispositivos", Settings.ACTION_BLUETOOTH_SETTINGS),
        door("network.data", "Datos móviles", Place.NETWORK, "internet 4g 5g roaming operador antena", Settings.ACTION_NETWORK_OPERATOR_SETTINGS, Settings.ACTION_DATA_ROAMING_SETTINGS),
        door("network.usage", "Uso de datos", Place.NETWORK, "consumo gigas límite", Settings.ACTION_DATA_USAGE_SETTINGS),
        door("network.nfc", "NFC", Place.NETWORK, "pagos sin contacto tarjeta", Settings.ACTION_NFC_SETTINGS),
        door("network.plane", "Modo avión", Place.NETWORK, "vuelo sin conexión", Settings.ACTION_AIRPLANE_MODE_SETTINGS),
        door("network.hotspot", "Zona Wi‑Fi", Place.NETWORK, "compartir internet punto de acceso hotspot anclaje", "android.settings.TETHER_SETTINGS"),
        door("network.vpn", "VPN", Place.NETWORK, "red privada", Settings.ACTION_VPN_SETTINGS),
        door("network.cast", "Transmitir pantalla", Place.NETWORK, "cast duplicar tele tv proyectar", Settings.ACTION_CAST_SETTINGS),

        door("battery", "Batería", Place.BATTERY, "energía consumo autonomía carga", Intent.ACTION_POWER_USAGE_SUMMARY, Settings.ACTION_BATTERY_SAVER_SETTINGS, Settings.ACTION_SETTINGS),
        door("battery.saver", "Ahorro de batería", Place.BATTERY, "economizar bajo consumo energía", Settings.ACTION_BATTERY_SAVER_SETTINGS),
        door("battery.apps", "Batería sin restricciones", Place.BATTERY, "segundo plano optimización apps", Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),

        door("apps", "Aplicaciones", Place.APPS, "apps programas instaladas desinstalar", Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS, Settings.ACTION_APPLICATION_SETTINGS, Settings.ACTION_SETTINGS),
        door("apps.default", "Aplicaciones predeterminadas", Place.APPS, "navegador launcher inicio teléfono mensajes por defecto", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
        door("apps.notices", "Notificaciones", Place.APPS, "avisos alertas globos", "android.settings.ALL_APPS_NOTIFICATION_SETTINGS", "android.settings.NOTIFICATION_SETTINGS"),
        door("apps.unknown", "Instalar apps desconocidas", Place.APPS, "apk orígenes fuentes", Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),

        door("privacy", "Privacidad y seguridad", Place.PRIVACY, "permisos huella bloqueo contraseña", Settings.ACTION_SECURITY_SETTINGS, Settings.ACTION_PRIVACY_SETTINGS, Settings.ACTION_SETTINGS),
        door("privacy.location", "Ubicación", Place.PRIVACY, "gps mapa localización", Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        door("privacy.usage", "Acceso a datos de uso", Place.PRIVACY, "accesos especiales estadísticas", Settings.ACTION_USAGE_ACCESS_SETTINGS),
        door("privacy.overlay", "Mostrar sobre otras apps", Place.PRIVACY, "accesos especiales superposición flotante", Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
        door("privacy.write", "Modificar ajustes del sistema", Place.PRIVACY, "accesos especiales permiso", Settings.ACTION_MANAGE_WRITE_SETTINGS),
        door("privacy.listener", "Acceso a notificaciones", Place.PRIVACY, "accesos especiales leer avisos", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        door("privacy.accessibility", "Accesibilidad", Place.PRIVACY, "talkback servicios lectura ayuda", Settings.ACTION_ACCESSIBILITY_SETTINGS),

        door("system", "Sistema", Place.SYSTEM, "acerca del teléfono información versión android hyperos", Settings.ACTION_DEVICE_INFO_SETTINGS, Settings.ACTION_SETTINGS),
        door("system.update", "Actualización del sistema", Place.SYSTEM, "versión ota hyperos descargar", "android.settings.SYSTEM_UPDATE_SETTINGS"),
        door("system.storage", "Almacenamiento", Place.SYSTEM, "espacio memoria lugar archivos liberar", Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
        door("system.files", "Archivos grandes y duplicados", Place.SYSTEM, "liberar espacio limpiar descargas videos fotos", StorageManager.ACTION_MANAGE_STORAGE),
        door("system.language", "Idioma", Place.SYSTEM, "lenguaje español región", Settings.ACTION_LOCALE_SETTINGS),
        door("system.keyboard", "Teclado", Place.SYSTEM, "escritura gboard entrada", Settings.ACTION_INPUT_METHOD_SETTINGS),
        door("system.date", "Fecha y hora", Place.SYSTEM, "reloj zona horaria", Settings.ACTION_DATE_SETTINGS),
        door("system.accounts", "Cuentas", Place.SYSTEM, "google sincronizar", Settings.ACTION_SYNC_SETTINGS),
        door("system.developer", "Opciones de desarrollador", Place.SYSTEM, "depuración usb adb programador", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
        door("settings", "Ajustes del teléfono", Place.SYSTEM, "originales xiaomi android todos configuración", Settings.ACTION_SETTINGS),
    )

    private fun door(id: String, title: String, place: Place, words: String, vararg actions: String) = Door(id, title, place, words.split(' '), actions.map { Route(it) })
}

/** Opens the screens of the phone. */
class Doorman(context: Context) {
    private val app = context.applicationContext

    private fun intent(r: Route) = Intent(r.action).apply { if (r.mine) data = Uri.parse("package:${app.packageName}") }

    /** The first one that exists on this phone and lets others open it. */
    fun find(all: List<Route>): Route? = all.firstOrNull { r ->
        try { app.packageManager.resolveActivity(intent(r), 0)?.activityInfo?.let { it.exported && it.enabled } == true } catch (_: Exception) { false }
    }

    /** False if none of them could be opened. */
    fun open(from: Context, all: List<Route>): Boolean {
        for (r in all) try { from.startActivity(intent(r)); return true } catch (_: Exception) { }
        return false
    }
}
