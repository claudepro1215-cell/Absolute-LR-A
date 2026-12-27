package dev.absolutelr.optimizer.ui

import androidx.compose.ui.graphics.vector.ImageVector
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.space.SpaceIcons
import dev.absolutelr.engine.Place

/** Every page there is. [about]: what is found there. [words]: what else a person would call it, for the search. */
enum class Page(val title: String, val about: String = "", val words: String = "", private val sign: () -> ImageVector = { SpaceIcons.Map }) {
    OPTIMIZE("Optimización", "Perfiles y motor adaptativo", "perfil max equilibrado ahorro gaming personalizado adaptativo rendimiento", { LrIcons.Bolt }),
    RAM("RAM", "Qué la ocupa y qué se puede recuperar", "memoria zram cerrar liberar compactar caché", { LrIcons.Memory }),
    PROCESSES("Procesos", "Qué apps están en marcha", "apps abiertas instaladas segundo plano restringir proteger cerrar", { SpaceIcons.Squares }),
    SERVICES("Servicios", "Qué trabaja de fondo y qué arranca solo", "inicio automático autoinicio arranque segundo plano", { SpaceIcons.Play }),
    CPU("CPU", "Carga, núcleos y quién la usa", "procesador núcleos frecuencia velocidad snapdragon", { LrIcons.Chip }),
    GPU("GPU", "Placa de video, controlador y cuadros", "gráficos video adreno vulkan opengl fps", { SpaceIcons.Prism }),
    FLOW("Fluidez", "Animaciones, toque y frecuencia de pantalla", "velocidad lag movimiento hz cuadros desenfoque rápida equilibrada fluida", { SpaceIcons.Wave }),
    BATTERY("Batería y temperatura", "Consumo, calor y lo que trabaja sin que mires", "energía autonomía carga calor térmico wifi bluetooth antenas", { SpaceIcons.Cell }),
    STORAGE("Almacenamiento", "Qué ocupa cada app y qué creció", "espacio lugar caché archivos liberar instaladores apk restos residuales temporales papelera", { SpaceIcons.Disk }),
    AUTO("Automatizaciones", "Todo lo que LR puede hacer solo", "automático tareas motor en vivo registro diario", { SpaceIcons.Loop }),
    DIAGNOSIS("Diagnóstico", "Qué anda mal, por qué y cómo se arregla", "problemas revisar analizar errores lento", { LrIcons.Pulse }),
    COMPARE("Antes y después", "Qué cambió de verdad, medido", "comparar medir resultados mejora informe", { SpaceIcons.Scales }),
    ADVANCED("Ajustes avanzados", "Accesos, límites de Android y restaurar todo", "shizuku adb permisos restaurar root wifi depuración", { LrIcons.Sliders }),
    /** What was an app of its own. [PlacePage] and the engine behind it are the same ones. */
    SETTINGS("LR Settings", "Pantalla, sonido y cada ajuste del teléfono", "ajustes configuración settings panel brillo volumen conectividad privacidad", { SpaceIcons.Gear }),
    HISTORY("Historial", "Cada cambio, con el valor anterior", "deshacer cambios volver sucesos registro", { SpaceIcons.Trail }),
    SCREEN("Pantalla", "Brillo, giro, tamaño de letra y apagado", "", { SpaceIcons.Sun }),
    SOUND("Sonido", "Volúmenes, modo, No molestar y tonos", "", { SpaceIcons.Speaker }),
    PHONE("Este teléfono", "Qué obedeció, permisos e informe", "modelo versión android hyperos permisos probar informe", { SpaceIcons.Handset }),
    SEARCH("Buscar", sign = { SpaceIcons.Look }),
    APP("App", sign = { SpaceIcons.Squares });

    val icon: ImageVector get() = sign()

    companion object {
        /** As the diagnosis and the other apps of LR name them: "ram", or "app:com.foo". */
        fun of(name: String): Pair<Page, String?>? = if (name.startsWith("app:")) APP to name.removePrefix("app:") else entries.firstOrNull { it.name.equals(name, true) && it != APP }?.let { it to null }
        /** Where the settings of a place are. */
        fun of(place: Place): Page? = when (place) { Place.SCREEN -> SCREEN; Place.SOUND -> SOUND; Place.FLOW -> FLOW; Place.BATTERY, Place.NETWORK -> BATTERY; else -> null }
        /** LR Settings and what is inside of it. */
        val settings = setOf(SETTINGS, SCREEN, SOUND)
        /** The ones that are in the lists of the start and in the search. */
        val all: List<Page> get() = entries.filter { it != SEARCH && it != APP }
    }
}
