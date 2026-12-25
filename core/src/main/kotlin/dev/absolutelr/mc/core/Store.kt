package dev.absolutelr.mc.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Writes the whole file or nothing: a crash or a full disk never leaves half a configuration behind. */
fun writeAtomically(file: File, text: String) {
    file.absoluteFile.parentFile.mkdirs()
    val tmp = File.createTempFile("lr-", ".tmp", file.absoluteFile.parentFile)
    try {
        tmp.writeText(text)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } finally {
        tmp.delete()
    }
}

class JsonStore<T>(private val file: File, private val serializer: KSerializer<T>, private val default: () -> T) {
    /** A damaged file is set aside as .bad instead of being overwritten: it may hold something worth recovering. */
    @Synchronized
    fun load(): T {
        if (!file.isFile) return default()
        return try {
            LenientJson.decodeFromString(serializer, file.readText())
        } catch (e: Exception) {
            file.renameTo(File(file.path + ".bad"))
            default()
        }
    }

    @Synchronized
    fun save(value: T) = writeAtomically(file, LenientJson.encodeToString(serializer, value))
}

enum class Loader { VANILLA, FABRIC }

/** Path of a frame from the game to the driver. */
enum class Renderer {
    /** The game's own Vulkan renderer (26.2 and later). No translation. */
    VULKAN,

    /** Desktop OpenGL over OpenGL ES 3.2, with MobileGlues. */
    MOBILEGLUES,

    /** Desktop OpenGL over Vulkan, with Mesa's Zink. */
    ZINK,

    /** Desktop OpenGL over OpenGL ES, with NG-GL4ES (Krypton Wrapper). */
    NG_GL4ES,

    /** Desktop OpenGL 2.1 over OpenGL ES 2, for old versions. */
    GL4ES,
}

enum class VulkanDriver { SYSTEM, TURNIP }

enum class SurfaceMode {
    /** The way upstream draws: the frame goes through Android's own renderer before the screen. */
    TEXTURE,

    /** The frame goes straight to the system compositor. */
    SURFACE,
}

enum class JvmProfile {
    /** Only the heap limit; every other setting is the JVM's default. This is what the rest is measured against. */
    REFERENCE,

    /** [REFERENCE] plus a class archive, so the classes of the JDK and the game are mapped instead of parsed. */
    CLASS_ARCHIVE,

    /** Generational ZGC: very short pauses in exchange for more CPU. Java 21 and later. */
    LOW_PAUSE,
}

@Serializable
data class Instance(
    val id: String,
    val name: String,
    val gameVersion: String,
    val loader: Loader = Loader.VANILLA,
    val loaderVersion: String? = null,
    val renderer: Renderer? = null,
    val driver: VulkanDriver = VulkanDriver.SYSTEM,
    val surface: SurfaceMode = SurfaceMode.TEXTURE,
    val jvm: JvmProfile = JvmProfile.REFERENCE,
    /** null = decided by [JvmPolicy] from the memory of the phone. */
    val heapMb: Int? = null,
    val scalePercent: Int = 100,
    /** Extra JVM arguments, placed after the app's own so that they win. Used to compare configurations. */
    val extraJvm: List<String> = emptyList(),
    val lastPlayed: Long = 0,
) {
    /** Id of the version file that is launched: the game's, or the loader's on top of it. */
    val versionId get() = if (loader == Loader.FABRIC) "fabric-loader-$loaderVersion-$gameVersion" else gameVersion
}

@Serializable
data class Settings(
    val selectedInstance: String? = null,
    val showSnapshots: Boolean = false,
    /** Close the launcher's process while the game runs, to give its memory back. */
    val closeWhilePlaying: Boolean = true,
    val controlsOpacity: Int = 55,
    val lookSensitivity: Int = 100,
)

class Instances(private val root: File) {
    private val store = JsonStore(File(root, "instances.json"), ListSerializer(Instance.serializer())) { emptyList() }

    fun all(): List<Instance> = store.load().sortedByDescending { it.lastPlayed }
    operator fun get(id: String): Instance? = store.load().firstOrNull { it.id == id }
    fun gameDir(id: String): File = safeChild(File(root, "instances"), id)

    @Synchronized
    fun put(instance: Instance) {
        store.save(store.load().filterNot { it.id == instance.id } + instance)
        gameDir(instance.id).mkdirs()
    }

    @Synchronized
    fun remove(id: String) {
        store.save(store.load().filterNot { it.id == id })
        gameDir(id).deleteRecursively()
    }

    fun newId(name: String): String {
        val base = name.lowercase().replace(Regex("[^a-z0-9.]+"), "-").trim('-', '.').take(32).ifEmpty { "instancia" }
        val taken = store.load().map { it.id }.toSet()
        return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base-$it" }.first { it !in taken }
    }
}
