package dev.absolutelr.mc.core

import java.io.File

/** A file the player added to an instance. */
data class Pack(val file: File, val name: String, val enabled: Boolean, val sizeMb: Double)

/** Mods and shaders of an instance, straight from its folders: the game reads those same files, so there is nothing to get out of step. */
class Packs(private val gameDir: File) {
    private val modsDir = File(gameDir, "mods")
    private val shadersDir = File(gameDir, "shaderpacks")
    private val iris = File(gameDir, "config/iris.properties")

    private fun File.mb() = (if (isDirectory) walk().filter { it.isFile }.sumOf { it.length() } else length()) / 1048576.0

    /** A mod is off with ".disabled" at the end: Fabric skips it and nothing is lost. */
    fun mods(): List<Pack> = modsDir.listFiles().orEmpty().filter { it.isFile && (it.name.endsWith(".jar") || it.name.endsWith(".jar.disabled")) }
        .map { Pack(it, it.name.removeSuffix(".disabled").removeSuffix(".jar"), it.name.endsWith(".jar"), it.mb()) }.sortedBy { it.name.lowercase() }

    fun setMod(p: Pack, on: Boolean) {
        if (p.enabled == on) return
        val to = File(modsDir, p.file.name.removeSuffix(".disabled") + if (on) "" else ".disabled")
        if (to.exists() || !p.file.renameTo(to)) throw java.io.IOException("No se pudo cambiar ${p.name}")
    }

    private fun properties(): Map<String, String> = if (!iris.isFile) emptyMap() else iris.readLines().filter { '=' in it && !it.startsWith("#") }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }

    fun shaders(): List<Pack> {
        val p = properties()
        val active = p["shaderPack"].takeIf { p["enableShaders"] != "false" }
        return shadersDir.listFiles().orEmpty().filter { it.name.endsWith(".zip") || (it.isDirectory && File(it, "shaders").isDirectory) }
            .map { Pack(it, it.name.removeSuffix(".zip"), it.name == active, it.mb()) }.sortedBy { it.name.lowercase() }
    }

    /** Null turns shaders off. The pack itself and the rest of Iris's settings are not touched. */
    fun useShader(p: Pack?) {
        val mine = setOf("shaderPack", "enableShaders")
        val rest = if (iris.isFile) iris.readLines().filterNot { it.substringBefore('=').trim() in mine } else emptyList()
        val name = p?.file?.name ?: properties()["shaderPack"].orEmpty()
        writeAtomically(iris, (rest + "shaderPack=$name" + "enableShaders=${p != null}").joinToString("\n", postfix = "\n"))
    }

    fun delete(p: Pack) {
        val parent = p.file.canonicalFile.parentFile
        require(parent == modsDir.canonicalFile || parent == shadersDir.canonicalFile) { "Fuera de la instancia" }
        if (p.file in shaders().filter { it.enabled }.map { it.file }) useShader(null)
        if (!p.file.deleteRecursively()) throw java.io.IOException("No se pudo borrar ${p.name}")
    }
}
