package dev.absolutelr.camera.gallery

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import androidx.compose.runtime.Immutable
import dev.absolutelr.camera.LrCameraController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class MediaItem(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val name: String,
    val dateMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val durationMs: Long,
)

/** Photos and videos LR Camera saved (DCIM/LR Camera), newest first, straight from MediaStore. */
class MediaRepository(private val context: Context) {
    private val resolver = context.contentResolver

    suspend fun load(): List<MediaItem> = withContext(Dispatchers.IO) {
        val out = ArrayList<MediaItem>()
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DURATION,
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)"
        val args = arrayOf(
            LrCameraController.MEDIA_DIR + "%",
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
        )
        try {
            resolver.query(collection, projection, selection, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val iType = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val iAdded = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val iW = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                val iH = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val iDur = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    val video = c.getInt(iType) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    val taken = c.getLong(iTaken)
                    out += MediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(base, id),
                        isVideo = video,
                        name = c.getString(iName) ?: "",
                        dateMs = if (taken > 0) taken else c.getLong(iAdded) * 1000,
                        width = c.getInt(iW),
                        height = c.getInt(iH),
                        sizeBytes = c.getLong(iSize),
                        durationMs = c.getLong(iDur),
                    )
                }
            }
        } catch (_: SecurityException) {
            // Without media permission only our own new items are visible; that is fine.
        }
        out
    }

    suspend fun thumbnail(uri: Uri, px: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching { resolver.loadThumbnail(uri, Size(px, px), null) }.getOrNull()
    }

    /** Decoded close to screen size (EXIF orientation applied by ImageDecoder). */
    suspend fun fullImage(uri: Uri, maxPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val scale = maxPx.toFloat() / maxOf(w, h)
                if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
            }
        }.getOrNull()
    }

    sealed interface DeleteResult {
        data object Deleted : DeleteResult
        data class NeedsConfirmation(val sender: IntentSender) : DeleteResult
        data object Failed : DeleteResult
    }

    /** Our own files delete directly; files from before a reinstall need the system's confirmation. */
    suspend fun delete(item: MediaItem): DeleteResult = withContext(Dispatchers.IO) {
        try {
            if (resolver.delete(item.uri, null, null) > 0) DeleteResult.Deleted else DeleteResult.Failed
        } catch (e: RecoverableSecurityException) {
            DeleteResult.NeedsConfirmation(MediaStore.createDeleteRequest(resolver, listOf(item.uri)).intentSender)
        } catch (e: SecurityException) {
            DeleteResult.NeedsConfirmation(MediaStore.createDeleteRequest(resolver, listOf(item.uri)).intentSender)
        }
    }
}
