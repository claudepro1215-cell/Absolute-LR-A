package dev.absolutelr.capabilities

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.provider.Settings

/** Asks Android each time: a permission can be taken away while the app is open. */
class PhoneGrants(context: Context, /** Whether the bridge to ADB is there: who knows it is the app that uses it. */ private val linked: () -> Boolean = { false }) : Grants {
    private val app = context.applicationContext
    private val notes = app.getSystemService(NotificationManager::class.java)

    override fun has(p: Permit): Boolean = when (p) {
        Permit.WRITE -> Settings.System.canWrite(app)
        Permit.QUIET -> notes?.isNotificationPolicyAccessGranted == true
        Permit.USAGE -> usage()
        Permit.DEEP -> secure || linked()
        Permit.LINK -> linked()
        Permit.NOTIFY -> notes?.areNotificationsEnabled() == true
        Permit.REST -> app.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(app.packageName) == true
        Permit.FILES -> Environment.isExternalStorageManager()
    }

    /** Given once with ADB, it stays: LR writes these settings by itself, without the bridge. */
    val secure: Boolean get() = app.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private fun usage(): Boolean = try {
        when (app.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName)) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_DEFAULT -> app.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
            else -> false
        }
    } catch (_: Exception) { false }

    /** The screens where it is given, the most exact first. */
    @SuppressLint("BatteryLife")
    fun screens(p: Permit): List<Intent> {
        val mine = Uri.parse("package:${app.packageName}")
        return when (p) {
            Permit.WRITE -> listOf(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, mine), Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS))
            Permit.QUIET -> listOf(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            Permit.USAGE -> listOf(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, mine), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            Permit.NOTIFY -> listOf(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName))
            Permit.REST -> listOf(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, mine), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            Permit.FILES -> listOf(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, mine), Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            // these two are not given in a screen of Android: the page «Ajustes avanzados» says how
            Permit.DEEP, Permit.LINK -> emptyList()
        } + Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, mine)
    }
}
