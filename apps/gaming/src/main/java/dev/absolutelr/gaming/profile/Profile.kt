package dev.absolutelr.gaming.profile

/** What a change needs before it can be real. */
enum class Need(val label: String) {
    NOTHING("Sin permisos"),
    OVERLAY("Mostrar sobre otras apps"),
    QUIET("Acceso a No molestar"),
    LINK("Enlace avanzado"),
}

enum class ModeWish { NONE, PERFORMANCE, BATTERY }
enum class Refresh { SYSTEM, MAX, HZ60 }
enum class Quiet { OFF, PRIORITY, TOTAL }

/**
 * What is done to the phone while a game runs. Everything here is a real switch of Android, and everything goes back to how
 * it was when the session ends. What Android does not let any app do (clocks, governors, voltages) does not appear.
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
    val closeCached: Boolean = false,
    val saver: Boolean = false,
    /** Android's fixed performance mode: lower clocks than the peak, but the same all the time. */ val sustained: Boolean = false,
) {
    companion object {
        val CAPS = listOf(0, 30, 40, 45, 60, 90, 120)
        val BALANCED = Profile("balanced", "Equilibrado", "Silencia lo que interrumpe y no toca nada más. El rendimiento lo maneja Android, como siempre.", true, quiet = Quiet.PRIORITY)
        val PERFORMANCE = Profile("performance", "Rendimiento", "Le pide a Android el modo rendimiento del juego y la pantalla a su máxima frecuencia, y deja la memoria libre de apps que no se usan. Más calor y más consumo.", true, mode = ModeWish.PERFORMANCE, refresh = Refresh.MAX, quiet = Quiet.PRIORITY, closeCached = true)
        val STEADY = Profile("steady", "Máxima estabilidad", "Un ritmo que el teléfono pueda sostener: 60 FPS como tope y un poco menos de resolución, para que la GPU no llegue al límite ni se caliente.", true, cap = 60, scale = 0.85f, refresh = Refresh.MAX, quiet = Quiet.PRIORITY, closeCached = true)
        val SAVING = Profile("saving", "Ahorro de energía", "Mitad de cuadros, menos resolución, pantalla a 60 Hz y ahorro de batería de Android. Para jugar lejos del cargador.", true, cap = 30, scale = 0.7f, mode = ModeWish.BATTERY, refresh = Refresh.HZ60, quiet = Quiet.PRIORITY, saver = true)
        val DEFAULTS = listOf(BALANCED, PERFORMANCE, STEADY, SAVING)
    }
}

enum class Change { GAME_MODE, SCALE, CAP, REFRESH, QUIET, BRIGHTNESS, ORIENTATION, CACHED, SAVER, SUSTAINED }

/** One thing that a profile changes, in words. [reopen]: only takes effect if the game starts after the change. */
data class Step(val change: Change, val title: String, val effect: String, val need: Need, val reopen: Boolean = false)

object Plan {
    fun of(p: Profile): List<Step> = buildList {
        if (p.cap > 0) add(Step(Change.CAP, "Límite de ${p.cap} FPS", "Android frena al juego en ${p.cap} cuadros por segundo: menos trabajo y menos calor.", Need.LINK))
        if (p.scale < 1f) {
            val k = Math.round(p.scale * 100)
            add(Step(Change.SCALE, "Resolución al $k %", "El juego dibuja ${100 - Math.round(p.scale * p.scale * 100)} % menos de píxeles y Android agranda la imagen. Se ve algo más blanda.", Need.LINK, reopen = true))
        }
        // a limit or a resolution already use the custom game mode: Android accepts only one at a time
        if (p.mode != ModeWish.NONE && p.cap == 0 && p.scale >= 1f) add(
            if (p.mode == ModeWish.PERFORMANCE) Step(Change.GAME_MODE, "Modo de juego: rendimiento", "Activa el modo que preparó el juego o Xiaomi. Si el juego no tiene uno, Android lo rechaza y se avisa.", Need.LINK)
            else Step(Change.GAME_MODE, "Modo de juego: batería", "Activa el modo de ahorro que preparó el juego o Xiaomi. Si el juego no tiene uno, Android lo rechaza y se avisa.", Need.LINK),
        )
        when (p.refresh) {
            Refresh.SYSTEM -> Unit
            Refresh.MAX -> add(Step(Change.REFRESH, "Pantalla a su máxima frecuencia", "Pide los 120 Hz mientras dura la sesión. HyperOS puede bajarlos en algunos juegos: el panel muestra los que hay de verdad.", Need.OVERLAY))
            Refresh.HZ60 -> add(Step(Change.REFRESH, "Pantalla a 60 Hz", "Menos refrescos, menos consumo.", Need.OVERLAY))
        }
        when (p.quiet) {
            Quiet.OFF -> Unit
            Quiet.PRIORITY -> add(Step(Change.QUIET, "No molestar", "Silencia las notificaciones. Pasan las llamadas y lo que tengas como prioritario.", Need.QUIET))
            Quiet.TOTAL -> add(Step(Change.QUIET, "Silencio total", "No pasa nada: ni llamadas ni alarmas.", Need.QUIET))
        }
        p.brightness?.let { add(Step(Change.BRIGHTNESS, "Brillo fijo al $it %", "La luz del ambiente deja de cambiarlo. Vuelve solo al terminar.", Need.OVERLAY)) }
        if (p.lockLandscape) add(Step(Change.ORIENTATION, "Pantalla siempre horizontal", "No gira aunque inclines el teléfono.", Need.OVERLAY))
        if (p.closeCached) add(Step(Change.CACHED, "Cerrar apps en caché al empezar", "Libera RAM una vez. Las apps que cierres van a tardar más en volver a abrir. Con mucha memoria libre no se nota.", Need.LINK))
        if (p.saver) add(Step(Change.SAVER, "Ahorro de batería de Android", "Baja el rendimiento máximo y frena el segundo plano.", Need.LINK))
        if (p.sustained) add(Step(Change.SUSTAINED, "Rendimiento fijo", "Frecuencias parejas, por debajo del máximo. Depende de que Xiaomi lo incluya: si no está, se avisa.", Need.LINK))
    }

    /** How much of a profile can really be done now. */
    fun ready(steps: List<Step>, have: Set<Need>) = steps.count { it.need in have }
}

enum class Result { DONE, REOPEN, REFUSED, MISSING }

/** What really happened with a change, checked after making it. */
data class Outcome(val step: Step, val result: Result, val note: String)
