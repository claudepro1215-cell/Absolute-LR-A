package dev.absolutelr.optimizer.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.absolutelr.capabilities.Permit
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSheet
import dev.absolutelr.design.LrText
import dev.absolutelr.design.space.Space
import dev.absolutelr.design.space.SpaceIcons
import dev.absolutelr.design.space.touchable
import dev.absolutelr.engine.Control
import dev.absolutelr.engine.Setting
import dev.absolutelr.engine.Sound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Before sending the person to a screen of Android: what the permission is for, and what it does not give. */
@Composable
fun PermitSheet(permit: Permit?, onNotices: () -> Unit, onDone: () -> Unit) {
    val c = LocalContext.current; val desk = LocalDesk.current
    var last by remember { mutableStateOf(permit) }
    if (permit != null) last = permit
    LrSheet(permit != null, onDone, Modifier.testTag("permiso")) {
        val p = last ?: return@LrSheet
        // these two are not given in a screen of Android: the page says how
        val inside = p == Permit.DEEP || p == Permit.LINK
        LrText(if (inside) "Hace falta un acceso más" else "Hace falta un permiso", style = Lr.type.title)
        Spacer(Modifier.height(6.dp))
        LrText(if (inside) "Se llama «${p.title}». En la página que sigue está cómo se da, con computadora o sin ella." else "Se llama «${p.title}» y lo das vos en una pantalla de Android.", color = Space.Titanium)
        Spacer(Modifier.height(16.dp))
        LrText("Para qué sirve", style = Lr.type.label, color = Space.Sky)
        LrText(p.gives, color = Space.Ice)
        Spacer(Modifier.height(12.dp))
        LrText("Qué no hace", style = Lr.type.label, color = Space.Sky)
        LrText(p.never, color = Space.Ice)
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            WordButton("Ahora no", onClick = onDone)
            WordButton(if (inside) "Ver cómo" else "Ir al permiso", Modifier.testTag("permiso.ir"), strong = true) {
                onDone()
                if (inside) desk.go(Page.ADVANCED, null, null) else if (p == Permit.NOTIFY) onNotices() else for (i in desk.grants?.screens(p).orEmpty()) try { c.startActivity(i); break } catch (_: Exception) { }
            }
        }
    }
}

/** Before something that is noticed, or that takes something away. */
@Composable
fun SureSheet(what: Sure?, onDone: () -> Unit) {
    var last by remember { mutableStateOf(what) }
    if (what != null) last = what
    LrSheet(what != null, onDone, Modifier.testTag("seguro")) {
        val s = last ?: return@LrSheet
        LrText(s.title, style = Lr.type.title); Spacer(Modifier.height(8.dp)); LrText(s.text, color = Space.Titanium); Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) { WordButton("Cancelar", onClick = onDone); WordButton(s.yes, Modifier.testTag("seguro.si"), strong = true) { onDone(); s.go() } }
    }
}

/** What came of something long, calmly. */
@Composable
fun OutcomeSheet() {
    val desk = LocalDesk.current
    val now by desk.deck.outcome.collectAsStateWithLifecycle()
    var last by remember { mutableStateOf(now) }
    if (now != null) last = now
    val done = { desk.deck.outcome.value = null }
    LrSheet(now != null, done, Modifier.testTag("resultado")) {
        val o = last ?: return@LrSheet
        Row(verticalAlignment = Alignment.CenterVertically) { Pip(if (o.good) Space.Mint else Space.Amber); Spacer(Modifier.width(10.dp)); LrText(o.title, Modifier.testTag("resultado.titulo"), style = Lr.type.title) }
        Spacer(Modifier.height(8.dp)); LrText(o.text, Modifier.testTag("resultado.texto"), color = Space.Titanium)
        if (o.lines.isNotEmpty()) { Spacer(Modifier.height(12.dp)); LazyColumn(Modifier.heightIn(max = 340.dp)) { items(o.lines) { (name, value, good) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { LrText(name, Modifier.weight(1f), style = Lr.type.label); Spacer(Modifier.width(12.dp)); LrText(value, Modifier.weight(1f), style = Lr.type.label, color = if (good) Space.Titanium else Space.Amber, textAlign = TextAlign.End) }
        } } }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            if (o.group > 0) WordButton("Deshacer", Modifier.testTag("resultado.deshacer")) { done(); desk.asks.undo(o.group) }
            WordButton("Listo", Modifier.testTag("resultado.listo"), strong = true) { done() }
        }
    }
}

