package dev.absolutelr.gaming.link

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import dev.absolutelr.gaming.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

enum class LinkState {
    /** Shizuku is not installed. */ ABSENT,
    /** Installed, but its service is not running (it stops every time the phone restarts, unless there is root). */ STOPPED,
    /** Running, and the person has not allowed LR Gaming yet. */ DENIED,
    /** Allowed. The process starts when something needs it. */ READY,
    /** The process is running now. */ CONNECTED,
}

/**
 * The advanced link: Android does not let an ordinary app see the frames, the CPU load or the game modes of another one, but
 * it does let ADB. Shizuku lends those permissions to a small class ([LinkService]). Everything in LR Gaming works without
 * it, except what is marked as needing it.
 */
object Link {
    const val SHIZUKU = "moe.shizuku.privileged.api"

    private val _state = MutableStateFlow(LinkState.ABSENT)
    val state: StateFlow<LinkState> = _state
    val usable: Boolean get() = _state.value == LinkState.READY || _state.value == LinkState.CONNECTED

    /** 2000 = ADB, 0 = root. */
    @Volatile var uid: Int = -1; private set
    @Volatile private var service: ILink? = null
    private lateinit var app: Context
    private val holders = HashSet<String>()

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(app.packageName, LinkService::class.java.name)).daemon(false).processNameSuffix("link").debuggable(BuildConfig.DEBUG).version(BuildConfig.VERSION_CODE)
    }
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val s = if (binder != null && binder.pingBinder()) ILink.Stub.asInterface(binder) else null
            service = s
            uid = try { s?.uid() ?: -1 } catch (_: Exception) { -1 }
            refresh()
        }
        override fun onServiceDisconnected(name: ComponentName?) { service = null; refresh() }
    }

    fun init(context: Context) {
        app = context.applicationContext
        Shizuku.addBinderReceivedListenerSticky { refresh(); rebind() }
        Shizuku.addBinderDeadListener { service = null; refresh() }
        Shizuku.addRequestPermissionResultListener { _, _ -> refresh(); rebind() }
        refresh()
    }

    fun refresh() {
        _state.value = when {
            !alive() -> if (installed()) LinkState.STOPPED else LinkState.ABSENT
            !granted() -> LinkState.DENIED
            service != null -> LinkState.CONNECTED
            else -> LinkState.READY
        }
    }

    private fun alive() = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
    private fun granted() = try { !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED } catch (_: Throwable) { false }
    private fun installed() = try { app.packageManager.getPackageInfo(SHIZUKU, 0); true } catch (_: PackageManager.NameNotFoundException) { false }

    fun requestPermission() { try { Shizuku.requestPermission(7) } catch (_: Throwable) { refresh() } }

    /** Keeps the process alive while somebody needs it. The last one to leave turns it off. */
    fun hold(who: String) { synchronized(holders) { holders += who }; rebind() }

    fun drop(who: String) {
        val empty = synchronized(holders) { holders -= who; holders.isEmpty() }
        if (empty && service != null) {
            try { Shizuku.unbindUserService(args, connection, true) } catch (_: Throwable) { }
            service = null
            refresh()
        }
    }

    private fun rebind() {
        if (service != null || !usable || synchronized(holders) { holders.isEmpty() }) return
        try { Shizuku.bindUserService(args, connection) } catch (_: Throwable) { refresh() }
    }

    /** Waits a moment for the process to start. Never call from the main thread and then block. */
    suspend fun ready(ms: Long = 4000): Boolean {
        if (service != null) return true
        if (!usable) return false
        return withTimeoutOrNull(ms) { state.first { it == LinkState.CONNECTED }; true } ?: false
    }

    // Blocking calls: from a background thread. Empty text = no answer.

    fun dump(name: String, vararg args: String): String = call { it.dump(name, arrayOf(*args)) } ?: ""

    fun read(path: String): String = call { it.read(path) } ?: ""

    fun threads(pid: Int): String = call { it.threads(pid) } ?: ""

    fun zones(): String = call { it.zones() } ?: ""

    fun census(): String = call { it.census() } ?: ""

    /** 0 = done. Anything else says why not: [LinkService.saturation]. */
    fun saturation(v: Float): Int = call { it.saturation(v) } ?: -3

    class Result(val code: Int, val text: String) { val ok get() = code == 0 }

    fun run(vararg command: String, timeoutMs: Int = 4000): Result {
        val r = call { it.run(arrayOf(*command), timeoutMs) } ?: return Result(-1, "sin enlace")
        return Result(r.substringBefore('\n').toIntOrNull() ?: -1, r.substringAfter('\n', "").trim())
    }

    private fun <T> call(block: (ILink) -> T): T? {
        val s = service ?: return null
        return try { block(s) } catch (_: Exception) { if (!s.asBinder().pingBinder()) { service = null; refresh() }; null }
    }
}
