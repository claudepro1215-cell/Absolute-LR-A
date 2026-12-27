package dev.absolutelr.optimizer

import android.app.Application
import android.content.Context
import android.os.Build
import android.view.Window
import dev.absolutelr.adaptive.Note
import dev.absolutelr.capabilities.Handset
import dev.absolutelr.capabilities.PhoneGrants
import dev.absolutelr.capabilities.Proofs
import dev.absolutelr.design.space.HoleArt
import dev.absolutelr.engine.Engine
import dev.absolutelr.engine.phone.AppItems
import dev.absolutelr.engine.phone.Catalogue
import dev.absolutelr.engine.phone.Doorman
import dev.absolutelr.engine.phone.Watcher
import dev.absolutelr.link.Link
import dev.absolutelr.optimizer.phone.Frames
import dev.absolutelr.optimizer.phone.PhoneHands
import dev.absolutelr.optimizer.work.Keep
import dev.absolutelr.optimizer.work.Machine
import dev.absolutelr.settingsdata.FileDisk
import dev.absolutelr.settingsdata.Journal
import dev.absolutelr.settingsdata.Origins
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

/** Puts the pieces together. Each one is made when it is needed: the process also begins to write down one record and go, and then nearly nothing is. */
class App : Application() {
    /** Something that fails behind does not take the app with it: it is written down, and the diagnosis tells it. */
    val calm = CoroutineExceptionHandler { _, e -> try { machine.keep.note(Note.Kind.FAULT, "Falló algo de fondo: ${e.javaClass.simpleName} ${e.message.orEmpty()} · ${e.stackTrace.firstOrNull { "absolutelr" in it.className } ?: e.stackTrace.firstOrNull() ?: ""}") } catch (_: Throwable) { } }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + calm)
    val grants by lazy { PhoneGrants(this) { Link.usable } }
    val doorman by lazy { Doorman(this) }
    private val hands by lazy { PhoneHands(this) { grants.secure } }
    val catalogue by lazy { Catalogue(this, hands) }
    private val each by lazy { AppItems(this, hands) { machine.apps.vital(it) } }
    val machine: Machine by lazy { Machine(this) }
    val frames = Frames()

    val engine: Engine by lazy {
        val seen by lazy { getSharedPreferences("phone", MODE_PRIVATE) }
        Engine(
            items = catalogue.items, grants = grants,
            proofs = Proofs(Build.FINGERPRINT, { seen.getString("proofs", null) }, { seen.edit().putString("proofs", it).apply() }),
            journal = Journal(FileDisk(File(filesDir, "historial")), limit = 400),
            scope = scope, work = Dispatchers.IO.limitedParallelism(4), find = doorman::find,
            origins = Origins(FileDisk(File(filesDir, "origen"))), dynamic = each::of, onHand = { machine.byHand(it) },
        )
    }
    val watcher by lazy { Watcher(this, engine) }

    private val _handset = MutableStateFlow(Handset.quick())
    val handset: StateFlow<Handset> = _handset
    private val _art = MutableStateFlow<HoleArt?>(null)
    /** Null for the first moments, while it is worked out, and on a phone that cannot draw it. */
    val art: StateFlow<HoleArt?> = _art
    private var shown = false

    override fun onCreate() {
        super.onCreate()
        // if it does close, the next time it can say where: Android only keeps that it closed
        val last = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e -> try { File(filesDir, FALL).writeText("${System.currentTimeMillis()}\n${e.stackTraceToString().lineSequence().take(24).joinToString("\n").take(3_000)}") } catch (_: Throwable) { }; last?.uncaughtException(t, e) }
        Keep.settle(this)
        Link.init(this, BuildConfig.VERSION_CODE, BuildConfig.DEBUG)
    }

    /**
     * How many screens of LR are in sight. Whoever leaves and comes back at once has two for a moment: Android starts the new one and only then stops the old one,
     * which must not turn off what the new one has just turned on.
     */
    private var screens = 0
    fun enter(w: Window) { screens++; watcher.start(); machine.seen(true); frames.start(w) }
    fun leave(w: Window) { screens--; frames.stop(w); if (screens > 0) return; watcher.stop(); machine.seen(false) }

    /** Only when there is somebody to look at it. */
    fun show() {
        if (shown) return; shown = true
        scope.launch(Dispatchers.Default) { _art.value = HoleArt.make() }
        scope.launch(Dispatchers.IO) { _handset.value = Handset.full() }
    }

    companion object { const val FALL = "cierre"; fun get(c: Context) = c.applicationContext as App }
}
