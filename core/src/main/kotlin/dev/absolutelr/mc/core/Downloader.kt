package dev.absolutelr.mc.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** A file to have on disk. [sha1] is null only when the server publishes none; then [size] is all there is to check. */
data class Artifact(val url: String, val file: File, val sha1: String?, val size: Long? = null)

data class Progress(val filesDone: Int, val filesTotal: Int, val bytesDone: Long, val bytesTotal: Long, val current: String)

/** Joins a path that came from the network to [root] and refuses to leave it. */
fun safeChild(root: File, relative: String): File {
    val base = root.toPath().toAbsolutePath().normalize()
    val target = base.resolve(relative.replace('\\', '/')).normalize()
    if (relative.isBlank() || !target.startsWith(base) || target == base) throw IOException("Ruta insegura: $relative")
    return target.toFile()
}

fun sha1(file: File): String {
    val digest = MessageDigest.getInstance("SHA-1")
    file.inputStream().use { input ->
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

class Downloader(private val http: Http, private val parallel: Int = 8, private val attempts: Int = 3) {

    enum class Check {
        /** Size only: what a normal launch does. A half-written file cannot exist, because files appear by rename. */
        SIZE,

        /** Reads every byte: installing and "repair". */
        SHA1,
    }

    fun missing(all: Collection<Artifact>, check: Check): List<Artifact> = all.distinctBy { it.file }.filterNot { valid(it, check) }

    private fun valid(a: Artifact, check: Check): Boolean {
        if (!a.file.isFile) return false
        if (a.size != null && a.file.length() != a.size) return false
        return check == Check.SIZE || a.sha1 == null || sha1(a.file).equals(a.sha1, ignoreCase = true)
    }

    fun fetch(all: Collection<Artifact>, check: Check = Check.SIZE, cancelled: () -> Boolean = { false }, onProgress: (Progress) -> Unit = {}) {
        val todo = missing(all, check)
        if (todo.isEmpty()) return
        val total = todo.sumOf { it.size ?: 0L }
        val files = AtomicInteger()
        val bytes = AtomicLong()
        val stop = AtomicBoolean(false)
        val pool = Executors.newFixedThreadPool(minOf(parallel, todo.size)) { r -> Thread(r, "lr-download").apply { isDaemon = true } }
        try {
            // Biggest first: the client jar must not be left alone at the end with the other threads idle.
            val jobs = todo.sortedByDescending { it.size ?: 0L }.map { a ->
                pool.submit {
                    if (stop.get()) return@submit
                    if (cancelled()) { stop.set(true); throw IOException("Cancelado") }
                    try {
                        one(a) { n -> bytes.addAndGet(n); if (cancelled()) throw IOException("Cancelado") }
                    } catch (e: Exception) {
                        stop.set(true)
                        throw e
                    }
                    onProgress(Progress(files.incrementAndGet(), todo.size, bytes.get(), total, a.file.name))
                }
            }
            jobs.forEach { it.get() }
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        } finally {
            stop.set(true)
            pool.shutdownNow()
        }
    }

    private fun one(a: Artifact, onBytes: (Long) -> Unit) {
        val dir = a.file.absoluteFile.parentFile
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw IOException("No se pudo crear $dir")
        var last: Exception? = null
        repeat(attempts) { attempt ->
            if (attempt > 0) Thread.sleep(400L shl attempt)
            val part = File.createTempFile("lr-", ".part", dir)
            var counted = 0L
            try {
                val digest = MessageDigest.getInstance("SHA-1")
                http.get(a.url).use { input ->
                    part.outputStream().use { out ->
                        val buffer = ByteArray(1 shl 16)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            counted += n
                            onBytes(n.toLong())
                        }
                    }
                }
                if (a.size != null && counted != a.size) throw IOException("${a.file.name}: llegaron $counted bytes de ${a.size}")
                val got = digest.digest().joinToString("") { "%02x".format(it) }
                if (a.sha1 != null && !got.equals(a.sha1, ignoreCase = true)) throw IOException("${a.file.name}: la firma SHA-1 no coincide")
                Files.move(part.toPath(), a.file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                return
            } catch (e: HttpException) {
                last = e
                onBytes(-counted)
                if (e.code in 400..499 && e.code != 429) throw e // asking again will not make it appear
            } catch (e: IOException) {
                if (e.message == "Cancelado") throw e
                last = e
                onBytes(-counted)
            } finally {
                part.delete()
            }
        }
        throw IOException("No se pudo bajar ${a.url}: ${last?.message}", last)
    }
}
