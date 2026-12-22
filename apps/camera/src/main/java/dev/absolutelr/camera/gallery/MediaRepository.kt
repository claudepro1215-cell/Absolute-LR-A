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
import androidx.exifinterface.media.ExifInterface
import dev.absolutelr.camera.phone.PhoneCamera
import dev.absolutelr.camera.store.MediaWriter
import dev.absolutelr.media.MotionPhoto
import java.io.File
import java.util.Locale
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
    val mime: String = "",
) {
    val isLive: Boolean get() = !isVideo && MediaNaming.isMotionPhoto(name)
    val isRaw: Boolean get() = MediaNaming.isRaw(name, mime)
    val engine: String? get() = MediaNaming.engineBadge(name, mime)
}

/** How LR Camera names what it saves; pure so it is covered by unit tests (Live regression). */
object MediaNaming {
    /** Motion Photo written by LR Live (or any camera following the …MP.jpg naming). */
    fun isMotionPhoto(name: String): Boolean = MotionPhoto.FILE_NAME_REGEX.matches(name)
    fun isRaw(name: String, mime: String): Boolean = mime == "image/x-adobe-dng" || name.endsWith(".dng", ignoreCase = true)

    /** Which LR engine produced it, from the name the camera wrote. */
    fun engineBadge(name: String, mime: String): String? = when {
        "_NIGHT" in name -> "NOCHE"
        "_HDR" in name -> "HDR"
        "_FUSION" in name -> "FUSION"
        "_DETAIL" in name -> "DETALLE"
        isRaw(name, mime) -> "RAW"
        else -> null
    }
}

/** What the gallery shows in "Información": read from the file's own EXIF. */
data class PhotoDetails(
    val model: String?,
    val iso: String?,
    val exposure: String?,
    val aperture: String?,
    val focal: String?,
    val processing: String?,
)

/** Whose photos the gallery shows. */
enum class Source(val dir: String) { LR(MediaWriter.DIR), PHONE(PhoneCamera.DIR) }

/** Photos and videos that LR Camera or the phone's own camera saved, newest first, straight from MediaStore. */
class MediaRepository(private val context: Context) {
    private val resolver = context.contentResolver

    suspend fun load(from: Source = Source.LR): List<MediaItem> = withContext(Dispatchers.IO) {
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
            MediaStore.MediaColumns.MIME_TYPE,
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)"
        val args = arrayOf(
            from.dir + "/%",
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
                val iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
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
                        mime = c.getString(iMime) ?: "",
                    )
                }
            }
        } catch (_: SecurityException) {
            // Without media permission only our own new items are visible; that is fine.
        }
        out
    }

    /** Extracts the embedded video of a Motion Photo to the cache (for playback). */
    suspend fun motionClip(item: MediaItem): File? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = resolver.openInputStream(item.uri)?.use { it.readBytes() } ?: return@runCatching null
            val parsed = MotionPhoto.parse(bytes) ?: return@runCatching null
            val dir = File(context.cacheDir, "motion").apply { mkdirs() }
            val out = File(dir, "${item.id}.mp4")
            if (!out.exists() || out.length() != parsed.videoLength.toLong()) {
                out.writeBytes(bytes.copyOfRange(parsed.videoOffset, parsed.videoOffset + parsed.videoLength))
            }
            out
        }.getOrNull()
    }

    /** Saves the movement of a Motion Photo as a normal MP4 next to it. */
    suspend fun exportMotion(item: MediaItem): Uri? = withContext(Dispatchers.IO) {
        val clip = motionClip(item) ?: return@withContext null
        val values = android.content.ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, item.name.substringBeforeLast('.') + "_movimiento")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, MediaWriter.DIR)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
        runCatching { resolver.openOutputStream(uri)?.use { out -> clip.inputStream().use { it.copyTo(out) } }; uri }
            .getOrElse { resolver.delete(uri, null, null); null }
    }

    suspend fun details(item: MediaItem): PhotoDetails? = withContext(Dispatchers.IO) {
        if (item.isVideo) return@withContext null
        runCatching {
            resolver.openInputStream(item.uri)?.use { input ->
                val e = ExifInterface(input)
                val exp = e.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)
                val fn = e.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
                val fl = e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
                PhotoDetails(
                    model = listOfNotNull(e.getAttribute(ExifInterface.TAG_MAKE), e.getAttribute(ExifInterface.TAG_MODEL)).joinToString(" ").ifBlank { null },
                    iso = e.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY),
                    exposure = if (exp > 0) shutterLabel(exp) else null,
                    aperture = if (fn > 0) String.format(Locale.ROOT, "f/%.1f", fn) else null,
                    focal = if (fl > 0) String.format(Locale.ROOT, "%.2f mm", fl) else null,
                    processing = e.getAttribute(ExifInterface.TAG_USER_COMMENT)?.takeIf { it.isNotBlank() }
                        ?: e.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION)?.takeIf { it.isNotBlank() },
                )
            }
        }.getOrNull()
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

fun shutterLabel(seconds: Double): String =
    if (seconds >= 0.5) String.format(Locale.ROOT, "%.1f s", seconds) else "1/${(1.0 / seconds).let { Math.round(it) }} s"
