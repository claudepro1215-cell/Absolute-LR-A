package dev.absolutelr.gaming.profile

/** What a change needs before it can be real. */
enum class Need(val label: String) {
    NOTHING("Sin permisos"),
    OVERLAY("Mostrar sobre otras apps"),
    QUIET("Acceso a No molestar"),
    LINK("Shizuku");

    val missing: String get() = "Falta: ${if (this == LINK) label else label.replaceFirstChar(Char::lowercase)}"
}

enum class ModeWish { NONE, PERFORMANCE, BATTERY }
enum class Refresh { SYSTEM, MAX, HZ60 }
enum class Quiet { OFF, PRIORITY, TOTAL }

/** How much room is made before and during a game. The apps that the person protected are never in it, whatever the level. */
enum class Sweep(val title: String, val about: String) {
    NONE("Nada", "No se cierra ninguna app"),
    SHORT("Si falta", "Solo cuando queda poca memoria, y solo hasta recuperar lugar"),
    HEAVY("Pesadas", "Las que esperan y ocupan más de 150 MB"),
    ALL("En espera", "Todas las que esperan sin hacer nada"),
    RELENTLESS("Todas", "También las que tienen algo andando atrás, y se repasa durante la partida"),
}

/** What comes first when the phone heats up. Android's own protections are always there, below all of this. */
enum class Stance(val title: String, val about: String) {
    CARE("Cuida la temperatura", "LR AI baja el ritmo antes de llegar a tu objetivo"),
    LATE("Aguanta más", "LR AI recién actúa a los 45 °C"),
    LAST("Solo emergencias", "LR AI no baja nada hasta que Android declare calor severo"),
}

/**
 * What is done to the phone while a game runs. Everything here is a real switch of Android or of HyperOS, and everything goes back to how
 * it was when the session ends. What no app can do (clocks, governors, voltages, thermal limits) does not appear.
 */
data class Profile(
    val id: String,
    val name: String,
    val summary: String,
    val builtIn: Boolean = false,
    /** Most FPS that the game may draw. 0 = no limit. */ val cap: Int = 0,
    /** Resolution at which the game draws, over its own. 1 = untouched. */ val scale: Float = 1f,
    val mode: ModeWish = ModeWish.NONE,
    val refresh: Refresh = Refresh.SYSTEM,
    val quiet: Quiet = Quiet.OFF,
    /** Fixed brightness, 1–100. null = leave Android's. */ val brightness: Int? = null,
    val lockLandscape: Boolean = false,
    val sweep: Sweep = Sweep.NONE,
    /** The apps that are not protected cannot start anything behind while the game lasts. */ val hold: Boolean = false,
    val saver: Boolean = false,
    /** Android's fixed performance mode: lower clocks than the peak, but the same all the time. */ val sustained: Boolean = false,
    /** HyperOS's own performance mode, and no battery saver. */ val fast: Boolean = false,
    /** Wi-Fi without its naps. */ val wifi: Boolean = false,
    /** No looking for networks and beacons. */ val scans: Boolean = false,
    /** HyperOS's gestures with three fingers, off. */ val gestures: Boolean = false,
    /** Intensity of the colours, 0–100. 0 = as they are; null = what the person has in Display. */ val vivid: Int? = null,
    /** OpenGL of the game over Vulkan. */ val angle: Boolean = false,
    val stance: Stance = Stance.CARE,
    /** It may not suit every phone or every game, and it says so before starting. */ val experimental: Boolean = false,
) {
    /** One of the four of LR Gaming. */
    val isMode: Boolean get() = builtIn && id in MODE_IDS
    /** LR Gaming itself does less in the ones that go for everything. */
    val lean: Boolean get() = stance != Stance.CARE

    companion object {
        val CAPS = listOf(0, 30, 40, 45, 60, 72, 90, 120)
        val BALANCED = Profile(
            "balanced", "Balanced", "Buen rendimiento sin gastar de más. Libera memoria solo si falta, evita interrupciones y deja que LR AI se adapte a la carga y al calor.", true,
            quiet = Quiet.PRIORITY, sweep = Sweep.SHORT, wifi = true, gestures = true,
        )
        val STEADY = Profile(
            "steady", "Stable FPS", "Un ritmo parejo antes que un número alto. Pone un tope que el teléfono pueda sostener, alivia un poco a la GPU y frena lo que trabaja atrás: lo que importa es el 1 % más lento.", true,
            cap = 60, scale = 0.9f, refresh = Refresh.MAX, quiet = Quiet.PRIORITY, sweep = Sweep.HEAVY, hold = true, sustained = true, wifi = true, scans = true, gestures = true,
        )
        val MAX = Profile(
            "max", "Max FPS", "Todos los FPS que el juego pueda dar: sin tope, pantalla a su máxima frecuencia, modos rendimiento del juego y de HyperOS y memoria libre. Gasta más batería y calienta más.", true,
            mode = ModeWish.PERFORMANCE, refresh = Refresh.MAX, quiet = Quiet.PRIORITY, sweep = Sweep.ALL, hold = true, fast = true, wifi = true, scans = true, gestures = true, stance = Stance.LATE,
        )
        val EXTREME = Profile(
            "extreme", "Extreme", "Experimental. Lo más que se puede pedir junto: menos píxeles para la GPU, modo rendimiento de HyperOS, memoria repasada durante la partida y ningún freno por temperatura propio de LR. Las protecciones del teléfono siguen activas.", true,
            scale = 0.8f, refresh = Refresh.MAX, quiet = Quiet.PRIORITY, sweep = Sweep.RELENTLESS, hold = true, fast = true, wifi = true, scans = true, gestures = true, stance = Stance.LAST, experimental = true,
        )
        val SAVING = Profile(
            "saving", "Ahorro", "Para jugar lejos del cargador: mitad de cuadros, menos resolución, pantalla a 60 Hz y ahorro de batería.", true,
            cap = 30, scale = 0.7f, mode = ModeWish.BATTERY, refresh = Refresh.HZ60, quiet = Quiet.PRIORITY, saver = true, scans = true,
        )
        /** Nothing at all: the reference to compare the rest with. */
        val NONE = Profile("none", "Sin LR Gaming", "No cambia nada: solo mide.", true)

        val MODES = listOf(BALANCED, STEADY, MAX, EXTREME)
        private val MODE_IDS = setOf("balanced", "steady", "max", "extreme")
        val DEFAULTS = MODES + SAVING

        /** Names of version 2. */
        fun renamed(id: String?): String? = when (id) { "performance" -> "max"; else -> id }
    }
}

