package dev.absolutelr.optimizer.phone

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import dev.absolutelr.adaptive.Binned
import dev.absolutelr.adaptive.Litter
import dev.absolutelr.adaptive.Paper
import dev.absolutelr.adaptive.Scrap
import java.io.File

/** Something that stayed behind, and what is known of it. */
@Immutable class Left(val scrap: Scrap, val note: String?)

/**
 * The storage that the apps share, through the index that Android keeps of it: names, sizes and dates. Nothing is opened, except an installer to know what it
 * installs. What goes away goes to the bin of Android, which empties by itself after thirty days.
 */
class Papers(context: Context, private val apps: Apps) {
    private val app = context.applicationContext
    private val r = app.contentResolver
    private val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    @Suppress("DEPRECATION") // it is the path that the index uses
    private val root: String = Environment.getExternalStorageDirectory().path
    val allowed: Boolean get() = Environment.isExternalStorageManager()

    /** Null: the person has not given the permission, or the index does not answer. */
    fun look(now: Long = System.currentTimeMillis()): List<Scrap>? {
        if (!allowed) return null
        apps.ready()
        // the folders of the apps that are here may hold thousands of files: only the ones of the others are asked for
        val gone = File(root, "Android/media").list().orEmpty().filter { !apps.all.containsKey(it) }
        val like = Litter.INSTALLERS.map { "%.$it" } + Litter.DUMPS.map { "%.$it" } + Litter.LANDING.flatMap { d -> Litter.HALVES.map { "$root/$d/%.$it" } } + "$root/MIUI/debug_log/%" + "%/bugreport%" + gone.map { "$root/Android/media/$it/%" }
        val found = like.chunked(200).flatMap { l -> ask(l.joinToString(" OR ") { "$DATA LIKE ?" }, l.toTypedArray(), MediaStore.MATCH_EXCLUDE) ?: return null }.map { it.first }
        // the index has the folders too, and may still have what is not there any more: a folder in the bin would take its files with it
        return Litter.sort(found.filter { File(it.path).isFile }, root, { apps.all.containsKey(it) }, now)
    }

    /** What an installer installs, against what there is. Some tens of ms for each one. */
    fun note(s: Scrap): String? {
        if (s.kind != Litter.INSTALLER) return null
        if (!s.name.endsWith(".apk", true)) return "Paquete de varios instaladores"
        val i = try { app.packageManager.getPackageArchiveInfo(s.papers.first().path, 0) } catch (_: Exception) { null }
        val have = i?.let { x -> try { app.packageManager.getPackageInfo(x.packageName, 0).longVersionCode } catch (_: Exception) { null } }
        return Litter.worth(i?.packageName, i?.longVersionCode ?: 0, have)
    }

    /** To the bin. Gives back the ones that are there afterwards, looked at again. */
    fun away(l: List<Paper>, now: Long = System.currentTimeMillis()): List<Binned> {
        // some time may have gone by since it was found: it has to be still the same file
        val same = rows(l.map { it.id }).associateBy { it.first.id }
        val go = l.filter { same[it.id]?.first?.path == it.path }
        go.forEach { turn(it.id, 1) }
        return bin(go.map { Binned(it.id, it.name, it.size, now) })
    }

    /** Which of the ones that LR sent are still in the bin. The number of a file may be given to another one: the name has to be the same too. */
    fun bin(l: List<Binned>): List<Binned> { if (!allowed || l.isEmpty()) return emptyList(); val there = rows(l.map { it.id }).filter { it.second }.associate { it.first.id to it.first.name }; return l.filter { there[it.id]?.endsWith(it.name) == true } }

    /** Back to where it was. Gives back the ones that came out. */
    fun back(l: List<Binned>): List<Binned> { val mine = bin(l); mine.forEach { turn(it.id, 0) }; val still = bin(mine).map { it.id }.toSet(); return mine.filter { it.id !in still } }

    /** For good. Only what is in the bin and was sent there by LR. */
    fun drop(l: List<Binned>): List<Binned> {
        val mine = bin(l); mine.forEach { b -> try { r.delete(ContentUris.withAppendedId(files, b.id), all()) } catch (_: Exception) { } }
        val still = bin(mine).map { it.id }.toSet(); hollow(); return mine.filter { it.id !in still }
    }

    /** The folders of apps that are gone, once they are empty. A folder with something inside cannot be deleted like this. */
    private fun hollow() { File(root, "Android/media").listFiles().orEmpty().filter { it.isDirectory && !apps.all.containsKey(it.name) }.forEach { d -> d.walkBottomUp().filter { it.isDirectory }.forEach { it.delete() } } }

    private fun turn(id: Long, on: Int) { try { r.update(ContentUris.withAppendedId(files, id), ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, on) }, all()) } catch (_: Exception) { } }
    private fun all() = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }
    private fun rows(ids: List<Long>): List<Pair<Paper, Boolean>> = ids.chunked(200).flatMap { l -> ask("${MediaStore.MediaColumns._ID} IN (${l.joinToString()})", null, MediaStore.MATCH_INCLUDE).orEmpty() }

    /** Each file, and whether it is in the bin. */
    private fun ask(where: String, args: Array<String>?, trashed: Int): List<Pair<Paper, Boolean>>? = try {
        r.query(files, arrayOf(MediaStore.MediaColumns._ID, DATA, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.IS_TRASHED), Bundle().apply {
            putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, where); putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args); putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, trashed)
        }, null)?.use { c -> val out = ArrayList<Pair<Paper, Boolean>>(); while (c.moveToNext()) out += Paper(c.getLong(0), c.getString(1) ?: continue, c.getLong(2), c.getLong(3) * 1000) to (c.getInt(4) == 1); out }
    } catch (_: Exception) { null }

    private companion object { @Suppress("DEPRECATION") const val DATA = MediaStore.MediaColumns.DATA }
}
