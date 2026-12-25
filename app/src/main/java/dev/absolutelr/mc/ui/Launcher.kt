package dev.absolutelr.mc.ui

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import dev.absolutelr.mc.App
import dev.absolutelr.mc.core.Artifact
import dev.absolutelr.mc.core.DeviceCode
import dev.absolutelr.mc.core.Diagnosis
import dev.absolutelr.mc.core.Doctor
import dev.absolutelr.mc.core.Downloader
import dev.absolutelr.mc.core.Fabric
import dev.absolutelr.mc.core.Instance
import dev.absolutelr.mc.core.JvmPolicy
import dev.absolutelr.mc.core.JvmProfile
import dev.absolutelr.mc.core.Loader
import dev.absolutelr.mc.core.Modrinth
import dev.absolutelr.mc.core.Progress
import dev.absolutelr.mc.core.SessionReport
import dev.absolutelr.mc.core.Pack
import dev.absolutelr.mc.core.Packs
import dev.absolutelr.mc.core.Settings
import dev.absolutelr.mc.core.controls.Bedrock
import dev.absolutelr.mc.core.controls.Book
import dev.absolutelr.mc.core.controls.Layout
import dev.absolutelr.mc.core.controls.LayoutFile
import dev.absolutelr.mc.core.controls.Screen
import dev.absolutelr.mc.core.Stage
import dev.absolutelr.mc.core.VersionManifest
import dev.absolutelr.mc.core.VulkanInfo
import dev.absolutelr.mc.core.safeChild
import dev.absolutelr.mc.disableShaders
import dev.absolutelr.mc.engine.ToolService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class Work(val title: String, val fraction: Float? = null, val detail: String = "")

/** How the last session ended, when it did not end by itself. */
data class Ending(val session: SessionReport, val diagnoses: List<Diagnosis>, val shadersOff: Boolean)

data class State(
    val instances: List<Instance> = emptyList(),
    val selected: Instance? = null,
    val installed: Boolean = false,
    val settings: Settings = Settings(),
    val manifest: VersionManifest? = null,
    val player: String? = null,
    val signIn: DeviceCode? = null,
    val work: Work? = null,
    val error: String? = null,
    val notice: String? = null,
    val sessions: List<SessionReport> = emptyList(),
    val ending: Ending? = null,
    val vulkan: Map<Boolean, VulkanInfo?>? = null,
    val book: Book = Book(),
    /** Of the selected instance. */
    val mods: List<Pack> = emptyList(),
    val shaders: List<Pack> = emptyList(),
)

/** A session and what its log proves about how it ended. */
data class Checkup(val session: SessionReport, val diagnoses: List<Diagnosis>)

/** What the interface can do. Outlives rotations; the game's process has none. */
class Launcher private constructor(context: Context) {
    private val app = App.get(context)
    private val context = app.context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val state = MutableStateFlow(State(settings = app.settings.load()))
    private var job: Job? = null

    val canSignIn get() = app.auth.configured

    init { refresh() }

    fun refresh() = scope.launch {
        val settings = app.settings.load()
        val all = app.instances.all()
        val selected = all.firstOrNull { it.id == settings.selectedInstance } ?: all.firstOrNull()
        val packs = selected?.let { Packs(app.instances.gameDir(it.id)) }
        state.update { it.copy(instances = all, selected = selected, settings = settings, player = app.account.load()?.name, book = app.controls.load(), mods = packs?.mods().orEmpty(), shaders = packs?.shaders().orEmpty()) }
        state.update { it.copy(installed = selected != null && app.installer.isInstalled(selected), sessions = app.sessions.all()) }
    }

    /** One long job at a time, with its error shown in words and never lost. */
    private fun work(title: String, block: suspend CoroutineScope.() -> Unit) {
        if (job?.isActive == true) return
        state.update { it.copy(work = Work(title), error = null, notice = null) }
        job = scope.launch {
            try {
                block()
            } catch (e: Exception) {
                if (isActive && e.message != "Cancelado") state.update { it.copy(error = explain(e)) }
            } finally {
                state.update { it.copy(work = null) }
                refresh()
            }
        }
    }

