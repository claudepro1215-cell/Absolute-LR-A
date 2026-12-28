package dev.absolutelr.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * The pictures that the person chose as icons. They are copied, small, into the folder of the launcher: the permission over the original ends with the
 * process, and the picture may be moved or deleted. The name is made of what is inside, so the same one is not kept twice.
 */
class IconFiles(context: Context) {
    private val resolver = context.contentResolver
    private val dir = File(context.filesDir, "icons")

    /** Copies what is in [uri]. Null if it is not a picture that this phone can read. */
    fun take(uri: Uri): String? = try {
        val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { d, info, _ ->
            val k = maxOf(SIDE / info.size.width.toFloat(), SIDE / info.size.height.toFloat()).coerceAtMost(1f)
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
        }
        val s = minOf(b.width, b.height)
        val square = Bitmap.createBitmap(b, (b.width - s) / 2, (b.height - s) / 2, s, s)
        val out = ByteArrayOutputStream()
        square.compress(Bitmap.CompressFormat.WEBP_LOSSY, 92, out)
        put(out.toByteArray())
    } catch (e: Exception) {
        Log.w("LrLauncher", "Not a picture: $uri", e); null
    } catch (e: OutOfMemoryError) { null }

    private fun put(bytes: ByteArray): String {
        val name = MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) } + ".webp"
        dir.mkdirs()
        val f = File(dir, name)
        if (!f.exists()) { val t = File(dir, "$name.tmp"); t.writeBytes(bytes); check(t.renameTo(f)) }
        return name
    }

    private fun file(name: String): File? = name.takeIf { NAME.matches(it) }?.let { File(dir, it) }?.takeIf { it.isFile }
    fun load(name: String): Bitmap? = file(name)?.let { BitmapFactory.decodeFile(it.path) }

    /** For the copy in a file: name → what is inside, as text. */
    fun pack(names: Set<String>): Map<String, String> = names.mapNotNull { n -> file(n)?.let { n to Base64.encodeToString(it.readBytes(), FLAGS) } }.toMap()
    fun unpack(all: Map<String, String>) = all.forEach { (n, t) -> runCatching { if (NAME.matches(n)) put(Base64.decode(t, FLAGS)) } }

    /** Deletes the ones that nothing uses any more. */
    fun sweep(used: Set<String>) { dir.listFiles()?.forEach { if (it.name !in used) it.delete() } }

    private companion object {
        const val SIDE = 288
        const val FLAGS = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        val NAME = Regex("[0-9a-f]{40}\\.webp")
    }
}
