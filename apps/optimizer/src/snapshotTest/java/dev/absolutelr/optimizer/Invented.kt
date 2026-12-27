package dev.absolutelr.optimizer

import dev.absolutelr.adaptive.Behind
import dev.absolutelr.adaptive.Binned
import dev.absolutelr.adaptive.Census
import dev.absolutelr.adaptive.Closing
import dev.absolutelr.adaptive.CpuLoad
import dev.absolutelr.adaptive.CpuWay
import dev.absolutelr.adaptive.Day
import dev.absolutelr.adaptive.Doctor
import dev.absolutelr.adaptive.Exit
import dev.absolutelr.adaptive.Facts
import dev.absolutelr.adaptive.Litter
import dev.absolutelr.adaptive.MemoryMap
import dev.absolutelr.adaptive.Mood
import dev.absolutelr.adaptive.Note
import dev.absolutelr.adaptive.Packed
import dev.absolutelr.adaptive.Paper
import dev.absolutelr.adaptive.Prepared
import dev.absolutelr.adaptive.Reloads
import dev.absolutelr.adaptive.Return
import dev.absolutelr.adaptive.Room
import dev.absolutelr.adaptive.Rule
import dev.absolutelr.adaptive.Sample
import dev.absolutelr.adaptive.Scrap
import dev.absolutelr.adaptive.Sensor
import dev.absolutelr.adaptive.Speeds
import dev.absolutelr.adaptive.Spent
import dev.absolutelr.adaptive.Starter
import dev.absolutelr.adaptive.Used
import dev.absolutelr.adaptive.Working
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.link.LinkState
import dev.absolutelr.optimizer.phone.AppInfo
import dev.absolutelr.optimizer.phone.Card
import dev.absolutelr.optimizer.phone.GpuNow
import dev.absolutelr.optimizer.phone.Left
import dev.absolutelr.optimizer.phone.Size
import dev.absolutelr.optimizer.phone.Traffic
import dev.absolutelr.optimizer.phone.Vital
import dev.absolutelr.optimizer.ui.Access
import dev.absolutelr.optimizer.ui.Asks
import dev.absolutelr.optimizer.ui.Deck
import dev.absolutelr.optimizer.ui.Glance
import dev.absolutelr.optimizer.ui.Loads
import dev.absolutelr.optimizer.ui.Own
import dev.absolutelr.optimizer.ui.Portrait
import dev.absolutelr.optimizer.ui.Trace
import dev.absolutelr.optimizer.work.Choices
import dev.absolutelr.optimizer.work.Line
import dev.absolutelr.optimizer.work.Moves
import dev.absolutelr.sysinfo.BatterySnapshot
import dev.absolutelr.sysinfo.CpuCluster
import dev.absolutelr.sysinfo.Reading
import dev.absolutelr.sysinfo.ThermalLevel
import kotlin.math.sin

/** A phone that does not exist, with numbers that could be the ones of a 12T Pro. Only for the pictures: nothing of this is in the app. */
object Invented {
    private val now = System.currentTimeMillis(); private const val HOUR = 3_600_000L
    private val names = listOf("com.whatsapp" to "WhatsApp", "com.instagram.android" to "Instagram", "com.google.android.youtube" to "YouTube", "com.spotify.music" to "Spotify", "com.zhiliaoapp.musically" to "TikTok", "com.supercell.clashroyale" to "Clash Royale", "com.android.chrome" to "Chrome", "com.google.android.apps.maps" to "Maps", "com.facebook.katana" to "Facebook", "com.miui.gallery" to "Galería", "com.miui.home" to "Inicio de Xiaomi", "com.google.android.gms" to "Servicios de Google Play")
    private val apps = names.mapIndexed { i, (p, t) -> p to AppInfo(p, 10_100 + i, t, i >= 9, true, i < 10, t == "Clash Royale", i >= 10) }.toMap()

