package dev.absolutelr.gaming.ai

import android.content.Context
import android.os.Build
import android.os.PowerManager
import dev.absolutelr.gaming.App
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.perf.ThermalSensors
import dev.absolutelr.gaming.session.SessionHead
import dev.absolutelr.gaming.session.Telemetry
import dev.absolutelr.sysinfo.BatteryReader
import dev.absolutelr.sysinfo.Quality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** One thing that this phone may or may not say. [group]: where it comes from. */
data class Finding(val group: String, val name: String, val what: String, val value: String?, val quality: Quality, val note: String, /** as a number, for the report */ val raw: Float? = null, val followed: Source? = null)

/** Asks this phone, one by one, what it lets be measured. Nothing is assumed from its model. */
object Survey {
    private fun c(v: Float) = String.format(Locale.getDefault(), "%.1f °C", v)

    suspend fun run(app: App): List<Finding> = withContext(Dispatchers.IO) {
        val out = ArrayList<Finding>()
        val linked = Link.usable && Link.ready(2500)
        val power = app.getSystemService(PowerManager::class.java)
        val b = BatteryReader(app).read().temperatureC
        out += Finding("Temperaturas", "Batería", "Temperatura de la batería", b.value?.let(::c), b.quality, "La informa el cargador de la batería a cualquier app. Atrasa varios minutos respecto del chip.", b.value, Source.BATTERY)
        val heat = if (linked) Link.dump("thermalservice") else ""
        val sensors = ThermalSensors.parse(heat)
        for (s in sensors.filter { it.type in 0..5 || it.type in 9..15 }) {
            val real = s.value in 5f..130f
            out += Finding("Temperaturas", s.name, s.what, if (real) c(s.value) else null, if (real) Quality.MEASURED else Quality.UNAVAILABLE, when (s.type) {
                3 -> "Sensor «carcasa» del fabricante: no es la superficie, es un cálculo con termistores internos." + (s.severe?.let { " Android recorta fuerte a los ${c(it)}." } ?: "")
                0, 1, 9, 14 -> "Temperatura interna del chip: 70 u 80 °C son normales jugando. No se compara con los 43 °C."
                else -> "Publicado por el fabricante."
            } + (if (!real) " Informa un valor imposible: está apagado." else ""), s.value, if (s.type == 3 && real) Source.SKIN else null)
        }
        if (sensors.none { it.type == 3 }) out += Finding("Temperaturas", "Carcasa", "Sensor de carcasa", null, Quality.UNAVAILABLE, if (linked) "El fabricante no lo publica. Se sigue la batería." else "Hace falta el enlace avanzado para verlo.")
        out += Finding("Temperaturas", "Superficie", "Lo que toca la mano", null, Quality.UNAVAILABLE, "Ningún teléfono la mide: solo se puede saber con un termómetro externo.")

        val now = power.getThermalHeadroom(0); delay(650); val soon = power.getThermalHeadroom(60)
        val known = now.isFinite()
        out += Finding("Android", "Margen térmico", "Cuánto falta para un recorte severo", if (known) String.format(Locale.getDefault(), "%.2f de 1", now) else null, if (known) Quality.ESTIMATED else Quality.UNAVAILABLE,
            if (known) "Cálculo de Android: cada 0,10 son unos 3 °C del sensor de carcasa." + (if (soon.isFinite()) String.format(Locale.getDefault(), " En un minuto: %.2f.", soon) else "") else "Android no puede calcularlo: el fabricante no publicó un sensor de carcasa con límite.", now.takeIf { it.isFinite() })
        out += Finding("Android", "Estado térmico", "Si Android ya está recortando", listOf("Normal", "Leve", "Moderado", "Severo", "Crítico", "Emergencia", "Apagado").getOrNull(power.currentThermalStatus), Quality.MEASURED, "Lo declara el sistema a cualquier app.", power.currentThermalStatus.toFloat())

        val gpu = Telemetry(app).let { t -> t.read(); delay(300); t.read() }
        out += Finding("Procesadores", "Uso de GPU", "Controlador Adreno", gpu.gpu.value?.let { "${it.toInt()} %" }, gpu.gpu.quality, gpu.gpu.note ?: "", gpu.gpu.value)
        out += Finding("Procesadores", "Uso de CPU", "Todos los núcleos", gpu.cpu.value?.let { "${it.toInt()} %" }, gpu.cpu.quality, gpu.cpu.note ?: "", gpu.cpu.value)
        out += Finding("Procesadores", "Frecuencia de la CPU", "Núcleo más rápido", gpu.cpuMhz.value?.let { "$it MHz" }, gpu.cpuMhz.quality, gpu.cpuMhz.note ?: "", gpu.cpuMhz.value?.toFloat())

        val possible = if (linked) Captain.limitPossible() else null
        val works = app.vault.phone.value.limitWorks
        out += Finding("Ajustes", "Límite de FPS en vivo", "Modo de juego de Android", when { works == true -> "Funciona"; works == false || possible == false -> null; linked -> "Se comprueba jugando"; else -> null }, if (works == true) Quality.MEASURED else if (works == false || possible == false || !linked) Quality.UNAVAILABLE else Quality.ESTIMATED,
            when { works == true -> "Comprobado en este teléfono: el juego cumplió el límite."; works == false -> "Android lo acepta y el juego no lo cumple. LR AI usa la frecuencia de pantalla en su lugar."; possible == false -> "El fabricante lo apagó en este sistema. LR AI usa la frecuencia de pantalla en su lugar."; linked -> "La primera vez que LR AI lo use va a medir si el juego lo cumple."; else -> "Hace falta el enlace avanzado." })
        if (linked) Captain.defaultLimit()?.let { out += Finding("Ajustes", "Límite de Android para todos los juegos", "Activo en este sistema", "$it FPS", Quality.MEASURED, "Desde Android 15 un teléfono puede limitar todos los juegos. Se apaga en Opciones de desarrollador, «Inhabilitar la velocidad de fotogramas predeterminada para juegos».", it.toFloat()) }
        out += Finding("Ajustes", "Frecuencias de pantalla", "Las que se pueden pedir", app.engine.rates().joinToString(", ") + " Hz", Quality.MEASURED, "HyperOS puede no hacer caso en algunos juegos: durante la sesión se ve la real.")

        if (linked) {
            val zones = Link.zones().lines().map { it.split('\t') }.filter { it.size == 3 }
            val open = zones.filter { z -> z[2].toFloatOrNull() != null }
            out += Finding("Núcleo del sistema", "Zonas térmicas", "Sensores internos del chip y la placa", if (open.isEmpty()) null else "${open.size} de ${zones.size}", if (open.isEmpty()) Quality.UNAVAILABLE else Quality.MEASURED,
                if (zones.isEmpty()) "Este sistema no muestra ninguna." else if (open.isEmpty()) "Hay ${zones.size}, y el sistema no las deja leer ni por ADB: haría falta root." else open.take(24).joinToString(", ") { z -> "${z[1]} ${z[2].toFloat().let { v -> if (v > 1000) v / 1000 else v }.toInt()}°" })
            if (Build.MANUFACTURER.equals("Xiaomi", true)) {
                val board = Link.read("/sys/class/thermal/thermal_message/board_sensor_temp").trim().toFloatOrNull()?.let { if (it > 1000) it / 1000 else it }?.takeIf { it in 5f..90f }
                out += Finding("Núcleo del sistema", "Sensor de placa de Xiaomi", "El que usa HyperOS para decidir sus recortes", board?.let(::c), if (board != null) Quality.MEASURED else Quality.UNAVAILABLE, if (board != null) "Leído directo del sistema." else "HyperOS no deja leerlo por ADB.", board)
            }
        }
        out
    }