/** What a game has of its own, over the profile that it uses. null = as in the profile. */
data class Tweaks(
    val cap: Int? = null, val scale: Float? = null, val refresh: Refresh? = null, val sweep: Sweep? = null, val hold: Boolean? = null,
    val gestures: Boolean? = null, val wifi: Boolean? = null, val vivid: Int? = null, val angle: Boolean? = null, val quiet: Quiet? = null, val fast: Boolean? = null, val landscape: Boolean? = null,
) {
    val count: Int get() = listOf(cap, scale, refresh, sweep, hold, gestures, wifi, vivid, angle, quiet, fast, landscape).count { it != null }

    fun over(p: Profile): Profile = p.copy(
        cap = cap ?: p.cap, scale = scale ?: p.scale, refresh = refresh ?: p.refresh, sweep = sweep ?: p.sweep, hold = hold ?: p.hold, gestures = gestures ?: p.gestures, wifi = wifi ?: p.wifi,
        vivid = vivid ?: p.vivid, angle = angle ?: p.angle, quiet = quiet ?: p.quiet, fast = fast ?: p.fast, lockLandscape = landscape ?: p.lockLandscape,
    )
}

enum class Change { FREE, GAME_MODE, SCALE, CAP, ANGLE, REFRESH, FAST, SUSTAINED, SAVER, SWEEP, HOLD, SCANS, WIFI, GESTURES, VIVID, QUIET, BRIGHTNESS, ORIENTATION }

/** One thing that a profile changes, in words. [reopen]: only takes effect if the game starts after the change. */
data class Step(val change: Change, val title: String, val effect: String, val need: Need, val reopen: Boolean = false, val experimental: Boolean = false)

