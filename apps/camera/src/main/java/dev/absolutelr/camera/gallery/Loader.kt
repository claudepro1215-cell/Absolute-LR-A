package dev.absolutelr.camera.gallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/** Decodes photos in the size that is going to be seen. Large files are never fully decoded. */
class PhotoLoader(private val context: Context) {
    private val thumbs = object : LruCache<Long, Bitmap>(48 shl 20) { override fun sizeOf(k: Long, v: Bitmap) = v.allocationByteCount }

    fun cached(id: Long): Bitmap? = thumbs[id]
    fun keep(id: Long, b: Bitmap) { thumbs.put(id, b) }

    suspend fun thumb(item: MediaItem, px: Int): Bitmap? = thumbs[item.id] ?: withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.loadThumbnail(item.uri, Size(px, px), null) }.getOrNull()?.also { thumbs.put(item.id, it) }
    }

    /** Whole photo with its longest side near [px]. Keeps the gain map of an Ultra HDR file when the system supports it. */
    suspend fun fit(uri: Uri, px: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                val k = max(info.size.width, info.size.height).toFloat() / px
                if (k > 1f) d.setTargetSize((info.size.width / k).toInt().coerceAtLeast(1), (info.size.height / k).toInt().coerceAtLeast(1))
            }
        }.getOrNull()
    }

    /** Opens a file to read parts of it at 100 %. */
    suspend fun regions(uri: Uri): Regions? = withContext(Dispatchers.IO) {
        runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            // photos of other cameras may be stored turned: those are shown without the 100 % layer
            val turned = context.contentResolver.openInputStream(uri)?.use { androidx.exifinterface.media.ExifInterface(it).rotationDegrees != 0 } ?: true
            if (turned) return@runCatching null
            val dec = context.contentResolver.openInputStream(uri)?.use { BitmapRegionDecoder.newInstance(it) } ?: return@runCatching null
            Regions(dec, o.outWidth, o.outHeight)
        }.getOrNull()
    }

    class Regions(private val dec: BitmapRegionDecoder, val width: Int, val height: Int) {
        suspend fun read(r: Rect, sample: Int): Bitmap? = withContext(Dispatchers.IO) {
            synchronized(dec) { if (dec.isRecycled) null else runCatching { dec.decodeRegion(r, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.DISPLAY_P3) }) }.getOrNull() }
        }
        fun close() = synchronized(dec) { dec.recycle() }
    }
}
