package dev.absolutelr.system.link

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import dev.absolutelr.system.BuildConfig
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

enum class LinkState {
    /** Shizuku is not installed. */ ABSENT,
    /** Installed, but its service is not running: without root it stops every time the phone restarts. */ STOPPED,
    /** Running, and the person has not allowed LR System yet. */ DENIED,
    /** Allowed. The process starts when a button needs it. */ READY,
}

/** The same bridge as LR Gaming, cut down to turning things on and off. */
object Link {
    const val SHIZUKU = "moe.shizuku.privileged.api"
    private const val KEEP_MS = 30_000L

    private val _state = MutableStateFlow(LinkState.ABSENT)
    val state: StateFlow<LinkState> = _state
    val usable: Boolean get() = _state.value == LinkState.READY

    private lateinit var app: Context
    private val service = MutableStateFlow<ILink?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var leaving: Job? = null

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(app.packageName, LinkService::class.java.name)).daemon(false).processNameSuffix("link").debuggable(BuildConfig.DEBUG).version(BuildConfig.VERSION_CODE)
    }
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) { service.value = if (binder != null && binder.pingBinder()) ILink.Stub.asInterface(binder) else null }
        override fun onServiceDisconnected(name: ComponentName?) { service.value = null }
    }

    fun init(context: Context) {
        app = context.applicationContext
        Shizuku.addBinderReceivedListenerSticky { refresh() }
        Shizuku.addBinderDeadListener { service.value = null; refresh() }
        Shizuku.addRequestPermissionResultListener { _, _ -> refresh() }
        refresh()
    }

    fun refresh() {
        _state.value = when {
            !alive() -> if (installed()) LinkState.STOPPED else LinkState.ABSENT
            !granted() -> LinkState.DENIED
            else -> LinkState.READY
        }
    }

    private fun alive() = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
    private fun granted() = try { !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED } catch (_: Throwable) { false }
    private fun installed() = try { app.packageManager.getPackageInfo(SHIZUKU, 0); true } catch (_: PackageManager.NameNotFoundException) { false }

    fun requestPermission() { try { Shizuku.requestPermission(7) } catch (_: Throwable) { refresh() } }

    /** Shizuku was started by root, and not by ADB. */
    val root: Boolean get() = usable && try { Shizuku.getUid() == 0 } catch (_: Throwable) { false }

    suspend fun run(order: String): Boolean = call(order) == 0

    /** Runs one of the orders that [Orders.accepts] and returns how it ended: 0 = well. */
    suspend fun call(order: String): Int = through { it.run(order) } ?: -1

    /** What the recorder of Xiaomi has running. Null if it cannot be known. */
    suspend fun recorder(): Awake? = Awake.read(through { it.recorder() })

    /** Starts the process if it is not there, and leaves it a moment in case another order follows. Null: it could not be asked. */
    private suspend fun <T : Any> through(ask: (ILink) -> T?): T? = withContext(Dispatchers.Main.immediate) {
        if (!usable) return@withContext null
        leaving?.cancel()
        val s = service.value ?: run {
            try { Shizuku.bindUserService(args, connection) } catch (_: Throwable) { refresh(); return@withContext null }
            withTimeoutOrNull(5_000) { service.filterNotNull().first() }
        }
        val said = if (s == null) null else withContext(Dispatchers.IO) { try { ask(s) } catch (_: Exception) { null } }
        leaving = scope.launch {
            delay(KEEP_MS)
            try { Shizuku.unbindUserService(args, connection, true) } catch (_: Throwable) { }
            service.value = null
        }
        said
    }
}
