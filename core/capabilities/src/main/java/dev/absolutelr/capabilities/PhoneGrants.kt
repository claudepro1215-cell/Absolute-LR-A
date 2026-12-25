package dev.absolutelr.capabilities

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Asks Android each time: a permission can be taken away while the app is open. */
class PhoneGrants(context: Context) : Grants {
    private val app = context.applicationContext
    private val notes = app.getSystemService(NotificationManager::class.java)

    override fun has(p: Permit): Boolean = when (p) {
        Permit.WRITE -> Settings.System.canWrite(app)
        Permit.QUIET -> notes?.isNotificationPolicyAccessGranted == true
    }

    /** The screens where it is given, the most exact first. */
    fun screens(p: Permit): List<Intent> {
        val mine = Uri.parse("package:${app.packageName}")
        return when (p) {
            Permit.WRITE -> listOf(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, mine), Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS))
            Permit.QUIET -> listOf(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        } + Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, mine)
    }
}
