package dev.absolutelr.mc.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

val LenientJson = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true; encodeDefaults = true; prettyPrint = true }

internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
internal fun parseObject(text: String): JsonObject = LenientJson.parseToJsonElement(text).jsonObject

data class VersionEntry(val id: String, val type: String, val url: String, val sha1: String?, val releaseTime: String)

data class VersionManifest(val latestRelease: String, val latestSnapshot: String, val versions: List<VersionEntry>) {
    operator fun get(id: String): VersionEntry? = versions.firstOrNull { it.id == id }

    companion object {
        const val URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"

        fun parse(text: String): VersionManifest {
            val root = parseObject(text)
            val latest = root.obj("latest")
            return VersionManifest(
                latest?.str("release").orEmpty(),
                latest?.str("snapshot").orEmpty(),
                root.arr("versions").orEmpty().map { it.jsonObject }.map {
                    VersionEntry(it.str("id")!!, it.str("type").orEmpty(), it.str("url")!!, it.str("sha1"), it.str("releaseTime").orEmpty())
                },
            )
        }
    }
}

/** What decides whether a rule of Mojang's version file applies. The game sees a Linux desktop. */
data class Host(val os: String = "linux", val arch: String = "arm64", val features: Set<String> = emptySet())

private fun allowed(rules: JsonArray?, host: Host): Boolean {
    if (rules.isNullOrEmpty()) return true
    var result = false
    for (r in rules) {
        val rule = r.jsonObject
        val os = rule.obj("os")
        val osMatches = os == null ||
            ((os.str("name") == null || os.str("name") == host.os) && (os.str("arch") == null || os.str("arch") == host.arch) && os.str("version") == null)
        val featuresMatch = rule.obj("features").orEmpty().all { (name, want) ->
            (want.jsonPrimitive.booleanOrNull ?: true) == (name in host.features)
        }
        if (osMatches && featuresMatch) result = rule.str("action") == "allow"
    }
    return result
}

/** One line of the classpath. [name] is group:artifact:version[:classifier][@ext]. */
data class Library(val name: String, val path: String, val url: String?, val sha1: String?, val size: Long?) {
    private val parts = name.substringBefore('@').split(':')
    val group get() = parts[0]
    val module get() = parts.getOrElse(1) { "" }
    val version get() = parts.getOrElse(2) { "" }
    val classifier get() = parts.getOrNull(3)

    companion object {
        fun mavenPath(name: String): String {
            val ext = name.substringAfter('@', "jar")
            val p = name.substringBefore('@').split(':')
            require(p.size >= 3) { "Coordenada Maven inválida: $name" }
            val suffix = p.getOrNull(3)?.let { "-$it" }.orEmpty()
            return "${p[0].replace('.', '/')}/${p[1]}/${p[2]}/${p[1]}-${p[2]}$suffix.$ext"
        }
    }
}

/** A version file of Mojang or of a mod loader. Kept as JSON: a field this app does not know is carried, not lost. */
class VersionInfo(val json: JsonObject) {
    val id get() = json.str("id") ?: error("La versión no tiene id")
    val inheritsFrom get() = json.str("inheritsFrom")
    val mainClass get() = json.str("mainClass") ?: error("$id no declara mainClass")
    val type get() = json.str("type") ?: "release"
    val releaseTime get() = json.str("releaseTime").orEmpty()
    val assetsId get() = json.obj("assetIndex")?.str("id") ?: json.str("assets") ?: "legacy"
    val declaredJava get() = json.obj("javaVersion")?.get("majorVersion")?.jsonPrimitive?.intOrNull

    /** Highest LWJGL the version asks for; decides which adapted LWJGL is used. */
    val lwjglVersion: String?
        get() = rawLibraries().filter { it.group.startsWith("org.lwjgl") && it.module == "lwjgl" }.map { it.version }.maxWithOrNull(VersionOrder)

    val jnaVersion: String?
        get() = rawLibraries().firstOrNull { it.group == "net.java.dev.jna" && it.module == "jna" }?.version?.substringBefore('-')

    fun client(): Triple<String, String?, Long?>? = json.obj("downloads")?.obj("client")?.let {
        Triple(it.str("url")!!, it.str("sha1"), it["size"]?.jsonPrimitive?.longOrNull)
    }

    fun assetIndex(): Triple<String, String?, Long?>? = json.obj("assetIndex")?.let {
        Triple(it.str("url")!!, it.str("sha1"), it["size"]?.jsonPrimitive?.longOrNull)
    }

