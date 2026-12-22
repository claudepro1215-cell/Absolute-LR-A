package dev.absolutelr.camera.process

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import dev.absolutelr.camera.ai.NeuralEngine
import dev.absolutelr.camera.live.LiveEncoder
import dev.absolutelr.camera.store.HistoryStore
import dev.absolutelr.camera.store.Look
import dev.absolutelr.camera.store.MediaWriter
import dev.absolutelr.media.MotionPhoto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

enum class JobPhase { WAITING, DEVELOPING, SAVING, DONE, FAILED }

/** What the UI shows of a photo being developed. */
data class JobView(
    val id: String,
    val title: String,
    val phase: JobPhase,
    /** Small rendering with the final colours, available well before the photo is finished. */
    val preview: Bitmap? = null,
    val ai: Boolean = false,
    val recovered: Boolean = false,
)

/** A finished photo. */
class JobResult(val id: String, val name: String, val uri: Uri, val stats: EngineStats?, val seconds: Float, val live: Boolean, val note: String?)

/**
 * Develops photos one after another, away from the camera: the shutter never waits for it.
 *
 *  - Every shot is copied to private storage as soon as it is taken. If the app dies, the next start develops it.
 *  - Shots waiting their turn can leave memory and come back from that copy, so a series does not fill the RAM.
 *  - Progress is the real fraction of finished work, read from memory shared with the engine.
 *  - With heat it slows down (fewer cores); it never lowers the quality of the photo.
 */
