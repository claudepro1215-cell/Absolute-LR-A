package dev.absolutelr.capabilities

/**
 * The permissions that LR Settings asks for, one by one and only when something needs them. They are given and taken in screens of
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
}

/** Which ones are given right now. */
fun interface Grants { fun has(p: Permit): Boolean }