    fun cancel() { job?.cancel() }
    fun dismiss() = state.update { it.copy(error = null, notice = null, ending = null) }

    fun dismissNotice(which: String) = state.update { if (it.notice == which) it.copy(notice = null) else it }

    private fun explain(e: Exception) = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException -> "No hay conexión a internet. Lo que ya está instalado sigue funcionando."
        else -> e.message ?: e.javaClass.simpleName
    }

    // ---- Instances ----

    fun loadVersions() { if (state.value.manifest == null) work("Buscando versiones") { val m = app.installer.manifest(); state.update { it.copy(manifest = m) } } }

    fun create(name: String, version: String, fabric: Boolean, performancePack: Boolean, done: () -> Unit) = work("Creando la instancia") {
        val loaderVersion = if (fabric) Fabric(app.http).loaders(version).firstOrNull() ?: throw IOException("Fabric no está disponible para la $version") else null
        val instance = Instance(app.instances.newId(name), name, version, if (fabric) Loader.FABRIC else Loader.VANILLA, loaderVersion)
        app.instances.put(instance)
        app.settings.save(app.settings.load().copy(selectedInstance = instance.id))
        refresh() // so the screen shows it while it downloads
        withContext(Dispatchers.Main) { done() }
        if (performancePack) addPerformancePack(instance)
        install(instance, false, this)
    }

    fun select(i: Instance) { app.settings.save(app.settings.load().copy(selectedInstance = i.id)); refresh() }
    fun change(i: Instance) { app.instances.put(i); refresh() }
    fun change(s: Settings) { app.settings.save(s); state.update { it.copy(settings = s) } }
    fun delete(i: Instance) = work("Borrando ${i.name}") { app.instances.remove(i.id) }

    fun installSelected(repair: Boolean = false) = state.value.selected?.let { i -> work(if (repair) "Revisando los archivos" else "Instalando") { install(i, repair, this) } }

    private fun install(i: Instance, repair: Boolean, scope: CoroutineScope) {
        var last = 0L
        app.installer.install(i, repair, { !scope.isActive }) { stage, p ->
            val now = System.nanoTime()
            if (p != null && now - last < 60_000_000 && p.filesDone < p.filesTotal) return@install // the screen does not need more
            last = now
            state.update { it.copy(work = Work(title(stage), p?.let(::fraction), p?.let { x -> "${x.bytesDone shr 20} de ${x.bytesTotal shr 20} MB, ${x.filesDone} de ${x.filesTotal} archivos" }.orEmpty())) }
        }
    }

    private fun title(s: Stage) = when (s) {
        Stage.VERSION -> "Leyendo la versión"
        Stage.LIBRARIES -> "Bajando el juego de Mojang"
        Stage.ASSETS -> "Bajando sonidos y recursos"
        Stage.READY -> "Listo"
    }

    private fun fraction(p: Progress) = if (p.bytesTotal > 0) (p.bytesDone.toFloat() / p.bytesTotal).coerceIn(0f, 1f) else p.filesDone.toFloat() / p.filesTotal

    fun addPerformancePackToSelected() = state.value.selected?.let { i -> work("Buscando Sodium e Iris") { addPerformancePack(i) } }

    private fun addPerformancePack(i: Instance) {
        val (found, missing) = Modrinth(app.http).performancePack(i.gameVersion)
        val mods = File(app.instances.gameDir(i.id), "mods")
        // An older copy of the same mod stops Fabric from starting. Only files this function put there are replaced.
        val list = File(mods, ".lr-performance")
        if (list.isFile) list.readLines().filter { it.isNotBlank() }.forEach { safeChild(mods, it).delete() }
        Downloader(app.http).fetch(found.map { Artifact(it.url, safeChild(mods, it.file), it.sha1, it.size) }, Downloader.Check.SHA1)
        mods.mkdirs()
        list.writeText(found.joinToString("\n") { it.file })
        val versions = found.joinToString(", ") { "${it.project} ${it.version}" + if (it.type != "release") " (${it.type})" else "" }
        state.update { it.copy(notice = if (missing.isEmpty()) "Instalado: $versions" else "Instalado: $versions. No hay para la ${i.gameVersion}: ${missing.joinToString()}") }
    }

    /** Copies what the player picked to where the game looks for it. */
    fun import(i: Instance, folder: String, uris: List<Uri>) = work("Copiando archivos") {
        val target = File(app.instances.gameDir(i.id), folder).apply { mkdirs() }
        val names = uris.map { uri ->
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: throw IOException("Archivo sin nombre")
            val wanted = if (folder == "mods") listOf(".jar") else listOf(".zip")
            if (wanted.none { name.endsWith(it, ignoreCase = true) }) throw IOException("$name no es un archivo ${wanted.first()}")
            val out = safeChild(target, name)
            context.contentResolver.openInputStream(uri)!!.use { input -> out.outputStream().use { input.copyTo(it) } }
            name
        }
        state.update { it.copy(notice = "Agregado: ${names.joinToString()}") }
    }

    private fun packs(change: Packs.() -> Unit) = scope.launch {
        val i = state.value.selected ?: return@launch
        try { Packs(app.instances.gameDir(i.id)).change() } catch (e: Exception) { state.update { it.copy(error = explain(e)) } }
        refresh()
    }
    fun setMod(p: Pack, on: Boolean) = packs { setMod(p, on) }
    fun useShader(p: Pack?) = packs { useShader(p) }
    fun deletePack(p: Pack) = packs { delete(p) }

    // ---- Controls ----

    fun controls(change: (Book) -> Book) { val b = app.controls.update(change); state.update { it.copy(book = b) } }

    fun exportControls(l: Layout, to: Uri) = work("Guardando el perfil") {
        context.contentResolver.openOutputStream(to, "wt")!!.use { it.write(LayoutFile.write(l).toByteArray()) }
        state.update { it.copy(notice = "Perfil guardado") }
    }

    /** A profile of this app or the options.txt of a Minecraft Bedrock. [open] receives it to be looked at before it is saved. */
    fun importControls(from: Uri, screen: Screen, open: (Layout) -> Unit) = work("Leyendo el archivo") {
        val text = context.contentResolver.openInputStream(from)!!.use { input ->
            val bytes = input.readNBytesOrFail(1 shl 20)
            bytes.decodeToString()
        }
        val layout = if (text.trimStart().startsWith("{")) LayoutFile.read(text).copy(id = "") else Bedrock.read(text, screen).let { r ->
            state.update { s -> s.copy(notice = "Tomé de Bedrock: ${r.taken.joinToString(", ").lowercase()}." + if (r.guessed) " El archivo no dice qué hace cada botón: revisá que cada uno esté en su lugar." else "") }
            r.layout
        }
        withContext(Dispatchers.Main) { open(layout) }
    }

    private fun java.io.InputStream.readNBytesOrFail(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
        while (true) { val n = read(buffer); if (n < 0) return out.toByteArray(); out.write(buffer, 0, n); if (out.size() > max) throw IOException("Ese archivo es demasiado grande para ser una configuración") }
    }

    // ---- Account ----

    fun signIn() = work("Pidiendo un código a Microsoft") {
        val code = app.auth.begin()
        state.update { it.copy(signIn = code, work = Work("Esperando que entres en ${code.page}")) }
        try {
            while (isActive) {
                delay(code.intervalSeconds * 1000L)
                val session = app.auth.poll(code) ?: continue
                app.account.save(session)
                break
            }
        } finally {
            state.update { it.copy(signIn = null) }
        }
    }

    fun signOut() { app.account.clear(); refresh() }

    // ---- Playing ----

    /** Everything a start needs outside the game's process; [open] is called with the id of the new session. */
    fun play(open: (Instance, String) -> Unit) {
        val i = state.value.selected ?: return
        work("Preparando") {
            app.account.load()?.let { s ->
                try { app.auth.refresh(s).let { if (it !== s) app.account.save(it) } } catch (e: java.net.UnknownHostException) { /* offline: the game still opens */ }
            }
            val version = app.installer.load(i)
            app.runtimes.prepare(version) { step -> state.update { it.copy(work = Work("Desempaquetando $step", detail = "Solo la primera vez")) } }
            app.instances.put(i.copy(lastPlayed = System.currentTimeMillis()))
            val session = app.sessions.create()
            withContext(Dispatchers.Main) { open(i, session) }
        }
    }

    /** Looks at how a session ended. A process that Android killed cannot say goodbye, so Android is asked. */
    fun sessionEnded(id: String?) = scope.launch {
        val report = (id?.let { SessionReport.build(app.sessions.dir(it)) } ?: app.sessions.latest()) ?: return@launch
        val seen = File(app.sessions.dir(report.meta.id), ".seen")
        if (seen.exists()) return@launch
        val code = report.meta.exitCode
        if (code == null && gameIsRunning()) return@launch
        seen.createNewFile()
        if (code != 0) {
            val found = examine(report, latest = true)
            val killed = if (code == null) listOfNotNull(androidReason(report.meta.startedAt)) else emptyList()
            // A pack that closes the game while it loads would close it again: it is left off, and said.
            val loading = "worldJoined" !in report.meta.milestones || (report.frames?.seconds ?: 0.0) < 60
            val off = loading && disableShaders(app.instances.gameDir(report.meta.instance.id))
            state.update { it.copy(ending = Ending(report, killed + found, off)) }
        } else report.meta.shaderProblem?.let { why ->
            val d = Diagnosis("Iris no pudo usar el pack de shaders", "El juego siguió, pero sin shaders. Probá otra versión del pack u otro renderizador.", why)
            state.update { it.copy(ending = Ending(report, listOf(d), false)) }
        }
        refresh()
    }

    private fun examine(r: SessionReport, latest: Boolean): List<Diagnosis> = listOfNotNull(
        File(app.sessions.dir(r.meta.id), "log.txt"),
        if (latest) File(app.instances.gameDir(r.meta.instance.id), "logs/latest.log") else null,
    ).filter { it.isFile }.asSequence().flatMap { it.readLines() }.let(Doctor::examine)

    /** The last sessions with their causes, read from their logs each time: there is no second record to keep true. */
    suspend fun checkups(): List<Checkup> = withContext(Dispatchers.IO) {
        app.sessions.all().take(12).mapIndexed { n, r -> Checkup(r, if (r.meta.exitCode == 0) emptyList() else examine(r, latest = n == 0)) }
    }

    private fun gameIsRunning() = context.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty().any { it.processName.endsWith(":game") }

    private fun androidReason(since: Long): Diagnosis? {
        if (Build.VERSION.SDK_INT < 30) return null
        val info = context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 10)
            .firstOrNull { it.processName.endsWith(":game") && it.timestamp >= since } ?: return null
        val evidence = "Android: ${info.description ?: "sin descripción"} (motivo ${info.reason}, ${info.pss / 1024} MB)"
        return when (info.reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY -> Diagnosis("Android cerró el juego por falta de memoria", "Bajá la memoria de Java, la resolución o la cantidad de mods.", evidence)
            ApplicationExitInfo.REASON_CRASH_NATIVE -> Diagnosis("Se cerró código nativo del juego o del driver", "Probá otro driver u otro renderizador.", evidence)
            ApplicationExitInfo.REASON_ANR -> Diagnosis("El juego dejó de responder", "Exportá el diagnóstico.", evidence)
            ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> Diagnosis("Cerraste el juego desde Android", "", evidence)
            else -> Diagnosis("Android cerró el juego", "", evidence)
        }
    }

    // ---- Device ----

    fun askDrivers() = work("Consultando los drivers") {
        val answers = listOf(false, true).associateWith { ToolService.vulkan(context, it) }
        state.update { it.copy(vulkan = answers) }
    }

    fun deviceSummary(): String {
        val d = app.device()
        return "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${app.runtimes.paths.soc}. ${d.totalRamMb} MB de RAM, ${d.availableRamMb} libres."
    }

    fun suggestedHeap(i: Instance) = JvmPolicy.heapMb(app.device(), i.loader != Loader.VANILLA)

    companion object {
        @Volatile private var instance: Launcher? = null
        fun get(context: Context) = instance ?: synchronized(this) { instance ?: Launcher(context).also { instance = it } }
    }
}
