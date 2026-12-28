package dev.absolutelr.gaming.overlay

import dev.absolutelr.gaming.App
import dev.absolutelr.gaming.capture.CaptureActivity
import dev.absolutelr.gaming.capture.CaptureService
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.profile.Need
import dev.absolutelr.gaming.profile.Profile
import dev.absolutelr.gaming.profile.Sweep
import dev.absolutelr.gaming.session.Live
import dev.absolutelr.gaming.session.SessionService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Correction of colours for the whole screen: Android's own accessibility filter. */
enum class ColorHelp(val label: String, val code: Int) { NONE("Sin filtro", -1), PROTAN("Protanopía", 11), DEUTAN("Deuteranopía", 12), TRITAN("Tritanopía", 13) }

/** What the panel can do, and how each thing is right now. */
class Tools(private val overlays: Overlays, private val app: App) : Deck {
    override val live = MutableStateFlow<Live?>(null)
    override val have = MutableStateFlow<Set<Need>>(emptySet())
    override val quiet = MutableStateFlow(false)
    override val landscape = MutableStateFlow(false)
    override val edges = MutableStateFlow(false)
    override val hud = MutableStateFlow(true)
    override val dot = MutableStateFlow(false)
    override val timer = MutableStateFlow(0)
    override val color = MutableStateFlow(ColorHelp.NONE)
    override val brightness = MutableStateFlow<Float?>(null)
    override val message = MutableStateFlow<String?>(null)
    override val busy = MutableStateFlow(false)
    override val closing = MutableStateFlow(false)
    override val recording = CaptureService.recording
    override val profiles get() = app.store.profiles

    fun refresh(l: Live) {
        live.value = l
        have.value = app.access.have()
        quiet.value = app.engine.isQuiet
        landscape.value = overlays.anchor.landscape
        brightness.value = overlays.anchor.brightness
        closing.value = false
        asked = null
        message.value = null
    }

    private fun say(text: String) { message.value = text }

    override fun toggleQuiet() { val on = !quiet.value; if (app.engine.setQuiet(on)) quiet.value = on else say("Falta el acceso a No molestar. Se da en LR Gaming, en Settings.") }

    override fun setBrightness(v: Float?) { brightness.value = v; overlays.anchor.brightness = v?.coerceIn(0.01f, 1f) }

    override fun toggleLandscape() { landscape.value = !landscape.value; overlays.anchor.landscape = landscape.value }

    override fun toggleEdges() { edges.value = !edges.value; live.value?.let(overlays::update) }

    override fun toggleHud() = overlays.setHud(!hud.value)

    override fun toggleDot() = overlays.showDot(!dot.value)

    override fun lock() = overlays.lock()

    override fun nextTimer() { val steps = listOf(0, 30, 45, 60, 90, 120); timer.value = steps[(steps.indexOf(timer.value) + 1) % steps.size]; overlays.setTimer(timer.value) }

    override fun nextColor() {
        if (Need.LINK !in have.value) { say("Necesita Shizuku."); return }
        val next = ColorHelp.entries[(color.value.ordinal + 1) % ColorHelp.entries.size]
        app.scope.launch { if (app.engine.color(next.code)) color.value = next else say("HyperOS no permitió cambiarlo. Activá «Depuración USB (ajustes de seguridad)» en las opciones de desarrollador.") }
    }

    override fun closeCached() {
        if (Need.LINK !in have.value) { say("Necesita Shizuku."); return }
        if (busy.value) return
        busy.value = true
        app.scope.launch { try { if (Link.ready()) say(withContext(Dispatchers.IO) { val l = live.value; app.keeper.clear(Sweep.ALL, l?.pkg, l?.let { app.store.game(it.pkg).keep }.orEmpty())?.let(app.engine::told) } ?: "No se pudo leer qué hay abierto") } finally { busy.value = false } }
    }

    /** With the link, Android's own capture, at once. Without it, Android asks for permission every time. */
    override fun shot() {
        overlays.closePanel()
        app.scope.launch {
            delay(260) // so that the panel is not in the picture
            val done = Need.LINK in have.value && Link.ready(800) && withContext(Dispatchers.IO) { Link.run("input", "keyevent", "120").ok }
            if (!done) withContext(Dispatchers.Main) { CaptureActivity.open(app, record = false) }
        }
    }

    override fun record() {
        if (recording.value != null) { CaptureService.stop(app); return }
        overlays.closePanel()
        CaptureActivity.open(app, record = true)
    }

    private var asked: String? = null
    override fun use(p: Profile) {
        val l = live.value ?: return
        if (busy.value || p.id == l.profile.id) return
        // the same warning as in the app, in the words that fit here
        if (p.experimental && asked != p.id) { asked = p.id; say("${p.name} es experimental: gasta mucho más y calienta más. Tocalo otra vez para usarlo."); return }
        asked = null
        busy.value = true
        if (l.turn > 0) { say("Es una pasada de la comparativa: el modo no se cambia"); busy.value = false; return }
        app.store.game(l.pkg) { it.copy(profile = p.id) }
        SessionService.retune(p, null)
        app.scope.launch {
            try {
                delay(1200) // the engine writes down what it learned with the other profile, and starts again with this one as its ceiling
                val out = app.engine.swap(l, app.store.full(l.pkg, p), app.access.have(), overlays.anchor, app.store.game(l.pkg).keep) ?: return@launch
                app.store.answered(out)
                SessionService.retune(p, out)
                live.value = SessionService.live.value
                refreshAfter()
            } finally { busy.value = false }
        }
    }

    private fun refreshAfter() { quiet.value = app.engine.isQuiet; landscape.value = overlays.anchor.landscape; brightness.value = overlays.anchor.brightness }

    override fun aiSwitch() = SessionService.manual(app)
    override fun aiAccept() = SessionService.accept(app)

    override fun end() { overlays.closePanel(); SessionService.stop(app) }
}