    val memory = MemoryMap.parse("MemTotal: 7527424 kB\nMemFree: 312000 kB\nMemAvailable: 2968000 kB\nBuffers: 5000 kB\nCached: 2710000 kB\nAnonPages: 2380000 kB\nShmem: 96000 kB\nSReclaimable: 190000 kB\nSwapTotal: 6291452 kB\nSwapFree: 3870000 kB")
    fun vital(level: Int = 72, hot: Boolean = false, room: Room = Room.NORMAL) = Vital(
        now, memory, room, 330_000, CpuLoad(CpuWay.IDLE, 23f, listOf(31f, 28f, 36f, 22f, 18f, 9f, 12f, 4f)),
        listOf(CpuCluster(listOf(0, 1, 2, 3), 1171, 307, 2016, "walt"), CpuCluster(listOf(4, 5, 6), 1536, 633, 2746, "walt"), CpuCluster(listOf(7), 787, 787, 3187, "walt")), GpuNow(285, 900, 14),
        BatterySnapshot(Reading.measured(level), Reading.measured("Descargando"), Reading.measured("Batería"), Reading.measured(if (hot) 44.1f else 31.4f), Reading.measured(4012), Reading.measured(-612), Reading.estimated(-2.45f), Reading.measured(3510), Reading.measured(412), Reading.measured("Buena")),
        dev.absolutelr.sysinfo.ThermalSnapshot(Reading.measured(if (hot) ThermalLevel.MODERATE else ThermalLevel.NONE), Reading.estimated(if (hot) 0.97f else 0.52f), Reading.unavailable("x")), 71_400_000_000, 233_000_000_000, 120,
    )
    private fun wave(n: Int, mid: Float, by: Float, seed: Int) = List(n) { i -> mid + by * (sin(i * 0.21f + seed) * 0.6f + sin(i * 0.83f + seed * 2) * 0.4f) }

    private val census = Census.parse("9000\t100\n" + listOf(
        "10\t10100\t905\t168000\t61000\t900\t1\tcom.whatsapp", "11\t10101\t920\t310000\t142000\t2000\t1\tcom.instagram.android", "12\t10101\t930\t44000\t12000\t90\t1\tcom.instagram.android:mqtt", "13\t10102\t950\t221000\t98000\t700\t1\tcom.google.android.youtube", "14\t10103\t200\t188000\t20000\t1500\t1\tcom.spotify.music",
        "15\t10104\t940\t402000\t160000\t800\t1\tcom.zhiliaoapp.musically", "16\t10106\t700\t205000\t33000\t600\t1\tcom.android.chrome", "17\t10107\t960\t140000\t51000\t100\t1\tcom.google.android.apps.maps", "18\t10108\t500\t156000\t40000\t2100\t1\tcom.facebook.katana", "19\t10110\t100\t171000\t9000\t3000\t1\tcom.miui.home", "20\t10111\t100\t236000\t80000\t5000\t1\tcom.google.android.gms", "1\t1000\t-900\t402000\t60000\t90000\t1\tandroid",
    ).joinToString("\n"))!!
    private val earlier = Census.parse("7000\t100\n" + listOf("14\t10103\t200\t188000\t20000\t1484\t1\tcom.spotify.music", "18\t10108\t500\t156000\t40000\t2084\t1\tcom.facebook.katana", "19\t10110\t100\t171000\t9000\t2994\t1\tcom.miui.home", "20\t10111\t100\t236000\t80000\t4993\t1\tcom.google.android.gms", "1\t1000\t-900\t402000\t60000\t89960\t1\tandroid").joinToString("\n"))!!
    private val loads = census.apps(earlier) { Census.named(it.name) }
    private val used = mapOf("com.whatsapp" to 0.4f, "com.android.chrome" to 1.1f)
    private val day = Day(now - 24 * HOUR, now, names.mapIndexed { i, (p, _) -> p to Used(p, (110 - i * 9) * 60_000L, if (i == 8) 11 * HOUR else if (i == 3) 2 * HOUR else 0, now - (used[p] ?: (2f + i)).times(HOUR).toLong(), 5) }.toMap(), 5 * HOUR, 40, "com.miui.home")

