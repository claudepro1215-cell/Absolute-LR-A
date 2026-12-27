package dev.absolutelr.adaptive

import java.util.Locale
import kotlin.math.roundToInt

enum class Grade(val title: String) { INFO("Para saber"), MILD("Leve"), STRONG("Importante"), URGENT("Urgente") }

/** What can be done about something. The app knows how to do each one, and looks afterwards at whether it worked. */
sealed interface Fix {
    /** What the button says. */
    val label: String
    /** Moves one of the settings of the catalogue. */
    class Set(val setting: String, val value: String, override val label: String) : Fix
    /** Opens a page of LR. */
    class Page(val page: String, override val label: String) : Fix
    /** Opens a screen of the phone: LR cannot do it, and the person can. [item]: which one of the catalogue. */
    class Door(val item: String, override val label: String) : Fix
    /** Asks for a permission. */
    class Ask(val permit: String, override val label: String) : Fix
    /** Stops an app from working behind. */
    class Limit(val pkg: String, override val label: String) : Fix
    /** Translates apps beforehand, so that they open faster. */
    class Prepare(val pkgs: List<String>, override val label: String) : Fix
}

/** A problem, with all that is needed to believe it: what was seen, why it happens, how much it matters and what to do. */
class Finding(val id: String, val title: String, val evidence: String, val cause: String, val grade: Grade, val advice: String, val fix: Fix? = null, /** LR can do it by itself. */ val auto: Boolean = fix is Fix.Set || fix is Fix.Limit || fix is Fix.Prepare)

/** One of the things that were looked at. [missing]: why it could not be known; then, it says nothing. */
class Check(val title: String, val found: Int, val missing: String?)

class Report(val at: Long, val findings: List<Finding>, val checks: List<Check>) {
    val worst: Grade? get() = findings.maxOfOrNull { it.grade }
    val headline: String get() = when (worst) { null, Grade.INFO -> "Todo en orden"; Grade.MILD -> "Bien, con observaciones"; Grade.STRONG -> "Hay algo para mirar"; Grade.URGENT -> "Necesita atención" }
}

/** What an app did out of sight in the last day. */
class Behind(val pkg: String, val hours: Float, /** min that the person had it in front */ val used: Float, /** MB */ val data: Float?, /** % of what the battery gave */ val share: Float?)

/** An app that asks to start with the phone. [installed] and [seen]: when; 0 if that is not known, or if nobody ever had it in sight. [switch]: whether HyperOS lets it start by itself; null where there is no such thing. */
class Starter(val pkg: String, val installed: Long, val seen: Long, val switch: Boolean? = null) {
    val never: Boolean get() = seen <= 0
    /** Days without anybody opening it. Null: it is not known. */
    fun idle(now: Long): Int? = (if (never) installed else seen).takeIf { it > 0 }?.let { ((now - it) / DAY).toInt() }
    companion object { const val DAY = 86_400_000L; /** Days from which it is said. Nothing is said either if Android does not remember that far. */ const val AFTER = 14 }
}

/** Everything that is known about the phone at the moment of looking. Null: it is not known, and nothing is said about it. */
class Facts(
    val at: Long, val name: (String) -> String = { it }, val xiaomi: Boolean = false, val linked: Boolean = false,
    // memory
    val memory: MemoryMap? = null, val room: Room? = null, val reloads: Reloads? = null, val hours: Float = 24f, val loads: List<AppLoad>? = null, val leaks: List<Leak>? = null, val keeper: Keeper? = null, val finish: Boolean? = null,
    // what works behind
    val behind: List<Behind>? = null, val rules: Map<String, Rule> = emptyMap(), val limited: kotlin.collections.Set<String> = emptySet(),
    /** Null: Android does not remember enough days, or does not say. */ val starters: List<Starter>? = null,
    // storage, MB
    val storage: Pair<Long, Long>? = null, val caches: Long? = null, /** MB per day that go away, less than 0 */ val filling: Float? = null, /** Files that stayed behind: how many, and MB */ val litter: Pair<Int, Long>? = null,
    // battery and heat
    val celsius: Float? = null, val thermal: Int? = null, val health: String? = null, val resting: List<Float>? = null, val wear: Float? = null, val saver: Boolean? = null, /** There is little left, and it is not charging. */ val low: Boolean = false, /** LR itself has the screen at 60 Hz for a while. */ val eased: Boolean = false,
    /** What has got worse in the last day against the ones before. Null: it is not known yet what is usual. */ val odd: List<Judged>? = null,
    // screen
    val hz: Int? = null, val top: Int? = null, val scales: List<Float>? = null, val debug: List<String>? = null,
    // how the apps are prepared: only the ones of the person
    val prepared: List<Prepared>? = null,
    // LR itself
    val profile: String? = null, val live: Boolean = false, val watch: Boolean = false, val turns: Pair<Int, Int>? = null, val free: Boolean? = null, val autostart: Boolean? = null, val fault: String? = null, val needs: List<String> = emptyList(), val link: String = "",
    /** Settings that LR has moved on this phone, or has tried to, and the names of the ones that did not obey the last time. */ val tried: Int = 0, val refused: List<String> = emptyList(),
)