object Plan {
    fun of(p: Profile): List<Step> = buildList {
        if (p.cap > 0) add(Step(Change.CAP, "Tope de ${p.cap} FPS", "Android frena al juego en ${p.cap} cuadros por segundo: menos trabajo, menos calor y cuadros más parejos.", Need.LINK))
        if (p.scale < 1f) {
            val k = Math.round(p.scale * 100)
            add(Step(Change.SCALE, "Resolución al $k %", "El juego dibuja ${100 - Math.round(p.scale * p.scale * 100)} % menos de píxeles y Android agranda la imagen. Se ve algo más blanda.", Need.LINK, reopen = true))
        }
        // a limit or a resolution already use the custom game mode: Android accepts only one at a time
        if (p.mode != ModeWish.NONE && p.cap == 0 && p.scale >= 1f) add(
            if (p.mode == ModeWish.PERFORMANCE) Step(Change.GAME_MODE, "Modo de juego: rendimiento", "Activa el modo que preparó el juego o Xiaomi. Si el juego no tiene uno, Android lo rechaza y se avisa.", Need.LINK)
            else Step(Change.GAME_MODE, "Modo de juego: batería", "Activa el modo de ahorro que preparó el juego o Xiaomi. Si el juego no tiene uno, Android lo rechaza y se avisa.", Need.LINK),
        )
        if (p.refresh == Refresh.MAX && (p.cap == 0 || p.cap > 60)) add(Step(Change.FREE, "Sin el tope de 60 de Android", "Android 15 puede limitar todos los juegos a 60 FPS para gastar menos. Esto usa su propio interruptor para sacarlo mientras jugás.", Need.LINK))
        if (p.angle) add(Step(Change.ANGLE, "OpenGL sobre Vulkan", "El juego dibuja con ANGLE en vez del controlador de Adreno. En algunos juegos empareja los cuadros y en otros empeora: hay que medirlo.", Need.LINK, reopen = true, experimental = true))
        when (p.refresh) {
            Refresh.SYSTEM -> Unit
            Refresh.MAX -> add(Step(Change.REFRESH, "Pantalla a su máxima frecuencia", "Cada cuadro y cada toque se ven antes. HyperOS puede bajarla en algunos juegos: se comprueba cuál quedó.", Need.OVERLAY))
            Refresh.HZ60 -> add(Step(Change.REFRESH, "Pantalla a 60 Hz", "Menos refrescos, menos consumo.", Need.OVERLAY))
        }
        if (p.fast) add(Step(Change.FAST, "Modo rendimiento de HyperOS", "El mismo que está en Batería. Saca el ahorro y le pide al sistema más velocidad: las frecuencias las sigue decidiendo Xiaomi.", Need.LINK))
        if (p.sustained) add(Step(Change.SUSTAINED, "Rendimiento sostenido", "Frecuencias parejas, por debajo del máximo, para que no haya picos y bajones. Depende de que Xiaomi lo incluya: si no está, se avisa.", Need.LINK))
        if (p.saver) add(Step(Change.SAVER, "Ahorro de batería de Android", "Baja el rendimiento máximo y frena el segundo plano.", Need.LINK))
        // before closing: what is about to be closed must not come back by itself
        if (p.hold) add(Step(Change.HOLD, "Frenar el segundo plano", "Las apps que no protegiste no pueden arrancar tareas mientras jugás, y sus avisos pueden llegar más tarde. Al terminar vuelve todo.", Need.LINK))
        when (p.sweep) {
            Sweep.NONE -> Unit
            Sweep.SHORT -> add(Step(Change.SWEEP, "Liberar memoria si falta", "Con poca memoria, cierra las apps en espera más pesadas hasta recuperar lugar. Con memoria de sobra no hace nada.", Need.LINK))
            Sweep.HEAVY -> add(Step(Change.SWEEP, "Cerrar las apps pesadas en espera", "Las que ocupan más de 150 MB sin hacer nada. Van a tardar más en volver a abrir.", Need.LINK))
            Sweep.ALL -> add(Step(Change.SWEEP, "Cerrar las apps en espera", "Todas las que no están haciendo nada. Van a tardar más en volver a abrir.", Need.LINK))
            Sweep.RELENTLESS -> add(Step(Change.SWEEP, "Cerrar todo lo no esencial", "También las que tienen algo andando atrás, y lo repasa si vuelve a faltar memoria. Lo que protegiste no se toca.", Need.LINK))
        }
        if (p.wifi) add(Step(Change.WIFI, "Wi-Fi de baja latencia", "Le pide al Wi-Fi que no duerma entre paquetes: menos picos de ping. Con datos móviles no cambia nada.", Need.NOTHING))
        if (p.scans) add(Step(Change.SCANS, "Sin búsqueda de redes", "El teléfono deja de buscar Wi-Fi y Bluetooth cercanos de fondo, que da tirones y saltos de ping.", Need.LINK))
        if (p.gestures) add(Step(Change.GESTURES, "Sin gestos de tres dedos", "HyperOS retiene los toques cuando hay tres dedos en la pantalla, para ver si es una captura. En juegos se siente como un toque perdido.", Need.LINK))
        p.vivid?.takeIf { it > 0 }?.let { add(Step(Change.VIVID, "Vivid, intensidad $it", "Colores más intensos en toda la pantalla, con los controles del panel. No toca el brillo ni le cuesta a la GPU.", Need.LINK)) }
        when (p.quiet) {
            Quiet.OFF -> Unit
            Quiet.PRIORITY -> add(Step(Change.QUIET, "No molestar", "Silencia las notificaciones. Pasan las llamadas y lo que tengas como prioritario.", Need.QUIET))
            Quiet.TOTAL -> add(Step(Change.QUIET, "Silencio total", "No pasa nada: ni llamadas ni alarmas.", Need.QUIET))
        }
        p.brightness?.let { add(Step(Change.BRIGHTNESS, "Brillo fijo al $it %", "La luz del ambiente deja de cambiarlo. Vuelve solo al terminar.", Need.OVERLAY)) }
        if (p.lockLandscape) add(Step(Change.ORIENTATION, "Pantalla siempre horizontal", "No gira aunque inclines el teléfono.", Need.OVERLAY))
    }

    /** How much of a profile can really be done now. */
    fun ready(steps: List<Step>, have: Set<Need>) = steps.count { it.need in have }
}

enum class Result { DONE, REOPEN, /** nothing had to be done */ IDLE, /** this phone does not have it */ ABSENT, REFUSED, MISSING }

/** What really happened with a change, checked after making it. */
data class Outcome(val step: Step, val result: Result, val note: String) { val good: Boolean get() = result == Result.DONE || result == Result.IDLE
    /** Something changed on the phone, and it was checked. */ val active: Boolean get() = result == Result.DONE
}
