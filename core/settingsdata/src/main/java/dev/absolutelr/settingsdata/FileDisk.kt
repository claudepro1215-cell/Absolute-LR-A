package dev.absolutelr.settingsdata

import java.io.File
import java.io.FileOutputStream

/** A file that is never left half written: the new one is finished beside it and takes its place. */
class FileDisk(private val file: File) : Disk {
    override fun read(): String? = try { file.readText() } catch (_: Exception) { null }

    override fun write(text: String) {
        val beside = File(file.path + ".new")
        try {
            FileOutputStream(beside).use { it.write(text.toByteArray()); it.fd.sync() }
            if (!beside.renameTo(file)) { file.delete(); beside.renameTo(file) }
        } catch (_: Exception) { beside.delete() } // with no room left, what was there stays
    }
}
