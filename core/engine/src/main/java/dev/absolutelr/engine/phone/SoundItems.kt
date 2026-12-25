package dev.absolutelr.engine.phone

import android.app.NotificationManager
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.engine.Code
import dev.absolutelr.engine.Control
import dev.absolutelr.engine.Door
import dev.absolutelr.engine.Fact
import dev.absolutelr.engine.Item
import dev.absolutelr.engine.Option
import dev.absolutelr.engine.Place
import dev.absolutelr.engine.Route
import dev.absolutelr.engine.Setting
import dev.absolutelr.engine.Signal
import dev.absolutelr.engine.Sound
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/** The sound. Volumes and modes go through [AudioManager]; the tones through [RingtoneManager], as any clock or phone app does. */
internal class SoundItems(private val app: Context) {
    private val r = app.contentResolver
    private val audio = app.getSystemService(AudioManager::class.java)
    private val notes = app.getSystemService(NotificationManager::class.java)
    private val sound = listOf(Route(Settings.ACTION_SOUND_SETTINGS), Route(Settings.ACTION_SETTINGS))

    // ------------------------------------------------------------ volumes

    private fun volume(id: String, title: String, stream: Int, vararg words: String): Setting<Int> {
        fun range() = audio.getStreamMinVolume(stream)..audio.getStreamMaxVolume(stream).coerceAtLeast(1)
        return Setting(
            id = id, title = title, place = Place.SOUND, words = listOf("volumen") + words,
            control = Control.Slide(::range, true, { v, k -> if (k.last > k.first) (v - k.first).toFloat() / (k.last - k.first) else 0f }, { p, k -> (k.first + p * (k.last - k.first)).roundToInt() }),
            signals = setOf(Signal.VOLUME, Signal.MODE, Signal.QUIET), code = Code.WHOLE,
            read = { audio.getStreamVolume(stream) },
            // no flags: neither the bar of the phone nor a beep for each step
            write = { audio.setStreamVolume(stream, it, 0) },
            text = { v -> if (v == 0) "Sin sonido" else "$v de ${range().last}" },
            // from silence, or to it, the phone changes of mode: Android asks for that permission
            asks = { _, _ -> if (quieted(stream)) Permit.QUIET else null },
            beside = if (stream == AudioManager.STREAM_MUSIC || stream == AudioManager.STREAM_ALARM) ({ v: Int -> if (v < range().last) v + 1 else v - 1 }) else null,
            official = sound,
        )
    }

    /** The bell and the notices do not have a volume of their own while the phone is silent. */
    private fun quieted(stream: Int) = (stream == AudioManager.STREAM_RING || stream == AudioManager.STREAM_NOTIFICATION) && audio.ringerMode == AudioManager.RINGER_MODE_SILENT

    private val media = volume("sound.media", "Multimedia", AudioManager.STREAM_MUSIC, "música", "videos", "juegos")
    private val ring = volume("sound.ring", "Llamadas entrantes", AudioManager.STREAM_RING, "timbre", "ringtone", "llamada")
    private val notice = volume("sound.notice", "Notificaciones", AudioManager.STREAM_NOTIFICATION, "avisos", "mensajes")
    private val alarm = volume("sound.alarm", "Alarmas", AudioManager.STREAM_ALARM, "despertador", "reloj")
    private val call = volume("sound.call", "En llamada", AudioManager.STREAM_VOICE_CALL, "auricular", "voz", "conversación")

    // ------------------------------------------------------------ modes

    private val mode = Setting(
        id = "sound.mode", title = "Modo", place = Place.SOUND, words = listOf("silencio", "vibrar", "vibración", "sonido", "silenciar", "perfil"),
        control = Control.Pick(false) { MODES }, signals = setOf(Signal.MODE), code = Code.WHOLE,
        read = { audio.ringerMode }, write = { audio.ringerMode = it }, text = { v -> MODES.firstOrNull { it.value == v }?.title ?: "Modo $v" },
        asks = { now, want -> if (want == AudioManager.RINGER_MODE_SILENT || now == AudioManager.RINGER_MODE_SILENT) Permit.QUIET else null },
        note = "Silencio también prende No molestar: es como lo hace Android.", official = sound,
    )

    private fun quieter() = notes.currentInterruptionFilter.let { it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }

    private val quiet = Setting(
        id = "sound.quiet", title = "No molestar", place = Place.SOUND, words = listOf("silencio", "concentración", "dormir", "interrupciones", "dnd"),
        control = Control.Switch, signals = setOf(Signal.QUIET), code = Code.FLAG,
        read = ::quieter, write = { notes.setInterruptionFilter(if (it) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL) },
        text = { if (it) "Activado" else "Desactivado" }, always = Permit.QUIET, official = listOf(Route("android.settings.ZEN_MODE_SETTINGS")) + sound,
    )

    // ------------------------------------------------------------ tones

    private val names = ConcurrentHashMap<String, String>()

    private fun tone(id: String, title: String, type: Int, vararg words: String): Setting<String> = Setting(
        id = id, title = title, place = Place.SOUND, words = listOf("tono", "melodía") + words, control = Control.Tone { sounds(type) }, signals = setOf(Signal.TONES), code = Code.TEXT,
        read = { RingtoneManager.getActualDefaultRingtoneUri(app, type)?.toString().orEmpty() },
        write = { RingtoneManager.setActualDefaultRingtoneUri(app, type, if (it.isEmpty()) null else Uri.parse(it)) },
        // Android writes the address down with the title at the end
        same = { a, b -> a.substringBefore('?') == b.substringBefore('?') }, text = ::name, always = Permit.WRITE, official = sound,
    )

    private fun name(address: String): String = if (address.isEmpty()) "Ninguno" else names.getOrPut(address.substringBefore('?')) {
        val uri = Uri.parse(address)
        (try { uri.getQueryParameter("title") } catch (_: Exception) { null }) ?: RingtoneManager.getRingtone(app, uri)?.getTitle(app) ?: "Otro"
    }

    /** The sounds that come with the phone. The ones of the person are chosen in the settings of the phone: to read them, Android asks for access to the files. */
    private fun sounds(type: Int): List<Sound> {
        val m = RingtoneManager(app).apply { setType(type) }
        val found = mutableListOf<Sound>()
        val c = try { m.cursor } catch (_: Exception) { return emptyList() }
        while (c.moveToNext()) {
            val title = c.getString(RingtoneManager.TITLE_COLUMN_INDEX) ?: continue
            val uri = m.getRingtoneUri(c.position)?.toString() ?: continue
            names[uri.substringBefore('?')] = title
            found += Sound(uri, title)
        }
        // the cursor belongs to the manager, which has nobody to close it
        try { c.close() } catch (_: Exception) { }
        return found.distinctBy { it.address }.sortedBy { it.title.lowercase() }
    }

    private val ringtone = tone("sound.tone.ring", "Tono de llamada", RingtoneManager.TYPE_RINGTONE, "timbre", "ringtone")
    private val pling = tone("sound.tone.notice", "Tono de notificación", RingtoneManager.TYPE_NOTIFICATION, "aviso", "mensaje")
    private val wake = tone("sound.tone.alarm", "Tono de alarma", RingtoneManager.TYPE_ALARM, "despertador")

    private val touch = Setting(
        id = "sound.touch", title = "Sonidos al tocar", place = Place.SOUND, words = listOf("toque", "clic", "efectos", "teclas"), control = Control.Switch, signals = setOf(Signal.TOUCH), code = Code.FLAG,
        read = { Settings.System.getString(r, Settings.System.SOUND_EFFECTS_ENABLED) != "0" },
        write = { if (!Settings.System.putString(r, Settings.System.SOUND_EFFECTS_ENABLED, if (it) "1" else "0")) throw IllegalStateException("touch") },
        text = { if (it) "Activado" else "Desactivado" }, always = Permit.WRITE, beside = { !it }, official = sound,
    )

    // ------------------------------------------------------------ only read

    private val output = Fact("sound.output", "Salida de audio", Place.SOUND, listOf("auriculares", "parlante", "bluetooth", "conectado"), setOf(Signal.OUTPUT), {
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapNotNull { d ->
            when (d.type) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Parlantes"
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth"
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Auriculares con cable"
                AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "USB"
                AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI"
                else -> null
            }
        }.distinct().joinToString(" · ").ifEmpty { null }
    })
    private val more = Door("sound.more", "Todo lo demás de Sonido", Place.SOUND, listOf("vibración", "háptica", "ecualizador", "efectos", "dolby", "avanzado"), sound)

    val all: List<Item> = listOf(media, ring, notice, alarm, call, mode, quiet, ringtone, pling, wake, touch, output, more)

    private companion object {
        val MODES = listOf(Option(AudioManager.RINGER_MODE_NORMAL, "Sonido"), Option(AudioManager.RINGER_MODE_VIBRATE, "Vibrar"), Option(AudioManager.RINGER_MODE_SILENT, "Silencio"))
    }
}
