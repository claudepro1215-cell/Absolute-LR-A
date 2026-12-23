package dev.absolutelr.gaming.capture

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import dev.absolutelr.gaming.App

/** Has no interface of its own: Android only lets an activity ask for permission to see the screen. */
class CaptureActivity : ComponentActivity() {
    private val record by lazy { intent.getBooleanExtra(RECORD, false) }

    private val screen = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == RESULT_OK && data != null) CaptureService.start(this, record, r.resultCode, data)
        finish()
    }
    private val audio = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ask() } // without it, the video has no sound

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val sound = App.get(this).store.settings.value.recordAudio
        if (record && sound && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) audio.launch(Manifest.permission.RECORD_AUDIO) else ask()
    }

    private fun ask() {
        val m = getSystemService(MediaProjectionManager::class.java)
        try {
            screen.launch(if (Build.VERSION.SDK_INT >= 34) m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) else m.createScreenCaptureIntent())
        } catch (_: Exception) { Toast.makeText(this, "Este sistema no permite capturar la pantalla", Toast.LENGTH_SHORT).show(); finish() }
    }

    companion object {
        private const val RECORD = "record"
        fun open(c: Context, record: Boolean) = c.startActivity(Intent(c, CaptureActivity::class.java).putExtra(RECORD, record).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }
}
