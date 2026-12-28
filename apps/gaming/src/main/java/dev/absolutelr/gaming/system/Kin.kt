package dev.absolutelr.gaming.system

/** The rest of ABSOLUTE LR, from LR Gaming. [names]: the final app goes before its trial. The Launcher is not here: the Home button is already its door. */
enum class Kin(val title: String, val about: String, val names: List<String>) {
    OPTIMIZER("LR Optimizer", "RAM, limpieza y diagnóstico del teléfono, fuera de los juegos", listOf("dev.absolutelr.optimizer", "dev.absolutelr.optimizer.prueba")),
    SYSTEM("LR System", "La apariencia y los accesos de todo el sistema", listOf("dev.absolutelr.system")),
}
