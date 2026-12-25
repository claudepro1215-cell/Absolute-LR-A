package dev.absolutelr.mc.ui

import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.absolutelr.mc.App
import dev.absolutelr.mc.DiagnosticsProvider
import dev.absolutelr.mc.design.Glyphs
import dev.absolutelr.mc.game.GameActivity
import kotlinx.coroutines.delay

/** Every screen, and which of the five sections it belongs to. */
enum class Route(val section: Route? = null) {
    HOME, LIBRARY, CONTROLS, MEASURE, SETTINGS,
    NEW(LIBRARY), INSTANCE(HOME), MODS(HOME), SHADERS(HOME), DIAGNOSTICS(SETTINGS);

    val top get() = section ?: this
}

/** Where the player is and where Back goes: the screen before, and in the end the first one. */
class Nav(private val get: () -> List<String>, private val set: (List<String>) -> Unit) {
    val now get() = Route.valueOf(get().last())
    val canGoBack get() = get().size > 1
    fun go(r: Route) { if (r != now) set(get() + r.name) }

    /** A section starts over: Back from it leads to the first screen. */
    fun section(r: Route) = set(if (r == Route.HOME) listOf(r.name) else listOf(Route.HOME.name, r.name))
    fun back() { if (canGoBack) set(get().dropLast(1)) }
}

class MainActivity : ComponentActivity() {
    private val launcher by lazy { Launcher.get(this) }
    private var leavingToPlay = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.Transparent.toArgb()), SystemBarStyle.dark(Color.Transparent.toArgb()))
        setContent { Root(launcher, ::play) }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent) }

    override fun onResume() {
        super.onResume()
        leavingToPlay = false
        launcher.sessionEnded(intent.getStringExtra(ENDED_SESSION))
        launcher.refresh()
    }

    private fun play() = launcher.play { instance, session ->
        leavingToPlay = true
        startActivity(GameActivity.intent(this, instance.id, session))
        @Suppress("DEPRECATION") overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    /** The interface is not on screen while playing: its memory is worth more to the game. Android rebuilds it on return. */
    override fun onStop() {
        super.onStop()
        if (leavingToPlay && App.get(this).settings.load().closeWhilePlaying) window.decorView.postDelayed({ if (leavingToPlay) Process.killProcess(Process.myPid()) }, 800)
    }

    companion object { const val ENDED_SESSION = "ended" }
}

@Composable
private fun Root(launcher: Launcher, play: () -> Unit) {
    val s by launcher.state.collectAsState()
    var stack by rememberSaveable { mutableStateOf(listOf(Route.HOME.name)) }
    val nav = remember { Nav({ stack }, { stack = it }) }
    val activity = LocalContext.current as ComponentActivity
    LaunchedEffect(s.work != null) {
        // Downloads stop if the phone sleeps.
        if (s.work != null) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    BackHandler(nav.canGoBack, nav::back)
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink.black)) {
        val wide = maxWidth > maxHeight && maxWidth > 600.dp
        val content = @Composable { modifier: Modifier ->
            AnimatedContent(nav.now, modifier, transitionSpec = { fadeIn(tween(Motion.SCREEN)) togetherWith fadeOut(tween(60)) }, label = "screen") { now ->
                when (now) {
                    Route.HOME -> HomeScreen(s, launcher, nav, wide, play)
                    Route.LIBRARY -> LibraryScreen(s, launcher, nav)
                    Route.NEW -> NewScreen(s, launcher, nav)
                    Route.INSTANCE -> InstanceScreen(s, launcher, nav)
                    Route.MODS -> ModsScreen(s, launcher, nav)
                    Route.SHADERS -> ShadersScreen(s, launcher, nav)
                    Route.CONTROLS -> ControlsScreen(s, launcher)
                    Route.MEASURE -> MeasureScreen(s, launcher)
                    Route.SETTINGS -> SettingsScreen(s, launcher, nav)
                    Route.DIAGNOSTICS -> DiagnosticsScreen(launcher, nav)
                }
            }
        }
        if (wide) Row(Modifier.fillMaxSize().safeDrawingPadding()) { Bar(nav, true); content(Modifier.weight(1f).fillMaxHeight()) }
        else Column(Modifier.fillMaxSize().safeDrawingPadding()) { content(Modifier.weight(1f).fillMaxWidth()); Bar(nav, false) }
        Messages(s, launcher, nav, Modifier.align(Alignment.BottomCenter))
    }
}