object Doctor {
    private fun n(v: Float, d: Int = 1) = String.format(Locale("es", "AR"), "%.${d}f", v)
    private fun mb(kb: Long) = if (kb >= 1_048_576) "${n(kb / 1_048_576f)} GB" else "${kb / 1024} MB"
    private const val LINK = "Necesita el acceso avanzado"
    private const val USAGE = "Necesita el acceso a datos de uso"

    fun look(f: Facts): Report {
        val all = mutableListOf<Finding>(); val checks = mutableListOf<Check>()
        fun check(title: String, missing: String?, found: () -> List<Finding?>) {
            if (missing != null) { checks += Check(title, 0, missing); return }
            val l = found().filterNotNull(); all += l; checks += Check(title, l.size, null)
        }

        check("Memoria disponible", if (f.memory?.known == true && f.room != null) null else "El teléfono no la informa") {
            val m = f.memory!!
            listOf(if (f.room!! < Room.TIGHT) null else Finding(
                "mem.room", if (f.room == Room.LOW) "La memoria está casi agotada" else "Queda poca memoria", "${mb(m.available)} disponibles de ${mb(m.total)}; ${mb(m.swapUsed)} empaquetados en la zram.",
                "Las apps abiertas y sus servicios ocupan ${mb(m.apps)}.", if (f.room == Room.LOW) Grade.STRONG else Grade.MILD, "Mirá en RAM cuáles están en espera y ocupan más. Si no las usás, se pueden cerrar.", Fix.Page("ram", "Ver la RAM"),
            ))
        }
        check("Apps que se pierden por falta de memoria", if (f.reloads != null) null else LINK) {
            val r = f.reloads!!; val day = r.memory.size * 24f / f.hours.coerceAtLeast(1f)
            listOf(
                if (day < 8 || r.memory.size < 5) null else Finding(
                    "mem.reloads", "Hay apps que se cierran por falta de memoria", "${r.memory.size} en ${f.hours.roundToInt()} h. Las que más: ${r.most.take(3).joinToString { "${f.name(it.first)} (${it.second})" }}.",
                    "No entran todas a la vez, y Android deja ir a la que hace más que no usás. Esas después abren desde cero.", if (day >= 25) Grade.STRONG else Grade.MILD, "Restringí las que trabajan de fondo sin que las uses: ese lugar queda para las otras.", Fix.Page("processes", "Ver las apps"),
                ),
                if (r.cleaner.size < 6) null else Finding(
                    "mem.cleaner", "El limpiador de HyperOS cierra apps seguido", "${r.cleaner.size} cierres en ${f.hours.roundToInt()} h: ${r.cleaner.groupingBy { it.pkg }.eachCount().toList().sortedByDescending { it.second }.take(3).joinToString { "${f.name(it.first)} (${it.second})" }}.",
                    "Sacar la tarjeta de recientes, o tocar «limpiar», termina la app entera. Al volver abre desde cero, que gasta más que dejarla en espera.", Grade.MILD, "No hace falta sacarlas de recientes. A las que querés siempre listas, ponéles el candado: mantené apretada su tarjeta.",
                ),
                if (r.xiaomi.isEmpty()) null else r.xiaomi.groupingBy { it.pkg }.eachCount().maxBy { it.value }.let { (p, c) -> Finding(
                    "mem.xiaomi", "HyperOS está frenando a ${f.name(p)}", "La cerró $c ${if (c == 1) "vez" else "veces"} por consumo o calor.", "Para HyperOS gastó de más mientras no la usabas.", Grade.STRONG, "Actualizala. Si sigue, no la dejes trabajar en segundo plano.", if (p in f.limited) null else Fix.Limit(p, "Restringir"),
                ) },
            )
        }
        check("Apps que ocupan de más sin usarse", if (f.loads != null) null else LINK) {
            f.loads!!.filter { (it.idle && it.own > 700_000 || it.weight == Weight.WORKING && it.own > 450_000) && f.rules[it.pkg] != Rule.PROTECTED }.take(3).map { a -> Finding(
                "mem.big.${a.pkg}", "${f.name(a.pkg)} ocupa mucho sin estar a la vista", "${mb(a.own)} en ${a.procs.size} ${if (a.procs.size == 1) "proceso" else "procesos"}; está ${a.weight.title.lowercase()}.",
                if (a.idle) "Quedó abierta con todo lo que había cargado." else "Tiene un servicio en marcha que no suelta la memoria.", Grade.MILD, if (a.idle) "Si no vas a volver pronto, cerrala desde RAM." else "Si no la necesitás de fondo, restringila.", if (a.idle || a.pkg in f.limited) Fix.Page("ram", "Ver la RAM") else Fix.Limit(a.pkg, "Restringir"),
            ) }
        }
        check("Procesos que solo crecen", when { f.leaks != null -> null; f.linked -> "Hacen falta varias horas de registro"; else -> LINK }) {
            f.leaks!!.take(3).map { l -> val pkg = Census.named(l.name); Finding(
                "mem.leak.${l.name}", "${f.name(pkg)} podría estar perdiendo memoria", "De ${mb(l.from)} a ${mb(l.to)} en ${n(l.hours)} h, sin bajar en ${l.marks} mediciones (unos ${mb(l.perHour)} por hora).",
                "Pide memoria y no la devuelve. Es una sospecha: también puede estar trabajando.", Grade.MILD, "Cerrala y abrila de nuevo. Si vuelve a pasar, buscá una actualización.", Fix.Page("ram", "Ver la RAM"),
            ) }
        }
        check("«No conservar actividades»", if (f.finish != null) null else "El teléfono no lo informa") {
            listOf(if (f.finish != true) null else Finding("mem.finish", "«No conservar actividades» está activado", "La opción de desarrollador está encendida.", "Android destruye cada pantalla apenas la dejás: todo se recarga siempre, haya o no memoria.", Grade.URGENT, "Apagalo en Opciones de desarrollador.", Fix.Door("system.developer", "Abrir")))
        }
        check("Cuidado de la memoria de Android", if (f.keeper?.freezer != null) null else LINK) {
            listOf(if (f.keeper!!.freezer != false) null else Finding("mem.freezer", "Android no congela las apps en espera", "use_freezer=false en este teléfono.", "Sin eso, una app en espera puede seguir usando el procesador.", Grade.INFO, "Se puede activar en Opciones de desarrollador › «Suspender ejecución de apps en caché», y pide reiniciar.", Fix.Door("system.developer", "Abrir")))
        }
        check("Actividad de fondo", if (f.behind != null) null else USAGE) {
            f.behind!!.filter { f.rules[it.pkg] != Rule.PROTECTED && it.pkg !in f.limited && (it.hours >= 6 && it.used < 10 || (it.data ?: 0f) >= 300 && it.used < 10 || (it.share ?: 0f) >= 8 && it.used < 10) }.sortedByDescending { it.hours + (it.data ?: 0f) / 50 + (it.share ?: 0f) }.take(4).map { b -> Finding(
                "back.${b.pkg}", "${f.name(b.pkg)} trabaja mucho sin que la uses", listOfNotNull("${n(b.hours)} h en marcha en el último día".takeIf { b.hours >= 0.5f }, b.data?.takeIf { it >= 5 }?.let { "${it.roundToInt()} MB de datos en segundo plano" }, b.share?.takeIf { it >= 1 }?.let { "${n(it)} % de la batería" }, "${b.used.roundToInt()} min a la vista").joinToString(" · ") + ".",
                "Mantiene un servicio abierto o se sincroniza seguido.", if (b.hours >= 12 || (b.share ?: 0f) >= 15) Grade.STRONG else Grade.MILD, "Si no te avisa nada que necesites, restringila: deja de trabajar hasta que la abras. Puede retrasar sus notificaciones.", Fix.Limit(b.pkg, "Restringir"),
            ) }
        }
        check("Apps que arrancan solas", when { f.starters != null -> null; f.behind == null -> USAGE; else -> "Hacen falta ${Starter.AFTER} días de uso" }) {
            // the ones that also work a lot are told above
            f.starters!!.filter { s -> s.switch != false && (s.idle(f.at) ?: 0) >= Starter.AFTER && f.rules[s.pkg] != Rule.PROTECTED && s.pkg !in f.limited && all.none { it.id == "back.${s.pkg}" } }.sortedByDescending { it.idle(f.at) }.take(3).map { s -> Finding(
                "boot.${s.pkg}", "${f.name(s.pkg)} arranca sola y no la usás", if (s.never) "La instalaste hace ${s.idle(f.at)} días y nunca la abriste." else "No la abrís hace ${s.idle(f.at)} días.",
                if (s.switch == true) "Pide arrancar con el teléfono, y HyperOS la deja." else "Pide arrancar con el teléfono.", Grade.INFO, "Si no esperás nada de ella, que no arranque. Un reloj, una VPN o un widget sí lo necesitan.",
                if (s.switch == true) Fix.Set("app:${s.pkg}:auto", "0", "Que no arranque") else Fix.Limit(s.pkg, "Restringir"),
            ) }
        }
        check("Almacenamiento", if (f.storage != null) null else "El teléfono no lo informa") {
            val (free, total) = f.storage!!; val share = free * 100f / total.coerceAtLeast(1)
            listOf(if (share >= 10) null else Finding(
                "store.low", if (share < 5) "El almacenamiento está casi lleno" else "Queda poco almacenamiento", "${n(free / 1024f)} GB libres, el ${n(share)} %." + (f.caches?.takeIf { it > 1024 }?.let { " Las cachés de las apps ocupan ${n(it / 1024f)} GB." } ?: ""),
                "Con tan poco lugar, escribir se vuelve lento y se nota en todo el teléfono.", if (share < 5) Grade.URGENT else Grade.STRONG, "Empezá por las apps y los archivos más grandes.", Fix.Page("storage", "Ver qué ocupa"),
            ),
                f.filling?.takeIf { it < -700 && free / -it < 45 && share >= 10 }?.let { Finding(
                    "store.fast", "El almacenamiento se llena rápido", "Baja unos ${n(-it / 1024f)} GB por día. A este ritmo quedan ${(free / -it).roundToInt()} días.", "Descargas, videos o una app que guarda y no borra.", Grade.MILD, "Mirá qué apps crecieron.", Fix.Page("storage", "Ver qué creció")) },
            )
        }
        check("Archivos que quedaron", if (f.litter != null) null else "Necesita el acceso a todos los archivos") {
            val (count, size) = f.litter!!
            listOf(if (size < 500) null else Finding("store.litter", "Hay ${n(size / 1024f)} GB en archivos que ya cumplieron", "$count ${if (count == 1) "archivo" else "archivos"}: instaladores, descargas a medias, informes o carpetas de apps que ya no están.", "Quedan después de instalar, de descargar o de desinstalar, y nadie los borra.", Grade.INFO, "Mirá cuáles no te sirven. Van a la papelera, y durante 30 días se pueden recuperar.", Fix.Page("storage", "Ver cuáles")))
        }
        check("Temperatura", if (f.thermal != null || f.celsius != null) null else "El teléfono no la informa") {
            val hot = (f.thermal ?: 0) >= 2 || (f.celsius ?: 0f) >= 43
            listOf(if (!hot) null else Finding("heat.now", "El teléfono está caliente", listOfNotNull(f.celsius?.let { "Batería a ${n(it)} °C" }, f.thermal?.takeIf { it > 0 }?.let { "Android lo declara en estado ${listOf("normal", "leve", "moderado", "severo", "crítico", "de emergencia", "de apagado").getOrElse(it) { "alto" }}" }).joinToString(". ") + ".",
                "Mucho trabajo seguido, el sol, una funda gruesa o la carga rápida. Xiaomi baja la velocidad para protegerlo.", if ((f.thermal ?: 0) >= 3 || (f.celsius ?: 0f) >= 46) Grade.URGENT else Grade.STRONG, "Dejalo descansar unos minutos, sin funda y sin cargar.", Fix.Page("battery", "Ver la temperatura")))
        }
        check("Batería en reposo", if ((f.resting?.size ?: 0) >= 6) null else "Hacen falta algunas noches de registro") {
            val r = Judge.median(f.resting!!)!!
            listOf(if (r < 1.5f) null else Finding("batt.rest", "Gasta mucho con la pantalla apagada", "${n(r, 2)} % por hora, en ${f.resting.size} tramos sin cargar.", "Algo no lo deja dormir: una app de fondo, mala señal o una sincronización.", if (r >= 3) Grade.STRONG else Grade.MILD, "Buscá arriba qué trabaja de fondo.", Fix.Page("processes", "Ver las apps")))
        }
        check("Salud de la batería", if (f.health != null) null else "El teléfono no la informa") {
            listOf(if (f.health == "Buena" || f.health == "Desconocido") null else Finding("batt.health", "La batería informa un problema", "Estado: ${f.health!!.lowercase()}.", "Lo dice el propio controlador de la batería.", Grade.URGENT, "No la exijas ni la dejes cargando sin mirar. Conviene que la vea un servicio técnico."))
        }
        check("Cambios respecto de lo habitual", if (f.odd != null) null else "Hacen falta tres días de registro") {
            f.odd!!.map { j -> val d = if (j.id == "off") 2 else 1; Finding(
                "odd.${j.id}", when (j.id) { "room" -> "Hay menos memoria que de costumbre"; "on" -> "La batería dura menos con la pantalla encendida"; "off" -> "La batería baja más de lo habitual en reposo"; "celsius" -> "El teléfono está más caliente que de costumbre"; else -> "El procesador trabaja más con la pantalla apagada" },
                "${j.title}: ${n(j.after!!, d)} ${j.unit} en las últimas 24 h; lo habitual acá es ${n(j.before!!, d)} (${j.n.second} y ${j.n.first} mediciones).", "Algo cambió en el último día: una app nueva o actualizada, otro uso, mala señal o más calor.",
                Grade.MILD, "Fijate qué se instaló o se actualizó, y qué está trabajando de fondo.", if (j.id == "celsius") Fix.Page("battery", "Ver la temperatura") else Fix.Page("processes", "Ver las apps"),
            ) }
        }
        check("Pantalla y animaciones", if (f.scales != null) null else "El teléfono no lo informa") {
            val s = f.scales!!
            listOf(
                if (s.none { it > 1f }) null else Finding("flow.slow", "Las animaciones están más lentas que lo normal", "Escalas: ${s.joinToString(" · ") { n(it, 2) + "×" }}.", "Alguien las cambió en Opciones de desarrollador.", Grade.STRONG, "Volvelas a 1× o menos.", Fix.Page("flow", "Ajustar")),
                if (f.top == null || f.hz == null || f.saver == true || f.eased || f.profile == "saver" || f.top <= 61 || f.hz > 61) null else Finding("flow.hz", "La pantalla está limitada a ${f.hz} Hz", "Admite ${f.top} Hz y el ahorro de batería está apagado.", "La frecuencia quedó fija en un valor bajo.", Grade.STRONG, "Dejá que llegue a su máximo: es lo que más se nota al deslizar.", Fix.Set("flow.rate", Wish.TOP, "Permitir ${f.top} Hz")),
            )
        }
        check("Herramientas de desarrollo encendidas", if (f.debug != null) null else "El teléfono no lo informa") {
            listOf(if (f.debug!!.isEmpty()) null else Finding("flow.debug", "Hay ayudas para programadores encendidas", f.debug.joinToString(" · ") + ".", "Dibujan o calculan de más en cada cuadro, en todas las apps.", Grade.STRONG, "Apagalas en Opciones de desarrollador.", Fix.Door("system.developer", "Abrir")))
        }
        check("Apps listas para abrir rápido", if (f.prepared != null) null else LINK) {
            val raw = f.prepared!!.filter { it.raw }
            listOf(if (raw.size < 3) null else Finding("apps.raw", "${raw.size} apps todavía no están preparadas", "${raw.take(4).joinToString { f.name(it.pkg) }}${if (raw.size > 4) " y ${raw.size - 4} más" else ""}. Android las traduce mientras las usás.", "Es normal después de instalar o de actualizar el sistema: Android las prepara de noche, cargando.", Grade.INFO, "Se pueden preparar ahora. Tarda un rato y no cambia nada de las apps.", Fix.Prepare(raw.map { it.pkg }, "Prepararlas")))
        }
        check("Configuraciones que se contradicen", null) {
            listOf(
                f.rules.filter { it.value == Rule.PROTECTED && it.key in f.limited }.keys.firstOrNull()?.let { p -> Finding("conf.rule", "${f.name(p)} está protegida y restringida a la vez", "LR la protege, pero Android no la deja trabajar en segundo plano.", "Se cambió una de las dos cosas en otro momento o desde otra pantalla.", Grade.MILD, "Elegí una sola.", Fix.Page("app:$p", "Ver la app")) },
                if (f.saver == true && !f.low && (f.profile == "max" || f.profile == "gaming")) Finding("conf.saver", "El ahorro de batería va en contra del perfil", "El perfil busca respuesta y el ahorro está encendido.", "Lo encendiste vos, o HyperOS por la carga.", Grade.MILD, "Apagalo, o pasá al perfil Ahorro.", Fix.Set("power.saver", "0", "Apagar el ahorro")) else null,
            )
        }
        check("Ajustes que este teléfono obedece", if (f.tried > 0) null else "Todavía no se probó ninguno") {
            val l = f.refused; val s = if (l.size == 1) "" else "s"
            listOf(if (l.isEmpty()) null else Finding(
                "compat.refused", if (l.size == 1) "«${l[0]}» no funciona en este teléfono" else "${l.size} ajustes no funcionan en este teléfono", "La última vez que LR lo$s cambió, Android siguió diciendo lo de antes${if (l.size == 1) "" else ": ${l.take(6).joinToString()}"}. De ${f.tried} probados, ${f.tried - l.size} ${if (f.tried - l.size == 1) "funciona" else "funcionan"}.",
                "${if (f.xiaomi) "HyperOS" else "Este teléfono"} no deja cambiarlo$s desde afuera, o lo$s maneja de otra manera.", Grade.INFO, "Cambialo$s desde los ajustes del teléfono. Después de una actualización del sistema, LR vuelve a probar.", Fix.Page("phone", "Ver cuáles"),
            ))
        }
        check("LR Optimizer", null) {
            listOf(
                f.fault?.let { Finding("lr.fault", "LR Optimizer tuvo un error", it, "Una falla de esta app.", Grade.STRONG, "Copiá el informe en Este teléfono y mandalo.", Fix.Page("phone", "Ir al informe")) },
                f.turns?.takeIf { f.watch && it.second >= 8 && it.first * 2 < it.second }?.let { (done, due) -> Finding("lr.late", "HyperOS no deja trabajar a LR en segundo plano", "Se hicieron $done de unos $due registros previstos.", if (f.autostart == false) "Falta «Inicio automático» para LR Optimizer." else if (f.free == false) "LR Optimizer tiene la batería restringida." else "HyperOS congela a las apps que no se abren.", Grade.STRONG, "Permitile el inicio automático y «Sin restricciones» de batería.", Fix.Page("auto", "Ver cómo")) },
                f.needs.takeIf { it.isNotEmpty() }?.let { Finding("lr.needs", "Hay automatizaciones que no pueden trabajar", it.joinToString(" "), "Les falta un permiso.", Grade.MILD, "Dalo, o apagá la automatización.", Fix.Page("auto", "Ver")) },
            )
        }
        check("Acceso avanzado", null) {
            listOf(if (f.linked || !f.live) null else Finding("lr.link", "El acceso avanzado está detenido", f.link, "Sin root, Shizuku se detiene cada vez que se reinicia el teléfono.", Grade.INFO, "Lo básico sigue andando. Para lo demás, iniciá Shizuku.", Fix.Page("advanced", "Ver")))
        }
        return Report(f.at, all.sortedByDescending { it.grade }, checks)
    }
}