/** Something is going on, and how far it got. */
@Composable
fun BusyStrip() {
    val deck = LocalDesk.current.deck; val now by deck.busy.collectAsStateWithLifecycle(); val foot = LocalHorizon.current.foot
    var last by remember { mutableStateOf(now) }
    if (now != null) last = now
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(now != null, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
            val b = last ?: return@AnimatedVisibility
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = foot + 78.dp).fillMaxWidth().clip(LrShapes.large).background(Space.MarineHigh).padding(horizontal = 18.dp, vertical = 14.dp).testTag("ocupado").semantics { liveRegion = LiveRegionMode.Polite }) {
                LrText(b.title, style = Lr.type.label); LrText(if (b.total > 0) "${b.done + 1} de ${b.total}" + (if (b.step.isEmpty()) "" else " · ${b.step}") else b.step.ifEmpty { "Un momento" }, style = Lr.type.caption, color = Space.Titanium, maxLines = 1)
                if (b.total > 1) { Spacer(Modifier.height(8.dp)); Meter(b.done.toFloat() / b.total, thick = 4.dp) }
            }
        }
    }
}

/** The sounds of the phone. Touching one plays it; it is only changed when it is asked for, so listening does not fill the history. */
@Composable
fun ToneSheet(setting: Setting<String>?, onDone: () -> Unit) {
    val desk = LocalDesk.current
    val c = LocalContext.current
    var last by remember { mutableStateOf(setting) }
    if (setting != null) last = setting
    val player = remember { Player(c) }
    LaunchedEffect(setting) { if (setting == null) player.stop() }
    DisposableEffect(Unit) { onDispose { player.stop() } }

    LrSheet(setting != null, onDone, Modifier.testTag("tonos")) {
        val s = last ?: return@LrSheet
        val now = remember(s) { desk.engine.live(s).value.value.orEmpty() }
        var chosen by remember(s) { mutableStateOf(now) }
        var all by remember(s) { mutableStateOf<List<Sound>?>(null) }
        val list = rememberLazyListState()
        LaunchedEffect(s) {
            val found = withContext(Dispatchers.IO) { listOf(Sound("", "Ninguno")) + (s.control as Control.Tone).sounds() }
            all = found
            found.indexOfFirst { s.same(it.address, now) }.takeIf { it > 2 }?.let { list.scrollToItem(it - 2) }
        }
        LrText(s.title, style = Lr.type.title)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(360.dp)) {
            val found = all
            if (found == null) LrText("Buscando los sonidos del teléfono…", color = Space.Dim)
            else LazyColumn(state = list) {
                items(found, key = { it.address }) { t ->
                    val on = s.same(t.address, chosen)
                    Row(
                        Modifier.fillMaxWidth().clip(LrShapes.medium).touchable(role = Role.RadioButton) { chosen = t.address; player.play(t.address, s.id) }.semantics { selected = on }
                            .heightIn(min = 50.dp).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LrText(t.title, Modifier.weight(1f), color = if (on) Space.Ice else Space.Titanium, maxLines = 1)
                        if (on) LrIcon(SpaceIcons.Play, tint = Space.Sky, size = 20.dp)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // the ones of the person: to read them, Android asks for access to their files, and the phone already has where to choose them
            WordButton("Otro sonido") { onDone(); desk.open(s.official) }
            Spacer(Modifier.weight(1f))
            WordButton("Usar este", Modifier.testTag("tonos.usar"), strong = true, enabled = !s.same(chosen, now)) { onDone(); desk.engine.change(s, chosen)?.let(desk.ask) }
            Spacer(Modifier.width(2.dp))
        }
    }
}

/** Plays one at a time, with the volume that it will really have. */
private class Player(private val c: Context) {
    private var now: Ringtone? = null

    fun play(address: String, id: String) {
        stop()
        if (address.isEmpty()) return
        now = try {
            RingtoneManager.getRingtone(c, Uri.parse(address))?.apply {
                audioAttributes = AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(when { id.endsWith("alarm") -> AudioAttributes.USAGE_ALARM; id.endsWith("notice") -> AudioAttributes.USAGE_NOTIFICATION; else -> AudioAttributes.USAGE_NOTIFICATION_RINGTONE }).build()
                play()
            }
        } catch (_: Exception) { null }
    }
    fun stop() { try { now?.stop() } catch (_: Exception) { }; now = null }
}
