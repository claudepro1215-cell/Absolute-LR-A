package dev.absolutelr.mc.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException

enum class Stage { VERSION, LIBRARIES, ASSETS, READY }

/** Brings a version from the servers of Mojang (and Fabric) and leaves it ready to launch. Nothing ships inside the app. */
class Installer(private val http: Http, private val paths: GamePaths, private val downloader: Downloader = Downloader(http)) {

    fun manifest(): VersionManifest {
        val cached = File(paths.versions, "manifest.json")
        return try {
            val text = http.text(VersionManifest.URL)
            VersionManifest.parse(text).also { writeAtomically(cached, text) }
        } catch (e: IOException) {
            // Offline: the last list is better than none, and what is installed keeps working.
            if (cached.isFile) VersionManifest.parse(cached.readText()) else throw e
        }
    }

    /** The version as it is launched, with its parent already merged. Reads only the disk. */
    fun load(instance: Instance): VersionInfo {
        val own = VersionInfo.parse(paths.versionJson(instance.versionId).readText())
        val parent = own.inheritsFrom ?: return own
        return own.over(VersionInfo.parse(paths.versionJson(parent).readText()))
    }

    /** What has to be on disk for the instance, except the assets, which need their index first. */
    private fun artifacts(instance: Instance, version: VersionInfo): List<Artifact> = buildList {
        val (url, sha1, size) = version.client() ?: throw IOException("${instance.gameVersion} no tiene cliente para bajar")
        add(Artifact(url, paths.versionJar(instance.gameVersion), sha1, size))
        for (lib in version.classpath(Host())) {
            add(Artifact(lib.url ?: continue, safeChild(paths.libraries, lib.path), lib.sha1, lib.size))
        }
    }

    fun isInstalled(instance: Instance): Boolean = try {
        val version = load(instance)
        val index = assetIndexFile(version)
        index.isFile && downloader.missing(artifacts(instance, version) + assets(index), Downloader.Check.SIZE).isEmpty()
    } catch (e: Exception) {
        false
    }

    fun install(instance: Instance, repair: Boolean = false, cancelled: () -> Boolean = { false }, onProgress: (Stage, Progress?) -> Unit = { _, _ -> }): VersionInfo {
        val check = if (repair) Downloader.Check.SHA1 else Downloader.Check.SIZE
        onProgress(Stage.VERSION, null)
        val gameJson = paths.versionJson(instance.gameVersion)
        if (repair || !gameJson.isFile) {
            val entry = manifest()[instance.gameVersion] ?: throw IOException("Mojang no publica la versión ${instance.gameVersion}")
            downloader.fetch(listOf(Artifact(entry.url, gameJson, entry.sha1)), Downloader.Check.SHA1, cancelled)
        }
        if (instance.loader == Loader.FABRIC && (repair || !paths.versionJson(instance.versionId).isFile)) {
            val profile = Fabric(http).profile(instance.gameVersion, instance.loaderVersion ?: throw IOException("Falta la versión de Fabric"))
            writeAtomically(paths.versionJson(instance.versionId), LenientJson.encodeToString(JsonObject.serializer(), profile))
        }
        val version = load(instance)

        onProgress(Stage.LIBRARIES, null)
        downloader.fetch(artifacts(instance, version), check, cancelled) { onProgress(Stage.LIBRARIES, it) }

        onProgress(Stage.ASSETS, null)
        val index = assetIndexFile(version)
        version.assetIndex()?.let { (url, sha1, size) -> downloader.fetch(listOf(Artifact(url, index, sha1, size)), Downloader.Check.SHA1, cancelled) }
        downloader.fetch(assets(index), check, cancelled) { onProgress(Stage.ASSETS, it) }
        layOutOldAssets(version, index)
        onProgress(Stage.READY, null)
        return version
    }

    private fun assetIndexFile(version: VersionInfo) = safeChild(File(paths.assets, "indexes"), "${version.assetsId}.json")

    private fun objects(index: File): Map<String, Pair<String, Long?>> =
        parseObject(index.readText()).obj("objects").orEmpty().mapValues { (_, v) ->
            val o = v.jsonObject
            val hash = o.str("hash")!!
            require(hash.length == 40 && hash.all { it in "0123456789abcdef" }) { "Índice de recursos inválido" }
            hash to o["size"]?.jsonPrimitive?.longOrNull
        }

