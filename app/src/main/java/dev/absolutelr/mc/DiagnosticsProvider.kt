package dev.absolutelr.mc

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Hands over one file, the diagnostics ZIP, to the app the player chooses to share it with. */
class DiagnosticsProvider : ContentProvider() {
    override fun onCreate() = true
    private fun file() = File(context!!.cacheDir, NAME)
    override fun getType(uri: Uri) = "application/zip"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        require(mode == "r" && uri.lastPathSegment == NAME)
        return ParcelFileDescriptor.open(file(), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any>(NAME, file().length())) }

    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        private const val NAME = "absolute-lr-diagnostico.zip"

        /** Measurements, logs and crash reports of a session. The account is not in any of them. */
        fun share(context: Context, sessionId: String): Intent {
            val app = App.get(context)
            val dir = app.sessions.dir(sessionId)
            val report = dev.absolutelr.mc.core.SessionReport.build(dir)
            ZipOutputStream(File(context.cacheDir, NAME).outputStream().buffered()).use { zip ->
                fun put(f: File, name: String) { if (f.isFile) { zip.putNextEntry(ZipEntry(name)); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry() } }
                dir.listFiles().orEmpty().forEach { put(it, it.name) }
                report?.let { r ->
                    val game = app.instances.gameDir(r.meta.instance.id)
                    put(File(game, "logs/latest.log"), "minecraft-latest.log")
                    put(File(game, "config/iris.properties"), "iris.properties")
                    File(game, "crash-reports").listFiles().orEmpty().filter { it.lastModified() >= r.meta.startedAt }.forEach { put(it, "crash-reports/${it.name}") }
                }
            }
            val uri = Uri.parse("content://${context.packageName}.diagnostics/$NAME")
            return Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .apply { clipData = android.content.ClipData.newRawUri(null, uri) },
                "Compartir diagnóstico",
            )
        }
    }
}