    /** µAh at each half hour of the day: it charges at dawn, rests until nine and is used until one. */
    private fun left(h: Int): Long = if (h < 2) 600_000L - h * 130_000 else if (h < 18) 4_800_000L - (h - 8) * 17_000 else 4_630_000L - (h - 18) * 130_000
    /** Eight days: four without anything, and four with MAX, which gives a little and does not do miracles. */
    val samples: List<Sample> = (0 until 8 * 48).map { i ->
        val at = now - (8 * 48 - i) * HOUR / 2; val max = i >= 4 * 48; val hour = i / 2 % 24; val lit = hour in 9..23; val charge = hour in 1..3; val r = java.util.Random(i.toLong())
        Sample(at, i * HOUR / 2, (2550 + (if (max) 260 else 0) + r.nextInt(520) - (if (lit) 350 else 0)), 7351, 300, 2300, 20 + (hour * 3) % 75, charge, if (charge) null else left(i % 48), 30f + r.nextFloat() * 3 + (if (lit) 2 else 0), 0, 70_000 - i * 20, 20, if (lit) 80 + r.nextInt(20) else 0, if (lit) r.nextInt(if (max) 2 else 3) else 0, 3, if (max) "max" else "")
    }

    fun deck(access: Access = Access(LinkState.READY, true, true, true, true, true, true, true, true), profile: String? = "max", hot: Boolean = false, level: Int = 72): Deck = Deck().apply {
        val v = vital(level, hot)
        this.access.value = access; vital.value = v; this.apps.value = Invented.apps; choices.value = Choices(profile, now - 4 * 24 * HOUR, adaptive = profile != null, live = profile != null, custom = mapOf("flow.window" to "0.5", "radio.ble" to "0"), protected = setOf("com.whatsapp"))
        live.value = profile != null; if (hot) moods.value = setOf(Mood.HOT)
        trace.value = Trace(wave(120, 39f, 3f, 1), wave(120, 26f, 16f, 2).map { it.coerceIn(3f, 97f) }, wave(120, 31.4f, 0.4f, 3), wave(120, 2.3f, 1.1f, 4), wave(120, 14f, 9f, 5), wave(120, 0.52f, 0.03f, 6), wave(120, 1200f, 500f, 7))
        if (access.told) loads.value = Loads(now, Invented.loads, access.linked, Closing.choose(Invented.loads, { it in setOf("com.miui.home", "com.google.android.gms", "android") }, { if (it == "com.whatsapp") Rule.PROTECTED else Rule.NORMAL }, { used[it] ?: 5f }, { Return() }), Packed(812_000, 2_421_000))
        if (access.usage) { day.value = Invented.day; traffic.value = Invented.apps.values.associate { it.uid to Traffic(140_000_000L / (it.uid - 10_098), 60_000_000L / (it.uid - 10_098)) } }
        samples.value = Invented.samples; capacity.value = 4_870_000; speeds.value = listOf(Speeds(intArrayOf(300, 1200, 2000), longArrayOf(70, 20, 10)), Speeds(intArrayOf(600, 1600, 2700), longArrayOf(82, 12, 6)), Speeds(intArrayOf(787, 1900, 3187), longArrayOf(93, 5, 2)))
        card.value = Card("Adreno (TM) 730", "V@0676.65", "3.2", "1.3.128"); own.value = Own(118_000, 88, 92, 410f, 6.4f, 0.06f, 3.1f)
        sizes.value = names.take(10).mapIndexed { i, (p, _) -> Size(p, 180_000_000L + i * 30_000_000L, 9_800_000_000L / (i + 1), 900_000_000L / (i + 1)) }; fun scrap(k: Litter, n: String, w: String, mb: Long, days: Long, i: Long) = Scrap(k, n, w, listOf(Paper(i, "/x/$n", mb * 1_048_576, now - days * 24 * HOUR)))
        if (access.files) { left.value = listOf(
            Left(scrap(Litter.INSTALLER, "LR-Gaming-v6.apk", "Download", 14, 12, 1), "Ya instalada, la misma versión"), Left(scrap(Litter.INSTALLER, "LR-System-v5.apk", "Download", 11, 31, 2), "Más vieja que la que tenés"), Left(scrap(Litter.INSTALLER, "juego-completo.xapk", "Telegram › Telegram Files", 1_840, 64, 3), "Paquete de varios instaladores"),
            Left(scrap(Litter.HALF, "video-largo.mp4.crdownload", "Download", 612, 9, 4), null), Left(scrap(Litter.ORPHAN, "com.app.vieja", "Android › media", 238, 200, 5), null)); bin.value = listOf(Binned(9, "LR-Center-v2.apk", 9_400_000, now - 2 * 24 * HOUR)) }
        grown.value = now - 5 * 24 * HOUR to mapOf("com.zhiliaoapp.musically" to 1240L, "com.whatsapp" to 410L)
        spent.value = 5000 to listOf(Spent(10_101, 412f, 380f, 32f), Spent(10_104, 380f, 371f, 9f), Spent(10_108, 170f, 12f, 158f), Spent(10_100, 96f, 60f, 36f)); sensors.value = listOf(Sensor("CPU0", 0, 47.2f, 0, 95f), Sensor("GPU0", 1, 41.8f, 0, 95f), Sensor("skin", 3, 34.6f, 0, 46f), Sensor("battery", 2, 31.4f, 0, 60f))
        working.value = listOf(Working("com.spotify.music", "com.spotify.music.MediaService", "com.spotify.music", true, true, 4_200, 2), Working("com.facebook.katana", "com.facebook.katana.push.Mqtt", "com.facebook.katana:mqtt", false, true, 39_000, 0), Working("com.facebook.katana", "com.facebook.katana.Sync", "com.facebook.katana", false, false, 800, 0)); boots.value = setOf("com.whatsapp", "com.facebook.katana", "com.spotify.music")
        val exits = List(14) { Exit("com.instagram.android", "com.instagram.android", now - it * HOUR, 3, 0, 400, "") } + List(7) { Exit("com.google.android.apps.maps", "x", now - it * 2 * HOUR, 13, 0, 400, "OneKeyClean") }; this.exits.value = exits
        report.value = Doctor.look(Facts(now, name = { Invented.apps[it]?.title ?: it }, xiaomi = true, linked = access.linked, memory = memory, room = Room.NORMAL, reloads = Reloads(exits, now - 24 * HOUR), loads = Invented.loads, finish = false, behind = if (access.usage) listOf(Behind("com.facebook.katana", 11.2f, 3f, 84f, 9f)) else null,
            storage = 68_000L to 222_000L, litter = if (access.files) 5 to 2_715L else null, celsius = v.celsius, thermal = if (hot) 2 else 0, health = "Buena", resting = List(9) { 0.7f }, saver = false, hz = 60, top = 120, scales = listOf(0.5f, 0.5f, 0.75f), debug = emptyList(), prepared = listOf(Prepared("com.whatsapp", "speed-profile", "bg-dexopt")), profile = profile, live = true, watch = true, turns = 88 to 92, link = "", tried = 21, refused = listOf("Desenfoque de fondo"),
            starters = if (access.usage) listOf(Starter("com.spotify.music", now - 300 * Starter.DAY, now - 33 * Starter.DAY, true)) else null))
        glance.value = report.value!!.let { r -> Glance(now - 2 * HOUR, r.headline, r.worst, r.findings.size) }
        notes.value = listOf(Note(now - 20 * 60_000, Note.Kind.ENGINE, "Batería baja. Frecuencia máxima: 60 Hz, Desenfoque de fondo: Apagado."), Note(now - 3 * HOUR, Note.Kind.MEMORY, "Cerré TikTok y Maps. Disponible: 1,92 GB → 2,31 GB (+399 MB)."), Note(now - 26 * HOUR, Note.Kind.CHECK, "Hay algo para mirar: Facebook trabaja mucho sin que la uses."))
        portrait.value = Portrait("com.instagram.android", "359.1.0", now - 400 * 24 * HOUR, now - 3 * 24 * HOUR, Size("com.instagram.android", 210_000_000, 1_900_000_000, 640_000_000), 10, Prepared("com.instagram.android", "speed-profile", "bg"), listOf("Cámara" to true, "Micrófono" to true, "Ubicación" to false), true, exits.take(3), emptyList())
    }

    val asks = object : Asks {
        override suspend fun preview(id: String?) = Moves("MAX", listOf(Line("Ventanas", "1×", "0,5×", "Las ventanas tardan la mitad en abrirse y cerrarse"), Line("Cambios de pantalla", "1×", "0,5×", "Pasar de una pantalla a otra tarda la mitad"), Line("Buscar Bluetooth estando apagado", "Activado", "Desactivado", "El teléfono deja de buscar dispositivos con el Bluetooth apagado"), Line("Frecuencia máxima", "60 Hz", "120 Hz", "La pantalla puede llegar a su máximo cuando hay movimiento", Permit.LINK)), 0, 5, 0)
    }
}
