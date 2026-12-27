package dev.absolutelr.capabilities

/**
 * The permissions that LR asks for, one by one and only when something needs them. They are given and taken in screens of
 * Android: the app cannot give them to itself.
 *
 * [gives] and [never] are said to the person before sending them there.
 */
enum class Permit(val id: String, val title: String, val gives: String, val never: String) {
    WRITE(
        "write", "Modificar ajustes del sistema",
        "Cambiar el brillo, el tiempo de pantalla, la rotación, el tamaño de letra, los tonos y los sonidos al tocar.",
        "No da acceso a tus datos, a tus contraseñas ni a otras apps.",
    ),
    QUIET(
        "quiet", "Acceso a No molestar",
        "Prender y apagar No molestar, y pasar a Silencio.",
        "No deja leer tus notificaciones.",
    ),
    USAGE(
        "usage", "Acceso a datos de uso",
        "Saber cuánto usás cada app, cuánto trabaja sin que la mires y cuánto ocupa. Es la base del diagnóstico.",
        "No deja ver lo que hacés dentro de las apps, y nada sale del teléfono: LR Optimizer no tiene internet.",
    ),
    DEEP(
        "deep", "Ajustes avanzados",
        "Cambiar las animaciones, el desenfoque, la batería adaptable y las búsquedas de redes. Se da una sola vez, con Shizuku o con una computadora, y sigue después de reiniciar.",
        "No es root, no toca frecuencias ni temperaturas, y se quita desinstalando la app.",
    ),
    LINK(
        "link", "Acceso avanzado (Shizuku)",
        "Ver la memoria de cada app, restringirlas, prepararlas para abrir más rápido y cambiar la frecuencia de pantalla.",
        "No es root. LR solo puede pedirle una lista corta de órdenes, y ninguna borra datos.",
    ),
    NOTIFY(
        "notify", "Notificaciones",
        "Avisarte si el diagnóstico encuentra un problema, y mostrar el motor mientras trabaja en vivo.",
        "LR no manda publicidad ni recordatorios.",
    ),
    REST(
        "rest", "Batería sin restricciones",
        "Que Android deje hacer los registros a su hora con la pantalla apagada.",
        "No gasta más por sí solo: cada registro dura menos de un segundo.",
    ),
    FILES(
        "files", "Acceso a todos los archivos",
        "Encontrar instaladores que ya usaste, descargas a medias, informes de errores y carpetas de apps que ya no están.",
        "LR mira nombres, tamaños y fechas. No abre tus fotos ni tus documentos, y nada sale del teléfono: LR Optimizer no tiene internet.",
    ),
}

/** Which ones are given right now. */
fun interface Grants { fun has(p: Permit): Boolean }
