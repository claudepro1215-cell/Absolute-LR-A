package dev.absolutelr.camera.phone

import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

/**
 * The camera app that came with the phone, whole and untouched. LR Camera does not modify it, copy it or speak in its name: it opens
 * it like the launcher does, and finds afterwards the photos that the user took there.
 */
object PhoneCamera {
    const val PACKAGE = "com.android.camera"
    /** Where Xiaomi Camera saves. */
    const val DIR = "DCIM/Camera"
    /** Brand of the phone as a name: "Xiaomi". */
    val brand: String = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }.ifEmpty { "el teléfono" }

    /** When it was opened from here, to know which photos are new on return. 0 = it was not. */
    @Volatile private var leftAt = 0L

    fun available(context: Context): Boolean = runCatching { context.packageManager.getLaunchIntentForPackage(PACKAGE) != null }.getOrDefault(false)

    /** False if the phone does not have it or does not allow opening it. */
    fun open(activity: Activity): Boolean = runCatching {
        activity.startActivity(activity.packageManager.getLaunchIntentForPackage(PACKAGE) ?: return false)
        leftAt = System.currentTimeMillis()
        true
    }.getOrDefault(false)

    class News(val count: Int, val newest: Uri, val megapixels: Float)

    /** The photos taken there since [open], once. */
    fun news(context: Context): News? {
        val since = leftAt.takeIf { it > 0 } ?: return null
        leftAt = 0
        val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT)
        return runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, columns, "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DATE_ADDED} >= ?",
                arrayOf("$DIR/%", "${since / 1000 - 1}"), "${MediaStore.MediaColumns.DATE_ADDED} DESC, ${MediaStore.MediaColumns._ID} DESC",
            )?.use { c -> if (c.moveToFirst()) News(c.count, ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)), c.getLong(1) * c.getLong(2) / 1e6f) else null }
        }.getOrNull()
    }
}
