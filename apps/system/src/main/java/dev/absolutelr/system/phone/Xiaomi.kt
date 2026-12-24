package dev.absolutelr.system.phone

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process

/** The permissions that only HyperOS has. Android has no public name for them, so they are read by number: null = unknown. */
object Xiaomi {
    val here = Build.MANUFACTURER.equals("Xiaomi", true)
    private const val AUTOSTART = 10008
    private const val POPUP = 10021

    @SuppressLint("DiscouragedPrivateApi")
    private fun allowed(c: Context, op: Int): Boolean? = try {
        val m = AppOpsManager::class.java.getMethod("checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java)
        (m.invoke(c.getSystemService(AppOpsManager::class.java), op, Process.myUid(), c.packageName) as Int) == AppOpsManager.MODE_ALLOWED
    } catch (_: Throwable) { null }

    /** To open a screen from behind. */
    fun popup(c: Context) = allowed(c, POPUP)

    /** Without it, HyperOS does not let Android start again a service whose process ended. */
    fun autostart(c: Context) = if (here) allowed(c, AUTOSTART) else null

    fun autostartScreens() = arrayOf(
        Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
        Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
    )
}