class DevelopQueue private constructor(private val context: Context) {
    private class Job(val spec: ShotSpec, @Volatile var handle: Long, val bytes: Long, val clip: Deferred<LiveEncoder.Clip?>?, val recovered: Boolean, @Volatile var phone: ByteArray? = null) {
        val shared: ByteBuffer = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder())
        @Volatile var saved = false
        @Volatile var attempts = 0
        /** Being developed: its frames must stay in memory. Guarded by the job itself, like [handle]. */
        var busy = false
    }

    private val develop = Executors.newSingleThreadExecutor { r -> Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT); r.run() }, "lr-develop") }.asCoroutineDispatcher()
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "lr-vault") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob())
    private val todo = Channel<Job>(Channel.UNLIMITED)
    private val waiting = ArrayDeque<Job>()
    @Volatile private var current: Job? = null
    private val vault = File(context.filesDir, "vault").apply { mkdirs() }
    private val writer = MediaWriter(context)
    val history = HistoryStore(context)
    private val memory = context.getSystemService(ActivityManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)

    private val _jobs = MutableStateFlow<List<JobView>>(emptyList())
    val jobs: StateFlow<List<JobView>> = _jobs.asStateFlow()
    private val _results = MutableSharedFlow<JobResult>(extraBufferCapacity = 16)
    val results: SharedFlow<JobResult> = _results.asSharedFlow()
    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    /** The viewfinder is on screen: leave it some cores. */
    @Volatile var viewfinderActive = false
        set(v) { field = v; if (current != null) FusionNative.setThreads(threads()) }
    /** A video is being recorded: photos wait their turn with two cores, so that no frame is lost and the phone stays cool. */
    @Volatile var recording = false
        set(v) { if (field == v) return; field = v; if (current != null) FusionNative.setThreads(threads()) }
    /** Also keep the "before" of each photo, for the comparison in the gallery. */
    @Volatile var wantBefore = true
    /** Also leave a piece of the RAW burst in Downloads, to study the photo on a computer. */
    @Volatile var wantSample = false
    val pending: Int get() = synchronized(waiting) { waiting.size } + (if (current != null) 1 else 0)
    /** Shots whose frames are still being exposed. */
    private val expected = AtomicInteger()
    /** Something is going on that has to survive leaving the app. */
    val busy: Boolean get() = expected.get() > 0 || pending > 0

    init {
        scope.launch(develop) { for (job in todo) run(job) }
    }

    /** Fraction (0..1) of the photo being developed right now, or null if there is none. Cheap: call it on every frame. */
    fun progress(): Float? = current?.shared?.getFloat(0)?.coerceIn(0f, 1f)

    // ------------------------------------------------------------------ memory

    /** How many frames of [frameBytes] a new shot can hold right now without endangering the app. */
    fun frameBudget(frameBytes: Long, wanted: Int): Int {
        val info = ActivityManager.MemoryInfo().also { memory.getMemoryInfo(it) }
        val room = info.availMem - info.threshold - WORKING_SET
        val native = frameBytes  // frames are unpacked to 16 bits in memory
        val free = (room / native).toInt()
        if (free < wanted) scope.launch(io) { spill() }
        return free.coerceIn(3, wanted.coerceAtLeast(3))
    }

    /** Frees the RAM of shots that are waiting and already have their copy on disk. */
    private fun spill() {
        val drop = synchronized(waiting) { waiting.filter { it.saved && it.handle != 0L } }
        for (j in drop) synchronized(j) { if (j.handle != 0L && !j.busy) { FusionNative.destroy(j.handle); j.handle = 0L } }
    }

    val canAccept: Boolean get() = pending < if (vault.usableSpace > MIN_DISK) 12 else 3

    /** A photo begins. The service that keeps the app alive can only start while the app is on screen: it cannot wait for the frames. */
    fun expect() { expected.incrementAndGet(); DevelopService.start(context) }
    /** Its frames arrived (and were submitted) or it failed. */
    fun arrived() { if (expected.decrementAndGet() <= 0 && pending == 0) DevelopService.stop(context) }

    // ------------------------------------------------------------------ in

    /** Takes ownership of [handle]. Returns at once. */
    fun submit(spec: ShotSpec, handle: Long, clip: Deferred<LiveEncoder.Clip?>?, keepCopy: Boolean, phone: ByteArray? = null) {
        val job = Job(spec, handle, FusionNative.bytes(handle), clip, false, phone)
        enqueue(job)
        if (keepCopy && vault.usableSpace > MIN_DISK) {
            scope.launch(io) { store(job) }
            if (clip != null) scope.launch { runCatching { clip.await() }.getOrNull()?.let { c -> scope.launch(io) { keepMovie(spec.id, c) } } }
        }
    }

    private fun enqueue(job: Job) {
        synchronized(waiting) { waiting.addLast(job) }
        _jobs.update { it + JobView(job.spec.id, job.spec.title, JobPhase.WAITING, ai = job.spec.ai, recovered = job.recovered) }
        todo.trySend(job)
        if (expected.get() == 0) DevelopService.start(context)
    }

    private fun raw(id: String) = File(vault, "$id.raw")
    private fun meta(id: String) = File(vault, "$id.json")
    private fun phoneFile(id: String) = File(vault, "$id.phone")
    private fun movie(id: String) = File(vault, "$id.mp4")
    private fun movieTimes(id: String) = File(vault, "$id.us")
    private fun tries(id: String) = File(vault, "$id.try")

    private fun store(job: Job) {
        val id = job.spec.id
        // lock: frames are only freed while holding it, so never while they are being written
        synchronized(job) {
            if (job.handle == 0L || job.saved) return
            val tmp = File(vault, "$id.tmp")
            val ok = runCatching {
                ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE)
                    .use { FusionNative.save(job.handle, it.fd) }
            }.getOrDefault(false)
            job.phone?.let { b -> runCatching { phoneFile(id).writeBytes(b) }.onFailure { Log.w(TAG, "phone photo", it) } }
            if (ok && tmp.renameTo(raw(id))) { meta(id).writeText(job.spec.toJson()); job.saved = true } else tmp.delete()
        }
    }

    /** The movement of a Live photo waits in the vault too: a photo finished on the next start is still a Live photo. */
    private fun keepMovie(id: String, c: LiveEncoder.Clip) { runCatching { movie(id).writeBytes(c.mp4); movieTimes(id).writeText("${c.presentationUs} ${c.durationUs}") }.onFailure { Log.w(TAG, "movie", it) } }
    private fun keptMovie(id: String): LiveEncoder.Clip? = runCatching {
        val (at, long) = movieTimes(id).readText().split(' ').map { it.toLong() }
        LiveEncoder.Clip(movie(id).readBytes(), at, long)
    }.getOrNull()

    private fun forget(id: String) { for (f in listOf(raw(id), meta(id), phoneFile(id), movie(id), movieTimes(id), tries(id), File(vault, "$id.tmp"))) f.delete() }

    /** Photos that a crash or a reboot left half way. Returns how many were put back in the queue. */
    fun recover(): Int {
        val specs = vault.listFiles { f -> f.extension == "json" }.orEmpty().sortedBy { it.lastModified() }
        val known = _jobs.value.map { it.id }.toSet()
        var n = 0
        for (f in specs) {
            val s = runCatching { ShotSpec.fromJson(f.readText()) }.getOrNull()
            if (s == null || !raw(s.id).exists()) { forget(f.nameWithoutExtension); continue }
            if (s.id in known) continue
            // the app died between saving the photo and forgetting its copy
            if (writer.exists("${s.name}.jpg") || writer.exists(MotionPhoto.fileName(s.name))) { forget(s.id); continue }
            val job = Job(s, 0L, raw(s.id).length(), null, true)
            job.saved = true
            job.attempts = tries(s.id).takeIf { it.exists() }?.readText()?.toIntOrNull() ?: 0
            enqueue(job)
            n++
        }
        // leftovers without description
        vault.listFiles().orEmpty().filter { it.extension == "tmp" || (it.extension in setOf("raw", "mp4", "us", "try", "phone") && !meta(it.nameWithoutExtension).exists() && !File(vault, "${it.nameWithoutExtension}.dead").exists()) }.forEach { it.delete() }
        return n
    }

    /** Photos that failed three times and whose RAW is still here. */
    fun failed(): Int = vault.listFiles { f -> f.extension == "dead" }.orEmpty().size
    fun retryFailed(): Int {
        for (f in vault.listFiles { f -> f.extension == "dead" }.orEmpty()) { tries(f.nameWithoutExtension).delete(); f.renameTo(meta(f.nameWithoutExtension)) }
        return recover()
    }
    fun discardFailed() { for (f in vault.listFiles { f -> f.extension == "dead" }.orEmpty()) { forget(f.nameWithoutExtension); f.delete() } }
    val vaultBytes: Long get() = vault.listFiles().orEmpty().sumOf { it.length() }

    fun cancel(id: String) { current?.takeIf { it.spec.id == id }?.shared?.putInt(4, 1) }

    // ------------------------------------------------------------------ work

    private fun phase(id: String, p: JobPhase) = _jobs.update { l -> l.map { if (it.id == id) it.copy(phase = p) else it } }

    /** Cores for the engine: all of them, minus some while the viewfinder runs, fewer when the phone is hot. */
    private fun threads(): Int {
        val all = FusionNative.cores()
        val status = power.currentThermalStatus
        return when {
            status >= PowerManager.THERMAL_STATUS_CRITICAL || recording -> 2
            status >= PowerManager.THERMAL_STATUS_SEVERE -> 4
            viewfinderActive -> (all - 2).coerceAtLeast(2)
            else -> all
        }.coerceAtMost(all)
    }

    private suspend fun run(job: Job) {
        synchronized(waiting) { waiting.remove(job) }
        synchronized(job) { job.busy = true }
        current = job
        val id = job.spec.id
        phase(id, JobPhase.DEVELOPING)
        val t0 = SystemClock.elapsedRealtime()
        var done: Done? = null
        var why = "no se pudo revelar"
        try {
            for (attempt in job.attempts until MAX_TRIES) {
                if (job.saved) runCatching { tries(id).writeText("${attempt + 1}") }  // if the process dies here, the next start knows
                val r = attempt(job, attempt, t0)
                if (r.isSuccess) { done = r.getOrNull(); break }
                why = r.exceptionOrNull()?.message ?: why
                Log.w(TAG, "attempt $attempt of ${job.spec.name}: $why")
                if (job.handle == 0L && !job.saved) break
            }
        } catch (e: Throwable) {
            Log.e(TAG, "develop", e)
            why = e.message ?: e.javaClass.simpleName
        }
        if (done != null) {
            phase(id, JobPhase.DONE)
            _results.tryEmit(done.result)
            _jobs.update { l -> l.filterNot { it.id == id } }
            runCatching { done.after() }.onFailure { Log.w(TAG, "after", it) }  // the photo is already in the gallery: whatever happens here cannot hurt it
        }
        synchronized(job) { if (job.handle != 0L) { FusionNative.destroy(job.handle); job.handle = 0L } }
        current = null
        if (done == null) {
            phase(id, JobPhase.FAILED)
            // three failures: keep the RAW, but do not try again on every start
            if (job.saved && (tries(id).takeIf { it.exists() }?.readText()?.toIntOrNull() ?: 0) >= MAX_TRIES) meta(id).renameTo(File(vault, "$id.dead"))
            _errors.tryEmit("Una foto no se pudo revelar ($why)." + if (job.saved) " Su RAW quedó guardado (Diagnóstico)." else "")
        }
        _jobs.update { l -> l.filterNot { it.id == id } }
        if (!busy) DevelopService.stop(context)
        if (pending == 0) NeuralEngine.release()
    }

    /** A photo in the gallery, and what is left to do with its frames before letting them go. */
    private class Done(val result: JobResult, val after: () -> Unit)

    private suspend fun attempt(job: Job, attempt: Int, t0: Long): Result<Done> = runCatching {
        val spec = job.spec
        if (job.handle == 0L) {
            job.handle = ParcelFileDescriptor.open(raw(spec.id), ParcelFileDescriptor.MODE_READ_ONLY).use { FusionNative.load(it.fd) }
            if (job.handle == 0L) { job.saved = false; forget(spec.id); error("la copia del RAW está dañada") }
        }
        // a second chance uses less memory and no network: finishing the photo comes first
        if (attempt > 0) synchronized(job) { FusionNative.trim(job.handle, if (attempt == 1) 6 else 2) }
        // More pixels only if the burst proves that there is something to put in them, measured on this very photo
        val evidence = if (spec.better != null && attempt == 0 && spec.params.scale == 1) runCatching { FusionNative.superEvidence(job.handle, spec.sensor.pack(), spec.sensor.cfa) }.getOrDefault(0f) else 0f
        val better = spec.better?.takeIf { evidence >= EVIDENCE }
        val params = if (better == null) spec.params else spec.params.copy(scale = 2, cropW = spec.params.cropW * 2, cropH = spec.params.cropH * 2)
        val phone = if (attempt == 0 && spec.phone.isNotEmpty() && params.cropW.toLong() * params.cropH <= FUSED_PIXELS) phonePhoto(job) else null
        val useNet = spec.ai && attempt == 0 && params.scale == 1
        val net = if (useNet) NeuralEngine.acquire(context) else 0L
        val sample = if (wantSample && attempt == 0) runCatching { ShotSample.cut(job.handle, spec, context.cacheDir) }.onFailure { Log.w(TAG, "sample", it) }.getOrNull() else null
        val stats = FloatArray(EngineStats.SIZE)
        val out = File(context.cacheDir, "${spec.id}.jpg")
        job.shared.putFloat(0, 0f)
        job.shared.putInt(4, 0)
        try {
            val listener = PreviewListener { w, h, rgba ->
                val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(ByteBuffer.wrap(rgba)) }
                _jobs.update { l -> l.map { if (it.id == spec.id) it.copy(preview = b) else it } }
            }
            val flags = ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
            val r = ParcelFileDescriptor.open(out, flags).use { fd ->
                FusionNative.develop(
                    job.handle, spec.sensor.pack(), spec.sensor.cfa, spec.sensor.lsc, spec.sensor.lscW, spec.sensor.lscH,
                    params.copy(threads = threads()).pack(), spec.faces.takeIf { it.isNotEmpty() }, better?.exif ?: spec.exif, (better?.xmp ?: spec.xmp).ifEmpty { null },
                    fd.fd, job.shared, listener, net, stats, phone?.bitmap,
                )
            }
            phone?.bitmap?.recycle()
            if (r == -100) error("cancelada")
            if (r != 0) error("código $r")
            phase(spec.id, JobPhase.SAVING)
            val clip = if (!spec.live) null else job.clip?.let { withTimeoutOrNull(6000) { it.await() } } ?: keptMovie(spec.id)
            val name = if (clip != null) MotionPhoto.fileName(spec.name) else "${spec.name}.jpg"
            val uri = writer.image(name, "image/jpeg", spec.takenMs) { o ->
                if (clip != null) MotionPhoto.write(out.readBytes(), clip.mp4, o, clip.presentationUs) else out.inputStream().use { it.copyTo(o, 1 shl 18) }
            } ?: error("no se pudo guardar el archivo")
            // It is saved: from here on nothing can make it be developed again, which would leave it twice in the gallery
            scope.launch(io) { forget(spec.id) }
            val st = EngineStats(stats)
            val seconds = (SystemClock.elapsedRealtime() - t0) / 1000f
            val about = describe(spec, st, seconds, attempt, params.scale)
            if (spec.phone.isNotEmpty()) about.put("foto del teléfono", phoneStory(st, phone, params.cropW.toLong() * params.cropH > FUSED_PIXELS, attempt))
            if (spec.better != null) about.put("detalle más allá de un cuadro", if (attempt > 0) "no se midió" else "${round(evidence.coerceAtLeast(0f) * 100, 0)} % de coincidencia entre dos mitades de la ráfaga: " + if (better != null) "alcanza para ×2" else "no alcanza, se guarda a tamaño nativo")
            runCatching { history.put(name, about) }.onFailure { Log.w(TAG, "history", it) }
            val sampled = sample != null && runCatching { writer.download("${spec.name}_muestra.zip", "application/zip") { o -> sample.zip(o, about) } }.onFailure { Log.w(TAG, "sample", it) }.getOrNull() != null
            Done(
                JobResult(
                    spec.id, name, uri, st, seconds, clip != null,
                    if (spec.live && clip == null) "Se guardó sin movimiento: el clip no estuvo listo" else if (sampled) "Muestra RAW en Descargas › LR Camera"
                    else if (phone != null && !st.fused) "La foto del teléfono no coincidió con la ráfaga: quedó la de LR sola"
                    else if (spec.better != null && (st.ghostPct > 12f || st.soft > 0.3f * st.frames)) "Hubo movimiento: donde pasó se usaron menos cuadros" else null,
                ),
            ) { keepBefore(job, name) }
        } finally {
            out.delete()
            sample?.delete()
        }
    }

    /**
     * The same shot from its reference frame alone, without merging, denoising, sharpening or local tone: what the gallery
     * shows as "before". The photo is already saved at this point, and it is skipped if another one is waiting.
     */
    private fun keepBefore(job: Job, name: String) {
        if (!wantBefore || synchronized(waiting) { waiting.isNotEmpty() }) return
        runCatching {
            val dir = File(context.filesDir, "before").apply { mkdirs() }
            val out = File(dir, name)
            synchronized(job) { FusionNative.trim(job.handle, 1) }
            val k = job.spec.params.scale
            val p = job.spec.params.copy(scale = 1, cropW = job.spec.params.cropW / k, cropH = job.spec.params.cropH / k, denoise = 0f, sharpen = 0f, clarity = 0f, hdr = 0f, regions = false, look = Look.NATURAL, jpegQuality = 88, chroma444 = false, ultraHdr = false, threads = threads())
            val r = ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE).use {
                FusionNative.develop(job.handle, job.spec.sensor.pack(), job.spec.sensor.cfa, job.spec.sensor.lsc, job.spec.sensor.lscW, job.spec.sensor.lscH, p.pack(), null, null, null, it.fd, null, null, 0L, FloatArray(EngineStats.SIZE))
            }
            if (r != 0) out.delete()
            dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(BEFORE_KEPT).forEach { it.delete() }
        }.onFailure { Log.w(TAG, "before", it) }
    }

    /** The phone's photo, ready for the engine. Null leaves ours alone: it is never a reason to fail. */
    private suspend fun phonePhoto(job: Job): PhoneFrame.Frame? = runCatching {
        val s = job.spec
        val bytes = job.phone ?: if (s.phone == ShotSpec.IN_VAULT) phoneFile(s.id).takeIf { it.exists() }?.readBytes() else PhoneFrame.settled(context, Uri.parse(s.phone))
        job.phone = null
        bytes?.let { PhoneFrame.decode(it, s.params.cropW, s.params.cropH, s.params.mirror) }
    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; Log.w(TAG, "phone photo", it) }.getOrNull()

    private fun phoneStory(s: EngineStats, p: PhoneFrame.Frame?, bigger: Boolean, attempt: Int) = when {
        bigger -> "no se usó: a este tamaño no entran las dos en memoria"
        attempt > 0 -> "no se usó en el reintento"
        p == null -> "no se pudo leer"
        p.bitmap == null -> "no se usó: ${p.why}"
        !s.fused -> "no coincide con la ráfaga (parecido ${round(s.phoneMatch, 2)}): quedó LR sola"
        else -> "alineada (corrida ${round(s.phoneShift, 0)} px, parecido ${round(s.phoneMatch, 2)}); aportó ${round(s.phoneShare, 0)} % del detalle fino. Exposición y color, de LR"
    }

    private fun describe(spec: ShotSpec, s: EngineStats, seconds: Float, attempt: Int, scale: Int) = JSONObject().apply {
        put("modo", spec.title); put("estrategia", spec.strategy)
        put("cuadros", s.frames); put("cuadros por punto", round(s.mergeWeight)); put("descartado por movimiento %", round(s.ghostPct))
        put("ruido antes → después", "${round(s.noiseBefore)} → ${round(s.noiseAfter)}")
        put("ruido medido / declarado", "×${round(s.noiseCheck)}")
        if (s.defects > 0) put("píxeles defectuosos corregidos", s.defects)
        if (s.soft >= 0.3f) put("cuadros movidos o fuera de foco", "pesaron menos (${round(s.soft, 1)} de ${s.frames})")
        if (s.faceStops >= 0.05f) put("luz agregada en la cara", "+${round(s.faceStops, 1)} EV")
        if (kotlin.math.abs(s.blackFix) >= 0.05f) put("negro del sensor corregido", (if (s.blackFix > 0) "+" else "") + round(s.blackFix, 2))
        if (s.flickerPct > 0f) put("parpadeo de lámparas corregido %", round(s.flickerPct))
        put("exposición", "ganancia ×${round(s.aeGain * spec.params.exposureGain)}, luces recuperadas ${round(s.highlightStops)} pasos")
        put("brillo visor / foto", "${round(spec.params.previewKey, 3)} / ${round(s.finalKey, 3)}")
        put("escena", "cielo ${s.skyPct.toInt()} %, follaje ${s.foliagePct.toInt()} %, piel ${s.skinPct.toInt()} %")
        put("color", s.look.label)
        put("IA", if (s.neural) "LRNet (${NeuralEngine.report?.chosen ?: "local"}), ${s.msNeural} ms" else "No")
        put("tamaño", "${s.width} × ${s.height}" + if (scale == 2) " (superresolución multicuadro ×2)" else "")
        put("tiempos ms", "alinear ${s.msAlign}, fusionar ${s.msGuide}, analizar ${s.msAnalyse}, revelar ${s.msTiles}")
        put("segundos", round(seconds)); put("memoria MB", s.peakMb.toInt())
        if (attempt > 0) put("reintento", "Se reveló al intento ${attempt + 1} con menos memoria")
        for ((k, v) in spec.extra) put(k, v)
    }

    private fun round(v: Float, digits: Int = 1) = String.format(java.util.Locale.ROOT, "%.${digits}f", v)

    companion object {
        private const val TAG = "LrDevelop"
        private const val MAX_TRIES = 3
        /** Likeness of two halves of the burst beyond one frame's resolution from which ×2 was closer to the truth than enlarging (docs/lab). */
        private const val EVIDENCE = 0.08f
        /** What the engine needs besides the frames themselves. */
        private const val WORKING_SET = 320L shl 20
        /** Largest photo that is fused with the phone's: both have to be in memory at once. */
        const val FUSED_PIXELS = 16_500_000L
        private const val BEFORE_KEPT = 40
        private const val MIN_DISK = 1_500L shl 20

        @Volatile private var instance: DevelopQueue? = null
        /** One queue per process: it outlives the screen. */
        fun get(context: Context): DevelopQueue = instance ?: synchronized(this) { instance ?: DevelopQueue(context.applicationContext).also { instance = it } }
    }
}
