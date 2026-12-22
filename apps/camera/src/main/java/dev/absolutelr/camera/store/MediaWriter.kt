package dev.absolutelr.camera.store

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import java.io.OutputStream

/** Every file LR Camera leaves in the phone goes through here: DCIM/LR Camera (samples in Download/LR Camera), visible only once complete. */
class MediaWriter(private val context: Context) {
    private val resolver = context.contentResolver

    private fun values(name: String, mime: String, takenMs: Long, pending: Boolean) = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, DIR)
        put(MediaStore.MediaColumns.DATE_TAKEN, takenMs)
        if (pending) put(MediaStore.MediaColumns.IS_PENDING, 1)
    }

    /** Writes a picture. If [write] fails nothing is left behind. */
    fun image(name: String, mime: String, takenMs: Long, write: (OutputStream) -> Unit): Uri? =
        put(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values(name, mime, takenMs, true), name, write)

    /** Writes a file for the user to take elsewhere, in Downloads. */
    fun download(name: String, mime: String, write: (OutputStream) -> Unit): Uri? = put(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, DOWNLOADS); put(MediaStore.MediaColumns.IS_PENDING, 1)
        }, name, write,
    )

    private fun put(where: Uri, values: ContentValues, name: String, write: (OutputStream) -> Unit): Uri? {
        val uri = resolver.insert(where, values) ?: return null
        return try {
            (resolver.openOutputStream(uri, "w") ?: throw java.io.IOException("sin acceso")).use(write)
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            Log.e("LrMedia", "saving $name", e)
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    /** There is already a finished picture of this app with that name. */
    fun exists(name: String): Boolean = runCatching {
        resolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf(name, "$DIR/"), null,
        )?.use { it.count > 0 } ?: false
    }.getOrDefault(false)

    fun videoValues(name: String, takenMs: Long) = values(name, "video/mp4", takenMs, false)

    companion object { const val DIR = "DCIM/LR Camera"; const val DOWNLOADS = "Download/LR Camera" }
}
