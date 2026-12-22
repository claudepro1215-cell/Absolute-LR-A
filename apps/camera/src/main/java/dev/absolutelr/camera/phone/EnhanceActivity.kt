package dev.absolutelr.camera.phone

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast

/** The icon "Cámara + LR": opens the phone's own camera app with the bar of LR over it. Has no screen; asks once for what Android needs. */
class EnhanceActivity : Activity() {
    private var asked = false
    private var overlay = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        asked = state?.getBoolean("asked") ?: false
        overlay = state?.getBoolean("overlay") ?: false
    }
    override fun onSaveInstanceState(o: Bundle) { o.putBoolean("asked", asked); o.putBoolean("overlay", overlay); super.onSaveInstanceState(o) }

    override fun onResume() {
        super.onResume()
        if (dialog?.isShowing == true) return
        val needed = listOf(Manifest.permission.CAMERA, Manifest.permission.READ_MEDIA_IMAGES).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        when {
            !PhoneCamera.available(this) -> end("No se encontró la cámara del teléfono")
            needed.isNotEmpty() -> if (asked) end("Sin permiso para la cámara y las fotos, LR no puede trabajar junto a la otra cámara") else { asked = true; requestPermissions(needed.toTypedArray(), 1) }
            !Settings.canDrawOverlays(this) -> if (overlay) end("Sin «Mostrar sobre otras apps» no hay barra") else explain()
            else -> { if (!BarService.start(this) || !PhoneCamera.open(this)) Toast.makeText(this, "No se pudo abrir", Toast.LENGTH_SHORT).show(); finish() }
        }
    }

    private var dialog: AlertDialog? = null
    private fun explain() {
        dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("LR sobre la cámara del teléfono")
            .setMessage("Tu cámara se abre igual que siempre y LR agrega una barra chica con cuatro modos. Para dibujarla, Android pide el permiso «Mostrar sobre otras apps». En Xiaomi, permití también «Abrir ventanas nuevas mientras se ejecuta en segundo plano».")
            .setPositiveButton("Dar permiso") { d, _ ->
                overlay = true
                d.dismiss()
                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", packageName, null))) }.onFailure { BarService.permissions(this) }
            }
            .setNegativeButton("Ahora no") { _, _ -> finish() }.setOnCancelListener { finish() }.show()
    }

    private fun end(why: String) { Toast.makeText(this, why, Toast.LENGTH_LONG).show(); finish() }
}