/** The five sections: within reach of the thumb when the phone is upright, at the side when it is not. */
@Composable
private fun Bar(nav: Nav, side: Boolean) {
    val items = listOf(Route.HOME to ("Jugar" to Glyphs.PLAY), Route.LIBRARY to ("Biblioteca" to Glyphs.LIBRARY), Route.CONTROLS to ("Controles" to Glyphs.CONTROLS), Route.MEASURE to ("Rendimiento" to Glyphs.MEASURE), Route.SETTINGS to ("Ajustes" to Glyphs.SETTINGS))
    @Composable fun Item(r: Route, label: String, glyph: String, modifier: Modifier) {
        val on = nav.now.top == r
        Column(
            modifier.press { nav.section(r) }.semantics { selected = on; role = Role.Tab }.drawBehind {
                if (on) if (side) drawRect(Ink.accent, Offset(0f, size.height * 0.24f), Size(3.dp.toPx(), size.height * 0.52f)) else drawRect(Ink.accent, Offset(size.width * 0.3f, 0f), Size(size.width * 0.4f, 3.dp.toPx()))
            },
            Arrangement.spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            Icon(glyph, 22.dp, if (on) Ink.text else Ink.faint)
            Txt(label, Type.tab, if (on) Ink.text else Ink.faint, lines = 1)
        }
    }
    if (side) Column(Modifier.fillMaxHeight().width(92.dp).background(Ink.plate).verticalScroll(rememberScrollState())) { for ((r, i) in items) Item(r, i.first, i.second, Modifier.fillMaxWidth().height(70.dp)) }
    else Row(Modifier.fillMaxWidth().background(Ink.plate).height(66.dp)) { for ((r, i) in items) Item(r, i.first, i.second, Modifier.weight(1f).fillMaxHeight()) }
}

/** What went wrong, why, and what to do about it. Errors and results come up from the bottom, over whatever is on screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Messages(s: State, launcher: Launcher, nav: Nav, modifier: Modifier) {
    // Good news does not stop anybody: it shows for a while over the bar and leaves by itself.
    val notice = s.notice
    LaunchedEffect(notice) { if (notice != null) { delay(6000); launcher.dismissNotice(notice) } }
    AnimatedVisibility(notice != null && s.error == null && s.ending == null, modifier, fadeIn(tween(Motion.QUICK)), fadeOut(tween(Motion.QUICK))) {
        Row(
            Modifier.safeDrawingPadding().padding(start = 14.dp, end = 14.dp, bottom = 80.dp).widthIn(max = 600.dp).fillMaxWidth().press(label = "Cerrar") { launcher.dismiss() }.clip(RoundedCornerShape(12.dp)).background(Ink.raised).padding(16.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) { Icon(Glyphs.CHECK, 20.dp, Ink.ok); Txt(notice.orEmpty(), Type.small, modifier = Modifier.weight(1f), lines = 6) }
    }
    AnimatedVisibility(s.error != null || s.ending != null, modifier, fadeIn(tween(Motion.QUICK)), fadeOut(tween(Motion.QUICK))) {
        val context = LocalContext.current
        val ending = s.ending
        Box(Modifier.fillMaxSize().background(Ink.black.copy(alpha = 0.72f)).clickable(remember { MutableInteractionSource() }, null, onClick = launcher::dismiss), Alignment.BottomCenter) {
            Column(
                Modifier.safeDrawingPadding().padding(14.dp).widthIn(max = 600.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ink.raised).clickable(remember { MutableInteractionSource() }, null) {}.verticalScroll(rememberScrollState()).padding(20.dp),
                Arrangement.spacedBy(10.dp),
            ) {
                if (ending != null) {
                    val first = ending.diagnoses.firstOrNull()
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Glyphs.WARN, 26.dp, Ink.error)
                        Txt(first?.title ?: "El juego se cerró con el código ${ending.session.meta.exitCode ?: "desconocido"}", Type.title, modifier = Modifier.weight(1f))
                    }
                    Txt(first?.advice?.ifEmpty { null } ?: "El registro no muestra una causa conocida. Exportá el diagnóstico para revisarlo.", color = Ink.soft)
                    if (ending.shadersOff) Txt("Dejé el pack de shaders apagado para que puedas volver a entrar.", color = Ink.warn)
                    first?.evidence?.let { Plate { Txt(it, Type.small, Ink.soft, lines = 5) } }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Btn("Exportar", glyph = Glyphs.SHARE) { context.startActivity(DiagnosticsProvider.share(context, ending.session.meta.id)) }
                        Btn("Ver ajustes") { launcher.dismiss(); nav.section(Route.HOME); nav.go(Route.INSTANCE) }
                        Btn("Cerrar", onClick = launcher::dismiss)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Icon(Glyphs.WARN, 22.dp, Ink.error); Txt(s.error.orEmpty(), modifier = Modifier.weight(1f)) }
                    Btn("Entendido", onClick = launcher::dismiss)
                }
            }
        }
    }
}
