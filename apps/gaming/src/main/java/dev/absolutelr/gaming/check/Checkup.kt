package dev.absolutelr.gaming.check

import dev.absolutelr.gaming.memory.AppLoad
import kotlin.math.roundToInt

/** Something that can be done about it from LR Gaming. */
sealed interface Fix {
    val word: String
    data object SaverOff : Fix { override val word = "Apagar el ahorro" }
    data object Room : Fix { override val word = "Liberar memoria" }
    data class Close(val pkg: String) : Fix { override val word get() = "Cerrarla" }
    data object Permits : Fix { override val word = "Ver permisos" }
    data class Mode(val id: String, val name: String) : Fix { override val word get() = "Pasar a $name" }
    data object Screen : Fix { override val word = "Ver pantalla" }
}

enum class Weight { BAD, MILD, INFO }

/** Something that is hurting the performance now, with its proof. */
data class Issue(val id: String, val title: String, val detail: String, val weight: Weight, val fix: Fix? = null)

/** What is known at this moment. null = it could not be measured, and nothing is said about it. */
data class Scene(
    val linked: Boolean, /** changes of a session that was cut, still to be put back */ val owed: Boolean = false, val saver: Boolean = false, val freeShare: Float? = null, /** Android's thermal status */ val status: Int? = null, val temp: Float? = null, val charging: Boolean = false, val level: Int? = null,
    val hz: Int? = null, val topHz: Int? = null, /** the profile asks for the fastest screen */ val wantsTop: Boolean = false, val load: List<AppLoad> = emptyList(), val rival: Boolean = false,
    val game: String? = null, val playing: Boolean = false, val falling: Boolean = false, val steadiness: Float? = null, val gpu: Float? = null, val core: Float? = null, val protected: Set<String> = emptySet(), val profile: String = "",
)

/** What is wrong with the phone for playing, from the worst to the least. Only what was measured counts. */
object Checkup {
    fun of(s: Scene, name: (String) -> String): List<Issue> = buildList {
        when {
            (s.status ?: 0) >= 3 -> add(Issue("heat", "Calor severo", "Android ya recorta CPU y GPU para proteger el teléfono. Ningún modo lo evita: hay que dejarlo descansar.", Weight.BAD))
            s.status == 2 -> add(Issue("heat", "Se está frenando por calor", "Android declaró estado moderado: baja frecuencias por su cuenta. Un ritmo menor lo mantiene parejo.", Weight.BAD, if (s.profile != "steady") Fix.Mode("steady", "Stable FPS") else null))
            s.temp != null && s.temp >= 42f -> add(Issue("heat", "Está caliente", "${one(s.temp)} °C. Todavía no hay recorte, pero falta poco.", Weight.MILD))
        }
        if (s.saver && s.profile != "saving") add(Issue("saver", "El ahorro de batería está encendido", "Limita la velocidad del procesador y puede dejar la pantalla en 60 Hz.", Weight.BAD, Fix.SaverOff))
        val free = s.freeShare
        if (free != null && free < 0.12f) add(Issue("ram", "Queda muy poca memoria", "Libre: ${(free * 100).roundToInt()} %. Android cierra apps y comprime memoria en medio del juego, y eso se siente como tirones.", Weight.BAD, if (s.linked) Fix.Room else Fix.Permits))
        else if (free != null && free < 0.20f) add(Issue("ram", "Queda poca memoria", "Libre: ${(free * 100).roundToInt()} %. En juegos grandes puede no alcanzar.", Weight.MILD, if (s.linked) Fix.Room else Fix.Permits))
        s.load.filter { it.pkg != s.game && (it.cpu ?: 0f) >= 12f && it.adj >= 200 }.sortedByDescending { it.cpu }.take(2).forEach { a ->
            val mine = a.pkg in s.protected
            add(Issue("cpu:${a.pkg}", "${name(a.pkg)} está trabajando atrás", "Usa ${a.cpu!!.roundToInt()} % de un núcleo y ${a.mb} MB." + if (mine) " La protegiste: LR no la toca." else "", if (a.cpu >= 40f) Weight.BAD else Weight.MILD, if (mine || !s.linked) null else Fix.Close(a.pkg)))
        }
        if (s.hz != null && s.topHz != null && s.wantsTop && s.hz < s.topHz - 2) add(Issue("hz", "La pantalla está a ${s.hz} Hz", "El modo pide ${s.topHz}. La decide HyperOS: por el ahorro, el calor o la lista de cada app.", Weight.MILD, Fix.Screen))
        if (s.charging && s.playing) add(Issue("charge", "Está cargando", "Cargar y jugar a la vez suma calor, y el calor termina frenando al juego.", Weight.INFO))
        if (s.playing && s.steadiness != null && s.steadiness < 0.85f) add(Issue("even", "Los cuadros salen disparejos", "Parejos: ${(s.steadiness * 100).roundToInt()} % del tiempo." + (when { (s.gpu ?: 0f) >= 95f -> " La GPU está al límite: bajar la resolución ayuda."; (s.core ?: 0f) >= 92f -> " Un núcleo de la CPU está al límite."; else -> "" }), Weight.MILD, if (s.profile != "steady") Fix.Mode("steady", "Stable FPS") else null))
        else if (s.playing && (s.gpu ?: 0f) >= 97f) add(Issue("gpu", "La GPU está al límite", "Trabaja al ${s.gpu!!.roundToInt()} %. Para ganar FPS hay que darle menos píxeles: resolución más baja o gráficos más simples en el juego.", Weight.INFO))
        if (s.rival) add(Issue("rival", "Hay otro optimizador", "Void ADB está instalado. Si los dos ajustan a la vez, se pisan: usá uno por partida.", Weight.MILD))
        if (s.level != null && s.level <= 15 && !s.charging) add(Issue("level", "Queda ${s.level} % de batería", "HyperOS empieza a limitar con poca carga.", Weight.INFO))
        if (s.owed && !s.linked) add(Issue("owed", "Quedaron cambios sin reponer", "Una partida se cortó de golpe. Al iniciar Shizuku y abrir LR Gaming, todo vuelve a como estaba.", Weight.BAD, Fix.Permits))
        if (!s.linked) add(Issue("link", "Falta Shizuku", "Sin él, Android no deja medir los FPS ni cerrar o frenar otras apps. Lo demás funciona.", Weight.INFO, Fix.Permits))
    }.sortedBy { it.weight.ordinal }

    private fun one(v: Float) = String.format(java.util.Locale.getDefault(), "%.1f", v)
}
