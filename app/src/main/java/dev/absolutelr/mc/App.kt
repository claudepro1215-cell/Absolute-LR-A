package dev.absolutelr.mc

import android.app.ActivityManager
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.absolutelr.mc.core.Device
import dev.absolutelr.mc.core.GamePaths
import dev.absolutelr.mc.core.Instance
import dev.absolutelr.mc.core.Instances
import dev.absolutelr.mc.core.Installer
import dev.absolutelr.mc.core.JsonStore
import dev.absolutelr.mc.core.LenientJson
import dev.absolutelr.mc.core.MicrosoftAuth
import dev.absolutelr.mc.core.Session
import dev.absolutelr.mc.core.controls.BookStore
import dev.absolutelr.mc.core.SessionReport
import dev.absolutelr.mc.core.Settings
import dev.absolutelr.mc.core.UrlHttp
import dev.absolutelr.mc.core.safeChild
import dev.absolutelr.mc.engine.Runtimes
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The pieces of the app, built once per process. The launcher and the game share the files, not the objects. */
class App private constructor(val context: Context) {
    // Internal storage: the shared one goes through an extra file system layer (FUSE) on every read.
    val paths = GamePaths(File(context.filesDir, "minecraft"))
    val instances = Instances(File(context.filesDir, "launcher"))
    val settings = JsonStore(File(context.filesDir, "launcher/settings.json"), Settings.serializer()) { Settings() }
    val controls = BookStore(File(context.filesDir, "launcher/controls.json"), File(context.filesDir, "launcher/settings.json"))
    val sessions = Sessions(File(context.filesDir, "sessions"))
    val http = UrlHttp("AbsoluteLR/${BuildConfig.VERSION_NAME} (${context.packageName})")
    val installer = Installer(http, paths)
    val runtimes = Runtimes(context)
    val auth = MicrosoftAuth(http, BuildConfig.MS_CLIENT_ID)
    val account = AccountStore(File(context.filesDir, "launcher/account.bin"))

    fun device(): Device {
        val m = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        return Device((m.totalMem shr 20).toInt(), (m.availMem shr 20).toInt(), Runtime.getRuntime().availableProcessors())
    }

    companion object {
        @Volatile private var instance: App? = null
        fun get(context: Context): App = instance ?: synchronized(this) { instance ?: App(context.applicationContext).also { instance = it } }
    }
}

/** Measured sessions: a folder each, with the frames, the samples, the logs and what was running. */
class Sessions(private val root: File) {
    private val keep = 60

    fun dir(id: String) = safeChild(root, id)

    fun create(): String {
        val id = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        dir(id).mkdirs()
        root.listFiles().orEmpty().filter { it.isDirectory }.sortedByDescending { it.name }.drop(keep).forEach { it.deleteRecursively() }
        return id
    }

    fun all(): List<SessionReport> = root.listFiles().orEmpty().sortedByDescending { it.name }.mapNotNull(SessionReport::build)
    fun latest(): SessionReport? = root.listFiles().orEmpty().filter { File(it, "meta.json").isFile }.maxByOrNull { it.name }?.let(SessionReport::build)
}

/** The account, encrypted with a key that the phone's secure hardware holds and never hands over. */
class AccountStore(private val file: File) {
    private val alias = "lr-account"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build(),
            )
            generateKey()
        }
    }

    fun load(): Session? = try {
        if (!file.isFile) null else {
            val bytes = file.readBytes()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12)) }
            LenientJson.decodeFromString(Session.serializer(), cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString())
        }
    } catch (e: Exception) {
        null // a key lost by the phone means signing in again, nothing worse
    }

    fun save(session: Session) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.iv + cipher.doFinal(LenientJson.encodeToString(Session.serializer(), session).encodeToByteArray())
        val tmp = File(file.path + ".tmp").apply { parentFile!!.mkdirs(); writeBytes(sealed) }
        if (!tmp.renameTo(file)) throw java.io.IOException("No se pudo guardar la cuenta")
    }

    fun clear() { file.delete() }
}

/** Packs of the game that are on right now: without them, two measurements cannot be told apart. */
fun activePacks(gameDir: File): List<String> = buildList {
    val iris = File(gameDir, "config/iris.properties")
    if (iris.isFile) {
        val p = iris.readLines().filter { '=' in it }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        if (p["enableShaders"] != "false") p["shaderPack"]?.takeIf { it.isNotEmpty() }?.let { add("shader: $it") }
    }
    File(gameDir, "mods").listFiles()?.filter { it.name.endsWith(".jar") }?.sortedBy { it.name }?.forEach { add("mod: ${it.name}") }
}

/** Turns Iris's pack off without touching the pack or the rest of its settings. True if one was on. */
fun disableShaders(gameDir: File): Boolean {
    val iris = File(gameDir, "config/iris.properties")
    if (!iris.isFile || activePacks(gameDir).none { it.startsWith("shader: ") }) return false
    val lines = iris.readLines().filterNot { it.trim().startsWith("enableShaders") }
    dev.absolutelr.mc.core.writeAtomically(iris, (lines + "enableShaders=false").joinToString("\n", postfix = "\n"))
    return true
}

fun Instance.describe(): String = gameVersion + if (loader == dev.absolutelr.mc.core.Loader.FABRIC) " con Fabric $loaderVersion" else ""