    private fun rawLibraries(host: Host? = null): List<Library> = json.arr("libraries").orEmpty().map { it.jsonObject }.mapNotNull { lib ->
        if (host != null && !allowed(lib.arr("rules"), host)) return@mapNotNull null
        val name = lib.str("name") ?: return@mapNotNull null
        val declared = lib.obj("downloads")
        val artifact = declared?.obj("artifact")
        // Old versions list natives under "classifiers" and leave "artifact" out: there is nothing to put in the classpath.
        if (declared != null && artifact == null) return@mapNotNull null
        val path = artifact?.str("path") ?: Library.mavenPath(name)
        val url = artifact?.str("url") ?: ((lib.str("url") ?: "https://libraries.minecraft.net/").trimEnd('/') + "/" + path)
        Library(name, path, url.ifEmpty { null }, artifact?.str("sha1") ?: lib.str("sha1"), (artifact?.get("size") ?: lib["size"])?.jsonPrimitive?.longOrNull)
    }

    /**
     * Libraries that go to the classpath. LWJGL is left out because the engine puts its Android build instead, and so are
     * the desktop natives. When two versions of the same library are listed (a loader over the game) the loader's wins.
     */
    fun classpath(host: Host): List<Library> {
        val seen = LinkedHashMap<String, Library>()
        for (lib in rawLibraries(host)) {
            if (lib.group.startsWith("org.lwjgl")) continue
            if (lib.classifier?.startsWith("natives-") == true) continue
            val key = "${lib.group}:${lib.module}:${lib.classifier.orEmpty()}"
            if (key !in seen) seen[key] = lib
        }
        return seen.values.toList()
    }

    fun jvmArguments(host: Host): List<String>? = json.obj("arguments")?.arr("jvm")?.let { flatten(it, host) }

    fun gameArguments(host: Host): List<String> =
        json.str("minecraftArguments")?.split(' ')?.filter { it.isNotEmpty() }
            ?: json.obj("arguments")?.arr("game")?.let { flatten(it, host) }.orEmpty()

    /** True when the game takes its features (demo, window size, quick play) from rules in the version file. */
    val hasFeatureRules get() = json.obj("arguments")?.arr("game") != null

    private fun flatten(list: JsonArray, host: Host): List<String> = list.flatMap { e ->
        when (e) {
            is JsonPrimitive -> listOf(e.content)
            is JsonObject -> if (allowed(e.arr("rules"), host)) values(e["value"]) else emptyList()
            else -> emptyList()
        }
    }

    private fun values(e: JsonElement?): List<String> = when (e) {
        is JsonPrimitive -> listOf(e.content)
        is JsonArray -> e.map { it.jsonPrimitive.content }
        else -> emptyList()
    }

    /** This version on top of the one it inherits from, the way the official launcher joins them. */
    fun over(parent: VersionInfo): VersionInfo = VersionInfo(buildJsonObject {
        parent.json.forEach { (k, v) -> put(k, v) }
        json.forEach { (k, v) -> if (k != "libraries" && k != "arguments" && k != "inheritsFrom") put(k, v) }
        put("libraries", buildJsonArray {
            json.arr("libraries").orEmpty().forEach { add(it) }
            parent.json.arr("libraries").orEmpty().forEach { add(it) }
        })
        val mine = json.obj("arguments")
        val theirs = parent.json.obj("arguments")
        if (mine != null || theirs != null) put("arguments", buildJsonObject {
            for (key in listOf("game", "jvm")) put(key, buildJsonArray {
                theirs?.arr(key).orEmpty().forEach { add(it) }
                mine?.arr(key).orEmpty().forEach { add(it) }
            })
        })
    })

    companion object {
        fun parse(text: String) = VersionInfo(parseObject(text))
    }
}

/** Compares dotted versions by number, then by text: 3.3.10 goes after 3.3.3. */
object VersionOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        val x = a.split('.', '-', '+')
        val y = b.split('.', '-', '+')
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrElse(i) { "0" }
            val q = y.getOrElse(i) { "0" }
            val c = if (p.all(Char::isDigit) && q.all(Char::isDigit) && p.length < 10 && q.length < 10) p.toInt().compareTo(q.toInt()) else p.compareTo(q)
            if (c != 0) return c
        }
        return 0
    }
}
