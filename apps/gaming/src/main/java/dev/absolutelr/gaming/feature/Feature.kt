package dev.absolutelr.gaming.feature

import dev.absolutelr.gaming.profile.Change
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Result

/** How a function is on this phone, now. There is no «works» without having checked it. */
enum class State(val title: String) {
    ACTIVE("Activa"), AVAILABLE("Disponible"), EXPERIMENTAL("Experimental"), PERMISSION("Requiere permisos"), SHIZUKU("Requiere Shizuku"), UNSUPPORTED("No compatible"), ERROR("Error"),
}

/** Everything that LR Gaming can do, one by one. [change]: the part of a profile that does it, if it is one. */
enum class Feature(val title: String, val about: String, val group: String, val need: Need, val change: Change? = null, val experimental: Boolean = false) {
    FPS("Medir los FPS", "Cuadro por cuadro, según el compositor de Android", "Medir", Need.LINK),
    LOAD("Uso de CPU y procesos", "Por núcleo, por hilo del juego y por app", "Medir", Need.LINK),
    HUD("HUD y panel sobre el juego", "Datos en vivo y ajustes sin salir de la partida", "Medir", Need.OVERLAY),
    CAP("Tope de FPS", "Modo de juego personalizado de Android", "Rendimiento", Need.LINK, Change.CAP),
    SCALE("Resolución del juego", "Menos píxeles para la GPU, sin tocar el juego", "Rendimiento", Need.LINK, Change.SCALE),
    MODE("Modo rendimiento del juego", "El que prepararon el juego o Xiaomi", "Rendimiento", Need.LINK, Change.GAME_MODE),
    FREE("Sacar el tope de 60 de Android 15", "El interruptor de las opciones de desarrollador", "Rendimiento", Need.LINK, Change.FREE),
    FAST("Modo rendimiento de HyperOS", "El de Batería, durante la partida", "Rendimiento", Need.LINK, Change.FAST),
    SUSTAINED("Rendimiento sostenido", "Frecuencias parejas, si Xiaomi lo incluye", "Rendimiento", Need.LINK, Change.SUSTAINED),
    ANGLE("OpenGL sobre Vulkan", "ANGLE en vez del controlador de Adreno", "Rendimiento", Need.LINK, Change.ANGLE, experimental = true),
    PREPARE("Preparar el juego", "Traduce su código antes de jugar", "Rendimiento", Need.LINK, experimental = true),
    SWEEP("Liberar memoria", "Cierra solo lo que no protegiste", "Memoria", Need.LINK, Change.SWEEP),
    HOLD("Frenar el segundo plano", "Mientras jugás, y vuelve al terminar", "Memoria", Need.LINK, Change.HOLD),
    REFRESH("Frecuencia de pantalla", "Se pide, y se comprueba cuál quedó", "Pantalla y toques", Need.OVERLAY, Change.REFRESH),
    VIVID("Vivid", "Colores más intensos con los controles del panel", "Pantalla y toques", Need.LINK, Change.VIVID),
    GESTURES("Sin gestos de tres dedos", "Para que HyperOS no retenga toques", "Pantalla y toques", Need.LINK, Change.GESTURES),
    WIFI("Wi-Fi de baja latencia", "Pedido a Android mientras jugás", "Red e interrupciones", Need.NOTHING, Change.WIFI),
    SCANS("Sin búsqueda de redes", "Wi-Fi y Bluetooth dejan de buscar de fondo", "Red e interrupciones", Need.LINK, Change.SCANS),
    QUIET("No molestar", "Sin notificaciones mientras jugás", "Red e interrupciones", Need.QUIET, Change.QUIET),
    ;

    /** [last]: what happened the last time that it was asked for on this phone. [active]: it is on right now. */
    fun state(have: Set<Need>, last: Result?, active: Boolean): State = when {
        active -> State.ACTIVE
        need == Need.LINK && need !in have -> State.SHIZUKU
        need !in have -> State.PERMISSION
        last == Result.ABSENT -> State.UNSUPPORTED
        last == Result.REFUSED -> State.ERROR
        experimental -> State.EXPERIMENTAL
        else -> State.AVAILABLE
    }
}