    private fun assets(index: File): List<Artifact> = objects(index).values.distinct().map { (hash, size) ->
        val rel = "${hash.take(2)}/$hash"
        Artifact("https://resources.download.minecraft.net/$rel", File(paths.assets, "objects/$rel"), hash, size)
    }

    /** Up to 1.7.2 the game opened its sounds and textures by name. */
    private fun layOutOldAssets(version: VersionInfo, index: File) {
        val root = parseObject(index.readText())
        val flat = root["virtual"]?.jsonPrimitive?.content == "true" || root["map_to_resources"]?.jsonPrimitive?.content == "true"
        if (!flat) return
        val target = File(paths.assets, "virtual/${version.assetsId}")
        for ((name, entry) in objects(index)) {
            val out = safeChild(target, name)
            if (out.isFile && out.length() == entry.second) continue
            out.parentFile.mkdirs()
            File(paths.assets, "objects/${entry.first.take(2)}/${entry.first}").copyTo(out, overwrite = true)
        }
    }
}

class Fabric(private val http: Http) {
    private val base = "https://meta.fabricmc.net/v2/versions/loader"

    /** Stable loader versions for a game version, newest first; empty when Fabric does not support it. */
    fun loaders(gameVersion: String): List<String> = try {
        LenientJson.parseToJsonElement(http.text("$base/$gameVersion")).jsonArray.map { it.jsonObject.obj("loader")!! }
            .sortedByDescending { it["stable"]?.jsonPrimitive?.content == "true" }.map { it.str("version")!! }
    } catch (e: HttpException) {
        if (e.code in 400..404) emptyList() else throw e
    }

    /** The version file for the pair, with the SHA-1 of every library: Fabric's own list does not always carry it. */
    fun profile(gameVersion: String, loader: String): JsonObject {
        val profile = parseObject(http.text("$base/$gameVersion/$loader/profile/json"))
        val libraries = profile.arr("libraries").orEmpty().map { it.jsonObject }.map { lib ->
            if (lib.str("sha1") != null) return@map lib
            val url = (lib.str("url") ?: "https://maven.fabricmc.net/").trimEnd('/') + "/" + Library.mavenPath(lib.str("name")!!)
            val sha1 = http.text("$url.sha1").trim().substringBefore(' ')
            require(sha1.length == 40) { "SHA-1 inválido para ${lib.str("name")}" }
            JsonObject(lib + ("sha1" to kotlinx.serialization.json.JsonPrimitive(sha1)))
        }
        return JsonObject(profile + ("libraries" to JsonArray(libraries)))
    }
}

data class ModFile(val project: String, val version: String, val type: String, val file: String, val url: String, val sha1: String, val size: Long?)

/** Modrinth's public API: mods straight from their authors, with their hash. */
class Modrinth(private val http: Http) {

    /** Newest file of [project] for a game version; prefers finished releases over betas. */
    fun latest(project: String, gameVersion: String, loader: String = "fabric"): ModFile? {
        fun quoted(s: String) = "%5B%22$s%22%5D" // ["s"]
        val list = LenientJson.parseToJsonElement(
            http.text("https://api.modrinth.com/v2/project/$project/version?loaders=${quoted(loader)}&game_versions=${quoted(gameVersion)}"),
        ).jsonArray.map { it.jsonObject }
        val best = list.firstOrNull { it.str("version_type") == "release" } ?: list.firstOrNull() ?: return null
        val files = best.arr("files").orEmpty().map { it.jsonObject }
        val file = files.firstOrNull { it["primary"]?.jsonPrimitive?.content == "true" } ?: files.firstOrNull() ?: return null
        val name = file.str("filename")!!
        return ModFile(project, best.str("version_number").orEmpty(), best.str("version_type").orEmpty(), name, file.str("url")!!, file.obj("hashes")!!.str("sha1")!!, file["size"]?.jsonPrimitive?.longOrNull)
    }

    /** Sodium and Iris (with Fabric API, which Sodium asks for) for a game version. The second list is what was missing. */
    fun performancePack(gameVersion: String): Pair<List<ModFile>, List<String>> {
        val wanted = listOf("fabric-api", "sodium", "iris")
        val found = wanted.associateWith { latest(it, gameVersion) }
        return found.values.filterNotNull() to found.filterValues { it == null }.keys.toList()
    }
}
