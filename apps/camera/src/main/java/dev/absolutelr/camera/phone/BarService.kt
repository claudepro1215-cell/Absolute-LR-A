package dev.absolutelr.camera.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import dev.absolutelr.camera.CameraActivity
import dev.absolutelr.camera.R
import dev.absolutelr.camera.process.DevelopQueue
import dev.absolutelr.camera.store.PhotoEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * LR over the phone's own camera app. That app stays whole: nothing in it is changed, read or replaced. This service draws a small bar
 * on top of it with four ways of working. In "Original" nothing else happens. In the others, each photo taken there keeps its original
 * and LR takes its own burst of the same scene right after, to develop a second version next to it.
 *
 * It lives only while a camera is in use: without one it hides, and ends by itself after a while.
 */
class BarService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var bar: BarView
    private lateinit var queue: DevelopQueue
    private var engine = PhotoEngine.ORIGINAL
    /** Newest photo that was already there. Only later ones are looked at. */
    private var seen = Long.MAX_VALUE
    private var looking: Job? = null
    private var hiding: Job? = null
    private var busy = false
    private val inUse = HashSet<String>()
    private var startedAt = 0L

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = this
        BarLog.open(this)
        BarLog.add("barra iniciada")
        queue = DevelopQueue.get(this)
        engine = PhotoEngine.of(prefs(this).getString(KEY, null))?.takeIf { it in ENGINES } ?: PhotoEngine.ORIGINAL
        bar = BarView(this, ENGINES, engine, onPick = ::pick, onOpen = { open(it) }, onClose = { stopSelf() })
        startedAt = System.currentTimeMillis()
        scope.launch { seen = withContext(Dispatchers.IO) { PhoneCamera.newest(this@BarService)?.first } ?: 0L }
        contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, photos)
        getSystemService(CameraManager::class.java).registerAvailabilityCallback(cameras, main)
        scope.launch { onScreen.collect { arrange() } }
        scope.launch { queue.results.collect { r -> r.stats?.let { s -> BarLog.add("guardada ${r.name}: ${"%.1f".format(r.seconds)} s, ${s.width}×${s.height}, fusionada ${if (s.fused) "sí" else "no"} (parecido ${"%.2f".format(s.phoneMatch)}, aporte ${"%.0f".format(s.phoneShare)} %), memoria ${s.peakMb.toInt()} MB${r.note?.let { n -> " · $n" } ?: ""}"); bar.say(r.note ?: "Listo en ${"%.0f".format(r.seconds)} s. Está al lado de la original, en DCIM › LR Camera") } } }
        scope.launch { queue.errors.collect { BarLog.add("error: $it"); bar.say(it) } }
        scope.launch { queue.jobs.collect { jobs -> if (jobs.isNotEmpty() && ticking?.isActive != true) ticking = launch { while (queue.jobs.value.isNotEmpty()) { bar.progress(queue.progress() ?: 0f); delay(250) }; bar.progress(null) } } }
    }
    private var ticking: Job? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val m = getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(CHANNEL, "LR sobre la cámara", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val stop = PendingIntent.getService(this, 1, Intent(this, BarService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_ring).setContentTitle("Barra de LR sobre la cámara").setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Quitar", stop).build()).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(2, n)
        } catch (e: Exception) { Log.w(TAG, "foreground", e); stopSelf() }
        if (i?.action == STOP) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = null
        contentResolver.unregisterContentObserver(photos)
        getSystemService(CameraManager::class.java).unregisterAvailabilityCallback(cameras)
        scope.cancel()
        bar.hide()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ when it shows

    private val cameras = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(id: String) { inUse += id; arrange() }
        override fun onCameraAvailable(id: String) { inUse -= id; arrange() }
    }

    /** Over a camera that is running, and never over LR itself. */
    private fun arrange() {
        hiding?.cancel()
        if (onScreen.value) { bar.hide(); return }
        if (inUse.isNotEmpty()) { bar.show(); return }
        hiding = scope.launch {
            // changing lens or mode also frees the camera for a moment
            delay(if (System.currentTimeMillis() - startedAt < 6000) 6000 else 900)
            bar.hide()
            delay(IDLE_MS)
            while (queue.pending > 0) delay(IDLE_MS)
            stopSelf()
        }
    }

    // ------------------------------------------------------------------ what it does

    private fun pick(e: PhotoEngine) {
        engine = e
        BarLog.add("modo ${e.label}")
        forget()   // photos taken before choosing were not for this mode
        prefs(this).edit().putString(KEY, e.name).apply()
        bar.say(when (e) {
            PhotoEngine.ORIGINAL -> "Solo la cámara del teléfono. LR no interviene"
            else -> "Dispará como siempre. La original queda, y al toque LR saca la suya: no muevas el teléfono"
        })
    }

    private fun open(e: PhotoEngine) = launchLr(Intent(this, CameraActivity::class.java).putExtra(CameraActivity.OPEN_ENGINE, e.name))

    private val photos = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            // Not for us: but it has been seen, or it would be taken for a new one when the next change is announced (LR saving its own)
            if (engine == PhotoEngine.ORIGINAL || busy || onScreen.value) { forget(); return }
            looking?.cancel()
            looking = scope.launch {
                delay(120)   // one photo is announced several times
                val (id, age) = withContext(Dispatchers.IO) { PhoneCamera.newest(this@BarService) } ?: return@launch
                if (id <= seen) return@launch
                seen = id
                if (age > FRESH_S || inUse.isEmpty()) { BarLog.add("foto $id ignorada: ${if (inUse.isEmpty()) "ninguna cámara en uso" else "de hace $age s"}"); return@launch }
                val photo = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                // The camera is not touched until the original is complete: the other app may still be writing it
                busy = true
                val t = System.currentTimeMillis()
                val whole = withContext(Dispatchers.IO) { complete(photo) }
                BarLog.add("foto $id: ${if (whole) "completa" else "seguía cambiando"} a los ${System.currentTimeMillis() - t} ms")
                if (!whole) { busy = false; bar.say("La cámara todavía estaba guardando su foto. Queda la original"); return@launch }
                if (inUse.isEmpty()) { busy = false; return@launch }
                launchLr(Intent(this@BarService, CameraActivity::class.java).putExtra(CameraActivity.ALONGSIDE, photo.toString()).putExtra(CameraActivity.OPEN_ENGINE, engine.name))
            }
        }
    }

    /** What is in the gallery until now does not count as new. */
    private fun forget() { scope.launch { withContext(Dispatchers.IO) { PhoneCamera.newest(this@BarService) }?.let { (id, _) -> if (seen != Long.MAX_VALUE) seen = maxOf(seen, id) } } }

    /** The file has kept its size for half a second. False if it is still changing after [WHOLE_MS]. */
    private suspend fun complete(photo: Uri): Boolean {
        var last = -1L
        var calm = 0
        for (k in 0 until (WHOLE_MS / 170).toInt()) {
            val n = runCatching { contentResolver.openAssetFileDescriptor(photo, "r")?.use { it.length } }.getOrNull() ?: -1L
            if (n > 0 && n == last) { if (++calm >= 3) return true } else calm = 0
            last = n
            delay(170)
        }
        return false
    }

    private fun launchLr(i: Intent) {
        busy = true
        bar.collapse()
        runCatching { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) }.onFailure { Log.w(TAG, "open LR", it) }
        scope.launch {
            // it either comes to the front in a moment or the system did not let it
            for (k in 1..15) { delay(200); if (onScreen.value) break }
            busy = false
            if (!onScreen.value) BarLog.add("el sistema no dejó abrir LR desde la barra")
            if (!onScreen.value) bar.say("El sistema no dejó abrir LR. Tocá acá y permití «Abrir ventanas nuevas mientras se ejecuta en segundo plano»") { permissions(this@BarService) }
        }
    }

    companion object {
        private const val TAG = "LrBar"
        private const val CHANNEL = "bar"
        private const val STOP = "stop"
        private const val KEY = "engine"
        private const val WHOLE_MS = 6_000L
        private const val IDLE_MS = 45_000L
        /** Older photos are not a shot that has just been taken (a download, an edit). */
        private const val FRESH_S = 20L
        val ENGINES = listOf(PhotoEngine.ORIGINAL, PhotoEngine.REALIST, PhotoEngine.MAX, PhotoEngine.FUSION)

        /** LR's own screen is in front. */
        val onScreen = MutableStateFlow(false)
        @Volatile private var running: BarService? = null
        val active: Boolean get() = running != null

        private fun prefs(c: Context) = c.getSharedPreferences("lr_bar", Context.MODE_PRIVATE)

        fun start(c: Context): Boolean = runCatching { c.startForegroundService(Intent(c, BarService::class.java)) }.onFailure { Log.w(TAG, "start", it) }.isSuccess

        /** Shows [text] on the bar, if there is one. */
        fun say(text: String) { running?.let { s -> s.main.post { s.bar.say(text) } } }

        /** The page where the system keeps the permissions of this app; MIUI has its own, with the ones that only exist there. */
        fun permissions(c: Context) {
            val own = Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", c.packageName)
            val common = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))
            for (i in listOf(own, common)) if (runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        }
    }
}