    /** Everything that is known, in a file that a person or another program can check. No accounts, no identifiers of the phone. */
    fun report(app: App, found: List<Finding>, heads: List<SessionHead>, games: Collection<GameMemory>, phone: PhoneMemory): JSONObject {
        fun f(v: Float?) = v?.takeIf { it.isFinite() }?.let { Math.round(it * 100) / 100.0 } ?: JSONObject.NULL
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        return JSONObject()
            .put("formato", "lr-gaming-informe/1").put("fecha", System.currentTimeMillis())
            .put("app", JSONObject().put("paquete", app.packageName).put("version", info.versionName).put("compilacion", info.longVersionCode))
            .put("telefono", JSONObject().put("fabricante", Build.MANUFACTURER).put("modelo", Build.MODEL).put("dispositivo", Build.DEVICE).put("chip", if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else "").put("android", Build.VERSION.RELEASE).put("sdk", Build.VERSION.SDK_INT).put("sistema", Build.VERSION.INCREMENTAL).put("pantalla_hz", JSONArray(app.engine.rates())))
            .put("enlace", JSONObject().put("estado", Link.state.value.name).put("uid", Link.uid).put("void_adb_instalado", Captain.rival(app)))
            .put("mediciones_posibles", JSONArray().apply { found.forEach { x -> put(JSONObject().put("grupo", x.group).put("nombre", x.name).put("que_es", x.what).put("valor", x.value ?: JSONObject.NULL).put("numero", f(x.raw)).put("calidad", when (x.quality) { Quality.MEASURED -> "medido"; Quality.ESTIMATED -> "estimado"; Quality.UNAVAILABLE -> "no disponible" }).put("nota", x.note)) } })
            .put("aprendido_del_telefono", AiCodec.write(phone))
            .put("aprendido_de_cada_juego", JSONArray().apply { games.forEach { put(AiCodec.write(it)) } })
            .put("sesiones", JSONArray().apply {
                heads.take(60).forEach { h -> put(JSONObject().put("juego", h.pkg).put("inicio", h.start).put("segundos", h.seconds).put("perfil", h.profile).put("fps_promedio", f(h.summary.avgFps)).put("fps_1_por_ciento", f(h.summary.lowFps)).put("estabilidad", f(h.summary.steadiness)).put("caidas", h.summary.drops).put("temp_max", f(h.summary.maxTemp)).put("temp_sensor", h.summary.maxTempFrom?.name ?: JSONObject.NULL).put("consumo_w_estimado", f(h.summary.avgPowerW))) }
            })
    }

    /** Saves the report in Downloads and hands over its address, to share it. */
    fun save(c: Context, text: String): android.net.Uri? = try {
        val name = "LR-Gaming-informe-${java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(java.util.Date())}.json"
        val v = android.content.ContentValues().apply { put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name); put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/json"); put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/LR Gaming") }
        c.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)?.also { u -> c.contentResolver.openOutputStream(u)!!.use { it.write(text.toByteArray()) } }
    } catch (_: Exception) { null }
}
