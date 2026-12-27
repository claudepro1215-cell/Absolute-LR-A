package dev.absolutelr.link

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

enum class LinkState(val title: String, val about: String) {
    ABSENT("Sin instalar", "Shizuku no está instalado. LR funciona igual; con él puede hacer más cosas."),
    STOPPED("Detenido", "Shizuku está instalado, pero no está en marcha. Sin root, se detiene cada vez que se reinicia el teléfono."),
    DENIED("Sin permiso", "Shizuku está en marcha y todavía no le diste permiso a LR Optimizer."),
    READY("Listo", "Shizuku está en marcha y LR Optimizer tiene permiso. Se usa solo cuando hace falta."),
}

/** What an order answered. [code]: 0 is well; [LinkService.DENIED], that the phone does not let ADB do it. */
class Said(val code: Int, val text: String) { val ok: Boolean get() = code == 0; val denied: Boolean get() = code == LinkService.DENIED }

/**
 * The bridge to ADB that Shizuku lends, if the person has it and allows it. The process on the other side only exists while it is used: it starts with the
 * first order and leaves half a minute after the last one, unless somebody [hold]s it.
 */
object Link {
    const val SHIZUKU = "moe.shizuku.privileged.api"
    private const val KEEP_MS = 30_000L

    private val _state = MutableStateFlow(LinkState.ABSENT)
    val state: StateFlow<LinkState> = _state
    val usable: Boolean get() = _state.value == LinkState.READY

    private var app: Context? = null
    private var version = 1
    private var debuggable = false
    private val service = MutableStateFlow<ILink?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val holders = HashSet<String>()
    private var leaving: Job? = null

    private val args by lazy { Shizuku.UserServiceArgs(ComponentName(app!!.packageName, LinkService::class.java.name)).daemon(false).processNameSuffix("link").debuggable(debuggable).version(version) }
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) { service.value = if (binder != null && binder.pingBinder()) ILink.Stub.asInterface(binder) else null }
        override fun onServiceDisconnected(name: ComponentName?) { service.value = null }
    }

    fun init(context: Context, version: Int, debuggable: Boolean) {
        if (app != null) return
        app = context.applicationContext; this.version = version; this.debuggable = debuggable
        try {
            Shizuku.addBinderReceivedListenerSticky { refresh() }
            Shizuku.addBinderDeadListener { service.value = null; refresh() }
            Shizuku.addRequestPermissionResultListener { _, _ -> refresh() }
        } catch (_: Throwable) { }
        refresh()
    }

    fun refresh() {
        _state.value = when {
            app == null -> LinkState.ABSENT
            !alive() -> if (installed()) LinkState.STOPPED else LinkState.ABSENT
            !granted() -> LinkState.DENIED
            else -> LinkState.READY
        }
    }
    private fun alive() = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
    private fun granted() = try { !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED } catch (_: Throwable) { false }
    private fun installed() = try { app!!.packageManager.getPackageInfo(SHIZUKU, 0); true } catch (_: Exception) { false }

    /** Waits a moment for Shizuku to introduce itself, if it is installed. */
    suspend fun await(ms: Long) { if (_state.value == LinkState.STOPPED) withTimeoutOrNull(ms) { state.first { it != LinkState.STOPPED } } }

    fun ask() { try { Shizuku.requestPermission(7) } catch (_: Throwable) { refresh() } }

    /** Shizuku was started by root, and not by ADB. */
    val root: Boolean get() = usable && try { Shizuku.getUid() == 0 } catch (_: Throwable) { false }

    /** Keeps the process while something is being shown second by second. The last one to leave lets it go. */
    fun hold(who: String) { synchronized(holders) { holders += who } }
    fun drop(who: String) { synchronized(holders) { holders -= who }; rest() }

    private fun rest() { scope.launch {
        leaving?.cancel()
        leaving = launch {
            delay(KEEP_MS)
            if (synchronized(holders) { holders.isNotEmpty() } || service.value == null) return@launch
            try { Shizuku.unbindUserService(args, connection, true) } catch (_: Throwable) { }
            service.value = null
        }
    } }

    /** Blocks until the process is there, a few seconds at most. */
    private fun reach(): ILink? {
        check(Looper.myLooper() != Looper.getMainLooper()) { "el puente no se usa desde el hilo principal" }
        if (!usable) return null
        service.value?.let { return it }
        scope.launch { try { Shizuku.bindUserService(args, connection) } catch (_: Throwable) { refresh() } }
        return runBlocking { withTimeoutOrNull(6_000) { service.filterNotNull().first() } }
    }

    private fun <T> through(ask: (ILink) -> T?): T? {
        val s = reach() ?: return null
        scope.launch { leaving?.cancel() }
        return try { ask(s) } catch (_: Exception) { if (!s.asBinder().pingBinder()) { service.value = null; refresh() }; null } finally { rest() }
    }

    // All of these wait for the answer: never from the main thread.

    fun run(vararg order: String, ms: Int = 5_000): Said {
        val r = through { it.run(arrayOf(*order), ms) } ?: return Said(-1, "sin enlace")
        return Said(r.substringBefore('\n').toIntOrNull() ?: -1, r.substringAfter('\n', "").trim())
    }
    /** For what says a lot. Null: there is no bridge, or it said nothing. */
    fun text(vararg order: String, ms: Int = 12_000): String? = through { l -> l.say(arrayOf(*order), ms)?.let { ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().use { r -> r.readText() } } }?.takeIf { it.isNotBlank() }
    /** Opens [part] from nothing [times] times and brings [back] to the front again. What was said of each time. */
    fun openings(part: String, times: Int, back: String): List<String> = through { it.openings(part, times, back) }?.split("\n\n")?.filter { it.isNotBlank() }.orEmpty()
    fun census(): String? = through { it.census() }?.takeIf { it.isNotEmpty() }
    fun file(path: String): String? = through { it.read(path) }?.takeIf { it.isNotEmpty() }
}
