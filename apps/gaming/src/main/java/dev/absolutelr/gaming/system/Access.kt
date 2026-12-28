package dev.absolutelr.gaming.system

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.profile.Need

/** What Android has allowed so far, and where to go to allow the rest. Checked each time: it can change outside the app. */
class Access(private val c: Context) {
    private val ops = c.getSystemService(AppOpsManager::class.java)

    fun overlay() = Settings.canDrawOverlays(c)
    fun quiet() = c.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
    fun usage() = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
    fun notifications() = c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    fun audio() = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    fun battery() = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
    val xiaomi = Build.MANUFACTURER.equals("Xiaomi", true)

    /** HyperOS asks for a permission of its own to open a window from the background. Android has no public name for it: null = unknown. */
    @SuppressLint("DiscouragedPrivateApi")
    fun popup(): Boolean? = if (!xiaomi) true else try {
        val m = AppOpsManager::class.java.getMethod("checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java)
        (m.invoke(ops, 10021, Process.myUid(), c.packageName) as Int) == AppOpsManager.MODE_ALLOWED
    } catch (_: Throwable) { null }

    fun have(): Set<Need> = buildSet {
        add(Need.NOTHING)
        if (overlay()) add(Need.OVERLAY)
        if (quiet()) add(Need.QUIET)
        if (Link.usable) add(Need.LINK)
    }

    private val self get() = Uri.parse("package:${c.packageName}")
    fun askOverlay() = open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, self))
    fun askQuiet() = open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    fun askUsage() = open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, self)) || open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    fun askNotifications() = open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
    fun details() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self))
    fun askBattery() = open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) || details()
    fun askPopup() = open(Intent("miui.intent.action.APP_PERM_EDITOR").setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")).putExtra("extra_pkgname", c.packageName)) || details()
    fun saver() = open(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
    fun developer() = open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) || open(Intent(Settings.ACTION_SETTINGS))

    /** The other apps of ABSOLUTE LR that are on this phone. */
    fun kin(): Set<Kin> = Kin.entries.filter { it.found() != null }.toSet()
    fun visit(k: Kin): Boolean = k.found()?.let { open(it) } ?: false
    private fun Kin.found() = names.firstNotNullOfOrNull { c.packageManager.getLaunchIntentForPackage(it) }

    fun openShizuku(): Boolean = c.packageManager.getLaunchIntentForPackage(Link.SHIZUKU)?.let { open(it) } ?: false
    /** Its official page: the app is installed by the person, from there or from Google Play. */
    fun getShizuku() = open(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))

    private fun open(i: Intent): Boolean = try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: Exception) { false }
}
