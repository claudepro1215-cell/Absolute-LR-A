package dev.absolutelr.gaming.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import dev.absolutelr.gaming.App
import dev.absolutelr.gaming.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Records the screen, or takes one picture of it. Lives while it does that and not a second more. */
class CaptureService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var projection: MediaProjection? = null
    private var recorder: ScreenRecorder? = null
    private var ending = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { finish(); return START_NOT_STICKY }
        @Suppress("DEPRECATION") val data = intent?.getParcelableExtra<Intent>(DATA)
        if (data == null || projection != null) { if (projection == null) stopSelf(); return START_NOT_STICKY }
        val record = intent.getBooleanExtra(RECORD, false)
        try {
            startForeground(ID, notification(record), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            val p = getSystemService(MediaProjectionManager::class.java).getMediaProjection(intent.getIntExtra(CODE, 0), data)
            projection = p
            p.registerCallback(object : MediaProjection.Callback() { override fun onStop() { finish() } }, Handler(Looper.getMainLooper()))
            if (record) video(p) else picture(p)
        } catch (e: Exception) { Log.w(TAG, "capture", e); say("No se pudo capturar: ${e.message}"); finish() }
        return START_NOT_STICKY
    }

    private fun name() = "LR_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())

    private fun video(p: MediaProjection) {
        val s = App.get(this).store.settings.value
        val b = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        val k = s.recordHeight.toFloat() / minOf(b.width(), b.height())
        val w = (b.width() * k / 8).toInt() * 8
        val h = (b.height() * k / 8).toInt() * 8
        val values = ContentValues().apply { put(MediaStore.Video.Media.DISPLAY_NAME, name() + ".mp4"); put(MediaStore.Video.Media.MIME_TYPE, "video/mp4"); put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/LR Gaming"); put(MediaStore.Video.Media.IS_PENDING, 1) }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error("sin espacio para el video")
        val file = contentResolver.openFileDescriptor(uri, "rw") ?: error("no se pudo crear el archivo")
        val sound = s.recordAudio && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val r = ScreenRecorder(p, file, w, h, s.recordFps, resources.displayMetrics.densityDpi, sound) { ok ->
            if (ok) contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null) else contentResolver.delete(uri, null, null)
            say(if (ok) "Video guardado en Películas, LR Gaming" else "No se pudo guardar el video")
        }
        recorder = r
        r.start()
        scope.launch { var n = 0; while (true) { _recording.value = n++; delay(1000) } }
    }

    private fun picture(p: MediaProjection) {
        val b = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        val reader = ImageReader.newInstance(b.width(), b.height(), PixelFormat.RGBA_8888, 3)
        val display: VirtualDisplay = p.createVirtualDisplay("lr-shot", b.width(), b.height(), resources.displayMetrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, null)
        scope.launch {
            try {
                delay(650) // Android's own dialog has to be gone
                var image = reader.acquireLatestImage()
                var tries = 0
                while (image == null && tries++ < 20) { delay(60); image = reader.acquireLatestImage() }
                val i = image ?: error("no llegó ninguna imagen")
                val plane = i.planes[0]
                val wide = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, i.height, Bitmap.Config.ARGB_8888)
                wide.copyPixelsFromBuffer(plane.buffer)
                val bmp = Bitmap.createBitmap(wide, 0, 0, i.width, i.height)
                i.close()
                withContext(Dispatchers.IO) {
                    val values = ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, name() + ".png"); put(MediaStore.Images.Media.MIME_TYPE, "image/png"); put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LR Gaming") }
                    val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("sin espacio")
                    contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                say("Captura guardada en Imágenes, LR Gaming")
            } catch (e: Exception) { Log.w(TAG, "picture", e); say("No se pudo capturar: ${e.message}") } finally { display.release(); reader.close(); finish() }
        }
    }

    private fun finish() {
        if (ending) return
        ending = true
        _recording.value = null
        val r = recorder
        val p = projection
        recorder = null
        Thread {
            r?.stop() // closing the file can take a moment
            Handler(Looper.getMainLooper()).post { try { p?.stop() } catch (_: Exception) { }; scope.cancel(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
        }.start()
    }

    override fun onDestroy() { scope.cancel(); _recording.value = null; super.onDestroy() }

    private fun say(text: String) = Handler(Looper.getMainLooper()).post { Toast.makeText(applicationContext, text, Toast.LENGTH_SHORT).show() }

    private fun notification(record: Boolean): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Grabación de pantalla", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val stop = PendingIntent.getService(this, 9, Intent(this, CaptureService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_hole).setContentTitle(if (record) "Grabando la pantalla" else "Capturando la pantalla").setColor(0xFF2A3BFF.toInt()).setOngoing(true)
            .apply { if (record) addAction(Notification.Action.Builder(null, "Detener y guardar", stop).build()) }.build()
    }

    companion object {
        private const val TAG = "LrCapture"
        private const val ID = 42
        private const val CHANNEL = "capture"
        private const val STOP = "stop"
        private const val DATA = "data"
        private const val CODE = "code"
        private const val RECORD = "record"
        private val _recording = MutableStateFlow<Int?>(null)
        /** Seconds recorded, or null. */
        val recording: StateFlow<Int?> = _recording

        fun start(c: Context, record: Boolean, code: Int, data: Intent) { c.startForegroundService(Intent(c, CaptureService::class.java).putExtra(RECORD, record).putExtra(CODE, code).putExtra(DATA, data)) }
        fun stop(c: Context) { if (_recording.value != null) try { c.startService(Intent(c, CaptureService::class.java).setAction(STOP)) } catch (_: Exception) { } }
    }
}
