package dev.absolutelr.system.ui

import android.app.ActivityOptions
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrSegmented
import dev.absolutelr.design.LrSwitch
import dev.absolutelr.design.LrSwitchRow
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.system.App
import dev.absolutelr.system.data.Accent
import dev.absolutelr.system.data.Life
import dev.absolutelr.system.data.Look
import dev.absolutelr.system.data.Tile
import dev.absolutelr.system.data.Zone
import dev.absolutelr.system.link.Link
import dev.absolutelr.system.link.LinkState
import dev.absolutelr.system.panel.Deck
import dev.absolutelr.system.panel.Diary
import dev.absolutelr.system.panel.Ending
import dev.absolutelr.system.panel.Health
import dev.absolutelr.system.panel.Host
import dev.absolutelr.system.panel.IslandRoom
import dev.absolutelr.system.panel.PanelService
import dev.absolutelr.system.panel.Stage
import dev.absolutelr.system.phone.Audit
import dev.absolutelr.system.phone.Facts
import dev.absolutelr.system.phone.NoticeAccess
import dev.absolutelr.system.phone.Xiaomi
import dev.absolutelr.wall.HoleWallpaper
import dev.absolutelr.wall.Style
import dev.absolutelr.wall.Styles
import dev.absolutelr.wall.Tone
import android.app.WallpaperManager
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** One of the permissions: what it is for, whether it is there, and where it is given. */
@Immutable
class Step(val title: String, val detail: String, val done: Boolean?, val needed: Boolean, val button: String, val go: () -> Unit)

/** The service stopped without the person asking for it: what is known of why, and what they can do. */
@Immutable
class Trouble(val title: String, val why: String, val todo: String, val onOpen: () -> Unit, val onAutostart: (() -> Unit)?) {
    companion object {
        /** Null if there is nothing to say: it works, it has not had time to start, or the person turned it off. */
        fun of(health: Health, ending: Ending, fault: String?, xiaomi: Boolean, autostart: Boolean?, onOpen: () -> Unit, onAutostart: () -> Unit): Trouble? {
            val lost = health == Health.OFF && ending is Ending.Closed && ending.exit.forced
            if (health != Health.STUCK && health != Health.FAILED && !lost) return null
            val why = when {
                health == Health.FAILED -> "Android no dejó que el panel se ponga en la pantalla. " + (fault?.lineSequence()?.first()?.let { "Último error guardado: $it." } ?: "")
                ending is Ending.Closed -> "${ending.exit.cause.title} (${Diary.date(ending.exit.at)})." + if (ending.exit.cause.ours) " Es un error de la app, no de HyperOS: copiá el informe en «Teléfono»." else ""
                ending is Ending.LetGo -> "Android desconectó el servicio sin cerrar la app (${Diary.date(ending.at)}). No dice por qué."
                ending is Ending.Restarted -> "El servicio no volvió a arrancar después de reiniciar el teléfono (${Diary.date(ending.at)})."
                else -> "Android no informa la causa."
            }
            val blocked = xiaomi && autostart == false
            val todo = when {
                lost -> "Con una detención forzada, Android también apaga el permiso. Si querés seguir usando el panel, volvé a activarlo en Accesibilidad."
                else -> "En Accesibilidad, entrá a «Panel de ABSOLUTE LR», apagalo y volvé a prenderlo: Android no vuelve a conectar por su cuenta un servicio que marcó así."
            } + if (blocked) " Después activá «Inicio automático»: sin eso, HyperOS no deja que Android lo reinicie." else ""
            return Trouble(if (lost) "El panel se apagó solo" else if (health == Health.FAILED) "El panel no pudo mostrarse" else "El panel no está funcionando", why.trim(), todo, onOpen, if (blocked) onAutostart else null)
        }
    }
}

@Composable
fun Home(app: App, page: Int, onPage: (Int) -> Unit, visits: Int) {
    val look by app.prefs.look.collectAsState()
    val running by PanelService.running.collectAsState()
    val link by Link.state.collectAsState()
    var preview by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // the permission, the connection and the work are three things, and only the last one is shown as done
    val place by PanelService.place.collectAsState()
    val enabled = remember(visits, place) { PanelService.enabled(context) }
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(enabled, place == null) { waited = false; if (enabled && place == null) { delay(PanelService.PATIENCE_MS); waited = true } }
    val health = Health.of(enabled, place, waited)
    val ending = remember { mutableStateOf<Ending>(Ending.None) }
    LaunchedEffect(health, visits) { ending.value = if (health.connected) Ending.None else withContext(Dispatchers.IO) { app.diary.ending() } }
    val autostart = remember(visits) { Xiaomi.autostart(context) }
    val steps = remember(visits, health, link) { Steps(context, app).all(health, link) }
    val trouble = remember(health, ending.value, autostart) { Steps(context, app).let { Trouble.of(health, ending.value, app.diary.fault, Xiaomi.here, autostart, it::accessibility, it::autostart) } }
    val facts = remember { mutableStateOf<List<Facts>>(emptyList()) }
    val styles = remember { Styles(context) }
    var wall by remember { mutableStateOf(styles.style) }
    val wallAt = remember(visits) { Audit.wallpaper(app) }
    var tests by remember { mutableIntStateOf(0) }
    var testing by remember { mutableStateOf(false) }
    LaunchedEffect(running) { if (!running) testing = false } // the service went away in the middle of a test
    LaunchedEffect(page, visits, link, tests, health) { if (page == 2) facts.value = withContext(Dispatchers.IO) { Audit.read(app) } }
    SystemTheme(look.accent) {
        Box(Modifier.fillMaxSize().background(Space.Abyss)) {
            Pages(
                page, onPage, running, steps, look, app.prefs::change, facts.value, health = health, trouble = trouble,
                onShow = { if (!PanelService.open()) preview = true },
                onRestricted = { Steps(context, app).details() },
                testing = testing,
                onMeasure = { if (!testing) { testing = PanelService.measure(20) { testing = false; tests++ } } },
                wall = wall, wallAt = wallAt, onWall = { wall = it; styles.style = it }, onWallpaper = { Steps(context, app).wallpaper() },
                onCopy = { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("LR System", Audit.text(facts.value))) },
            )
            if (preview) Preview(app) { preview = false }
        }
    }
}

/** The panel inside the app, with its buttons working as far as they can without the service: to see it before giving anything. */
@Composable
private fun Preview(app: App, onEnd: () -> Unit) {
    val scope = rememberCoroutineScope()
    val end by rememberUpdatedState(onEnd)
    val screen = LocalContext.current.resources.displayMetrics
    val stage = remember { Stage(scope, { screen.heightPixels * 0.4f }, onRest = { open -> if (!open) end() }).apply { pace = app.prefs.look.value.speed } }
    val host = remember {
        object : Host {
            override fun close() = stage.send(false)
            override fun global(action: Int) = false
            override fun drag(dy: Float) = stage.drag(dy)
            override fun release(velocity: Float) = stage.send(if (kotlin.math.abs(velocity) > 500 * screen.density) velocity > 0 else stage.now > 0.72f, velocity)
            override fun slide(dx: Float, width: Float) = Unit
            override fun turn(notices: Boolean, velocity: Float) = Unit
            override fun origin(): ActivityOptions? = null
        }
    }
    val deck = remember { Deck(app, host) }
    DisposableEffect(Unit) { app.phone.watch(); app.media.watch(); onDispose { app.phone.unwatch(); app.media.unwatch() } }
    LaunchedEffect(Unit) { stage.send(true) }
    BackHandler { host.close() }
    LivePanel(app, deck, stage, { false }, over = false)
}

private class Steps(private val c: Context, private val app: App) {
    private val self = Uri.parse("package:${c.packageName}")
    private fun open(vararg all: Intent) { for (i in all) try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) { } }
    fun details() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self))

    /** The screen of Android that shows it and asks whether it is for the lock, the home or both. No app can choose that on its own. */
    fun wallpaper() {
        val all = listOf(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, HoleWallpaper.name(c)), Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        for (i in all) try { c.startActivity(i); return } catch (_: Exception) { }
        Toast.makeText(c, "Este HyperOS no deja elegir fondos animados de otras apps. Usá el video desde la Galería.", Toast.LENGTH_LONG).show()
    }

    fun accessibility() = open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    fun autostart() = open(*Xiaomi.autostartScreens(), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self))

    fun all(health: Health, link: LinkState): List<Step> = buildList {
        add(Step(
            "Accesibilidad", when (health) {
                Health.STARTING -> "El permiso está dado. Android está conectando el servicio."
                Health.STUCK -> "El permiso está dado, pero el servicio no está conectado. Apagalo y volvé a prenderlo."
                Health.FAILED -> "El servicio está conectado, pero no pudo mostrar el panel. Apagalo y volvé a prenderlo."
                else -> "Es lo único que Android acepta para dibujar sobre la barra de estado. El servicio no lee la pantalla."
            }, health.connected, true, if (health == Health.OFF) "Activar" else "Abrir", ::accessibility,
        ))
        add(Step("Modificar ajustes del sistema", "Brillo y giro de pantalla.", app.phone.canWrite, true, "Permitir") { open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, self)) })
        add(Step("No molestar", "No molestar y modo silencio.", app.phone.canQuiet, false, "Permitir") { open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) })
        add(Step("Mostrar sobre otras apps", "Para apartarse cuando un video o un juego oculta la barra de estado. Sin esto, ahí se pierde el primer toque arriba a la derecha.", Settings.canDrawOverlays(c), false, "Permitir") { open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, self)) })
        if (Xiaomi.here) add(Step("Inicio automático", "Permiso de HyperOS para que Android vuelva a iniciar el panel si algo cierra la app, o al reiniciar el teléfono. No la deja trabajando de fondo.", Xiaomi.autostart(c), false, "Abrir", ::autostart))
        if (Xiaomi.here) add(Step("Ventanas en segundo plano", "Permiso de HyperOS para abrir Ajustes y las apps LR desde el panel.", Xiaomi.popup(c), false, "Abrir") {
            open(Intent("miui.intent.action.APP_PERM_EDITOR").setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")).putExtra("extra_pkgname", c.packageName), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self))
        })
        if (Xiaomi.here && app.prefs.look.value.lock) add(Step("Mostrar en pantalla de bloqueo", "Permiso de HyperOS para que, al tocar algo que necesita el teléfono desbloqueado, aparezca directo la huella o el PIN. Sin esto, desbloqueás vos y sigue solo.", Xiaomi.overLock(c), false, "Abrir") {
            open(Intent("miui.intent.action.APP_PERM_EDITOR").setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")).putExtra("extra_pkgname", c.packageName), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self))
        })
        add(Step("Música", "Muestra el título y la tapa de lo que suena.", app.media.allowed(), false, "Permitir") { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) })
        add(Step(
            "Notificaciones en el panel", "Suma la página de notificaciones LR: se abre desde arriba a la izquierda. Las lee del teléfono mientras el panel está abierto, no las guarda, y la app no tiene internet. Con el panel cerrado solo mira si alguna usa la isla de HyperOS, para dejarle su lugar. El panel original sigue estando.",
            app.notices.allowed(), false, "Permitir",
        ) {
            open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(c, NoticeAccess::class.java).flattenToString()), Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        add(when (link) {
            LinkState.ABSENT -> Step("Shizuku", "Para prender y apagar Wi‑Fi, datos, Bluetooth, ubicación, NFC, avión, rendimiento y ahorro desde el panel. Sin él, esos botones abren su pantalla.", false, false, "Conseguir") { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))) }
            LinkState.STOPPED -> Step("Shizuku", "Está instalado pero detenido. Sin root hay que iniciarlo cada vez que se reinicia el teléfono.", false, false, "Abrir") { c.packageManager.getLaunchIntentForPackage(Link.SHIZUKU)?.let { open(it) } }
            LinkState.DENIED -> Step("Shizuku", "Está funcionando. Falta permitirle a LR System usarlo.", false, false, "Permitir") { Link.requestPermission() }
            LinkState.READY -> Step("Shizuku", "Wi‑Fi, datos, Bluetooth, ubicación, NFC, avión, rendimiento y ahorro cambian desde el panel.", true, false, "") { }
        })
    }
}

// ---------------------------------------------------------------- pages

@Composable
fun Pages(
    page: Int, onPage: (Int) -> Unit, running: Boolean, steps: List<Step>, look: Look, change: ((Look) -> Look) -> Unit, facts: List<Facts>, onShow: () -> Unit, onRestricted: () -> Unit, onCopy: () -> Unit,
    testing: Boolean = false, onMeasure: () -> Unit = { }, health: Health = if (running) Health.WORKING else Health.OFF, trouble: Trouble? = null,
    wall: Style = Style(), wallAt: String = "Sin poner", onWall: (Style) -> Unit = { }, onWallpaper: () -> Unit = { },
) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 14.dp)) {
            LrText("LR System", style = Lr.type.numericLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (health.connected && look.zone != Zone.OFF) Space.Mint else if (health == Health.STUCK || health == Health.FAILED) Lr.colors.warning else Space.Dim))
                Spacer(Modifier.width(8.dp))
                LrText(
                    when (health) {
                        Health.OFF -> "El panel está apagado"
                        Health.STARTING -> "Conectando el panel"
                        Health.STUCK -> "Permiso dado, servicio sin conexión"
                        Health.FAILED -> "Conectado, sin lugar en la pantalla"
                        else -> when (look.zone) { Zone.OFF -> "El panel no responde al gesto"; Zone.RIGHT -> "Deslizá desde arriba a la derecha"; Zone.FULL -> "Deslizá desde arriba" }
                    },
                    style = Lr.type.label, color = Lr.colors.textSecondary,
                )
            }
            Spacer(Modifier.height(16.dp))
            LrSegmented(listOf(0 to "Activar", 1 to "Panel", 2 to "Teléfono"), page, onPage)
        }
        AnimatedContent(
            page, Modifier.weight(1f),
            transitionSpec = {
                val way = if (targetState > initialState) 1 else -1
                (slideInHorizontally(spring(0.9f, 420f)) { it / 5 * way } + fadeIn(spring(1f, 500f))) togetherWith (slideOutHorizontally(spring(1f, 520f)) { -it / 6 * way } + fadeOut(spring(1f, 900f)))
            },
            label = "page",
        ) { page ->
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).windowInsetsPadding(WindowInsets.navigationBars), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (page) { 0 -> Permits(steps, trouble, onRestricted, onShow); 1 -> Shape(look, change, onShow) { Lock(look, change, wall, wallAt, onWall, onWallpaper) }; else -> Phone(facts, running, testing, onCopy, onMeasure) }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun Card(title: String? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().glass(24.dp, 0.9f, Lr.colors.accentContainer).padding(horizontal = 18.dp, vertical = 14.dp)) {
    if (title != null) { LrText(title, style = Lr.type.headline); Spacer(Modifier.height(6.dp)) }
    content()
}

@Composable
private fun Act(text: String, strong: Boolean = true, modifier: Modifier = Modifier, tap: () -> Unit) {
    val accent = Lr.colors.accentContainer
    Box(modifier.heightIn(min = 44.dp).lrPressable(role = Role.Button, onClick = tap).glass(22.dp, 0.9f, accent) { if (strong) 1f else 0f }.padding(horizontal = 20.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
        LrText(text, style = Lr.type.label, color = Space.Ice, maxLines = 1)
    }
}

@Composable
private fun Permits(steps: List<Step>, trouble: Trouble?, onRestricted: () -> Unit, onShow: () -> Unit) {
    if (trouble != null) Card(trouble.title) {
        LrText(trouble.why, style = Lr.type.body, color = Lr.colors.warning)
        Spacer(Modifier.height(6.dp))
        LrText(trouble.todo, style = Lr.type.body, color = Lr.colors.textSecondary)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Act("Accesibilidad", tap = trouble.onOpen)
            if (trouble.onAutostart != null) Act("Inicio automático", strong = false, tap = trouble.onAutostart)
        }
    }
    Card {
        LrText("Probalo antes de dar permisos: el panel se abre acá dentro con el estado real del teléfono.", style = Lr.type.body, color = Lr.colors.textSecondary)
        Spacer(Modifier.height(12.dp))
        Act("Ver el panel", tap = onShow)
    }
    listOf(true to "Necesarios", false to "Opcionales").forEach { (needed, title) ->
        Card(title) {
            steps.filter { it.needed == needed }.forEach { s ->
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        LrText(s.title, style = Lr.type.body)
                        LrText(s.detail, style = Lr.type.caption, color = Lr.colors.textTertiary)
                    }
                    if (s.done == true) LrIcon(LrIcons.Check, tint = Space.Mint, size = 24.dp, contentDescription = "Listo") else Act(s.button, strong = needed, tap = s.go)
                }
            }
            if (needed && steps.any { it.needed && it.done != true }) {
                Spacer(Modifier.height(4.dp))
                LrText("Si Android dice «Ajuste restringido»: abrí la información de la app, tocá ⋮ arriba a la derecha y elegí «Permitir ajustes restringidos». Pasa con toda app instalada desde un archivo.", style = Lr.type.caption, color = Lr.colors.warning)
                LrText("Información de la app", style = Lr.type.label, color = Lr.colors.accent, modifier = Modifier.lrPressable(role = Role.Button, onClick = onRestricted).padding(vertical = 12.dp))
            }
        }
    }
    Card("Volver a como estaba") {
        LrText("El panel de HyperOS no se toca: sigue estando en «Panel original» y con el teléfono acostado. Para sacar el de LR, elegí «Ninguna» en Panel › Zona del gesto, o desinstalá la app.", style = Lr.type.body, color = Lr.colors.textSecondary)
    }
}

@Composable
private fun Shape(look: Look, change: ((Look) -> Look) -> Unit, onShow: () -> Unit, lock: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Act("Ver el panel", tap = onShow); Act("Restablecer", strong = false) { change { Look(zone = it.zone) } } }
    Card("Gesto") {
        LrText("Zona del gesto", style = Lr.type.body)
        LrText("Con «Derecha», la izquierda sigue abriendo las notificaciones de HyperOS, salvo que uses la página de LR.", style = Lr.type.caption, color = Lr.colors.textTertiary)
        Spacer(Modifier.height(10.dp))
        LrSegmented(Zone.entries.map { it to it.title }, look.zone, { z -> change { it.copy(zone = z) } })
        Spacer(Modifier.height(6.dp))
        LrSwitchRow("Vibración", look.haptics, { v -> change { it.copy(haptics = v) } })
        LrSwitchRow("Página de notificaciones a la izquierda", look.notices, { v -> change { it.copy(notices = v) } })
    }
    lock()
    Card("Isla de HyperOS") {
        LrText("Dejarle su lugar", style = Lr.type.body)
        LrText(
            when (look.room) {
                IslandRoom.AUTO -> "Cuando puede haber una isla, los toques y gestos del centro son de ella. Sin isla, el centro también abre el panel de LR."
                IslandRoom.ALWAYS -> "El centro nunca es de LR. Deslizar desde ahí sin una isla abre el panel de HyperOS."
                IslandRoom.NEVER -> "Toda la barra es de LR, y la isla no se puede tocar."
            }, style = Lr.type.caption, color = Lr.colors.textTertiary,
        )
        Spacer(Modifier.height(10.dp))
        LrSegmented(IslandRoom.entries.map { it to it.title }, look.room, { r -> change { it.copy(room = r) } })
        if (look.room != IslandRoom.NEVER) {
            Slide("Ancho de su lugar", look.island, 0.28f..0.60f) { v -> change { it.copy(island = v) } }
            LrText("Si las puntas de una isla larga no responden, agrandalo.", style = Lr.type.caption, color = Lr.colors.textTertiary)
        }
    }
    Card("Aspecto") {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            LrText("Color", modifier = Modifier.weight(1f))
            Accent.entries.forEach { a ->
                Box(
                    Modifier.size(40.dp).semantics { contentDescription = a.title }.lrPressable(role = Role.RadioButton) { change { it.copy(accent = a) } }.border(2.dp, if (a == look.accent) Space.Ice else Color.Transparent, CircleShape).padding(5.dp)
                        .clip(CircleShape).background(Color(a.argb)),
                )
            }
        }
        Slide("Solidez de las tarjetas", look.solid, 0.2f..1f) { v -> change { it.copy(solid = v) } }
        Slide("Oscuridad del fondo", look.veil, 0.4f..1f) { v -> change { it.copy(veil = v) } }
        Slide("Velocidad de la animación", look.speed, 0.6f..1.8f) { v -> change { it.copy(speed = v) } }
        LrSwitchRow("Nombres bajo los botones", look.labels, { v -> change { it.copy(labels = v) } })
    }
    Card("Agujero negro") {
        LrSegmented(Life.entries.map { it to it.title }, look.life, { l -> change { it.copy(life = l) } })
        Spacer(Modifier.height(6.dp))
        LrText(
            when (look.life) {
                Life.ALIVE -> "Gira a 60 cuadros por segundo y baja a 30 si no tocás nada. Con el panel cerrado no gasta."
                Life.SOFT -> "Gira a 30 cuadros por segundo con menos resolución. Con el panel cerrado no gasta."
                Life.STILL -> "Una imagen fija, como en 0.1. Es lo que menos gasta."
            }, style = Lr.type.caption, color = Lr.colors.textTertiary,
        )
        Slide("Luz", look.hole, 0f..1f) { v -> change { it.copy(hole = v) } }
        if (look.life != Life.STILL) LrSwitchRow("Se mueve al inclinar el teléfono", look.tilt, { v -> change { it.copy(tilt = v) } })
    }
    Card("Desenfoque") {
        LrSwitchRow("Continuo", look.smooth, { v -> change { it.copy(smooth = v) } })
        LrText("Crece con cada cuadro. Si en tu HyperOS el fondo no se desenfoca, apagalo y vuelve al de 0.1, en pasos.", style = Lr.type.caption, color = Lr.colors.textTertiary)
    }
    Card("Botones") {
        LrText("Los que no existen en tu teléfono no aparecen en el panel.", style = Lr.type.caption, color = Lr.colors.textTertiary)
        (look.tiles + Tile.entries.filter { it !in look.tiles }).forEach { t ->
            key(t) {
                val on = t in look.tiles
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                    LrIcon(Glyphs.of(t), tint = if (on) Lr.colors.accent else Space.Dim, size = 23.dp)
                    Spacer(Modifier.width(14.dp))
                    LrText(t.title, color = if (on) Space.Ice else Space.Dim, modifier = Modifier.weight(1f), maxLines = 1)
                    if (on) {
                        Arrow("Subir ${t.title}", true, look.tiles.first() != t) { change { it.copy(tiles = Tile.move(it.tiles, t, -1)) } }
                        Arrow("Bajar ${t.title}", false, look.tiles.last() != t) { change { it.copy(tiles = Tile.move(it.tiles, t, 1)) } }
                        Spacer(Modifier.width(6.dp))
                    }
                    LrSwitch(on, { v -> change { it.copy(tiles = if (v) it.tiles + t else it.tiles - t) } }, Modifier.semantics { contentDescription = t.title })
                }
            }
        }
    }
}

/** What LR has on the lock screen: the panel, and the animated hole behind the clock. */
@Composable
private fun Lock(look: Look, change: ((Look) -> Look) -> Unit, wall: Style, wallAt: String, onWall: (Style) -> Unit, onWallpaper: () -> Unit) {
    Card("Pantalla de bloqueo") {
        LrSwitchRow("Panel de LR con el teléfono bloqueado", look.lock, { v -> change { it.copy(lock = v) } })
        LrText("Las notificaciones muestran lo que hayas elegido en Android para el bloqueo. Wi‑Fi, datos, Bluetooth, ubicación, avión, NFC y todo lo que abre una pantalla piden desbloquear.", style = Lr.type.caption, color = Lr.colors.textTertiary)
    }
    Card("Fondo animado") {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(if (wall.tone == Tone.TITANIUM) dev.absolutelr.wall.R.drawable.wall_thumb else dev.absolutelr.wall.R.drawable.wall_thumb_blue), null,
                Modifier.size(width = 96.dp, height = 178.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LrText("El agujero negro de ABSOLUTE LR, dibujado en vivo. Solo trabaja mientras se ve.", style = Lr.type.label, color = Lr.colors.textSecondary)
                LrText(wallAt, style = Lr.type.caption, color = Lr.colors.textTertiary)
                Act("Poner de fondo", tap = onWallpaper)
            }
        }
        Spacer(Modifier.height(12.dp))
        LrSegmented(listOf(Tone.TITANIUM to "Titanio", Tone.ULTRAMARINE to "Ultramarino"), wall.tone, { t -> onWall(wall.copy(tone = t)) })
        Slide("Velocidad del giro", wall.pace, 0.3f..2f) { v -> onWall(wall.copy(pace = v)) }
        LrText("Android pregunta si va en el bloqueo, en el inicio o en los dos. Si tu HyperOS no lo muestra en el bloqueo, poné el video desde la Galería.", style = Lr.type.caption, color = Lr.colors.textTertiary)
    }
}

@Composable
private fun Arrow(name: String, up: Boolean, enabled: Boolean, tap: () -> Unit) = Box(
    Modifier.size(42.dp).semantics { contentDescription = name }.lrPressable(enabled = enabled, role = Role.Button, onClick = tap).drawBehind {
        val w = size.width
        val a = if (up) 0.44f else 0.56f
        val b = if (up) 0.56f else 0.44f
        val c = Space.Titanium.copy(alpha = if (enabled) 1f else 0.22f)
        drawLine(c, Offset(w * 0.37f, w * b), Offset(w * 0.5f, w * a), 2.dp.toPx(), StrokeCap.Round)
        drawLine(c, Offset(w * 0.5f, w * a), Offset(w * 0.63f, w * b), 2.dp.toPx(), StrokeCap.Round)
    },
)

@Composable
private fun Slide(name: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val span = range.endInclusive - range.start
    val accent = Lr.colors.accent
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row { LrText(name, modifier = Modifier.weight(1f)); LrText("${(value * 100).roundToInt()} %", style = Lr.type.numeric, color = Lr.colors.textSecondary, textAlign = TextAlign.End) }
        Box(
            Modifier.fillMaxWidth().height(36.dp)
                .pointerInput(range) { detectTapGestures { change((range.start + it.x / size.width * span).coerceIn(range)) } }
                .pointerInput(range) { detectHorizontalDragGestures { ch, _ -> ch.consume(); change((range.start + ch.position.x / size.width * span).coerceIn(range)) } }
                .semantics { contentDescription = name; progressBarRangeInfo = ProgressBarRangeInfo(current, range); setProgress { change(it.coerceIn(range)); true } }
                .drawBehind {
                    val r = 9.dp.toPx()
                    val y = size.height / 2
                    val x = r + (current - range.start) / span * (size.width - 2 * r)
                    drawLine(Space.Line, Offset(r, y), Offset(size.width - r, y), 4.dp.toPx(), StrokeCap.Round)
                    drawLine(accent, Offset(r, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
                    drawCircle(Space.Ice, r, Offset(x, y))
                },
        )
    }
}

@Composable
private fun Phone(facts: List<Facts>, running: Boolean, testing: Boolean, onCopy: () -> Unit, onMeasure: () -> Unit) {
    Card {
        LrText("Lo que este teléfono permite cambiar, leído del propio teléfono. Copiá el informe y pegalo en el chat para decidir los próximos pasos con datos reales.", color = Lr.colors.textSecondary)
        Spacer(Modifier.height(12.dp))
        Act("Copiar informe", tap = onCopy)
    }
    Card("Prueba de fluidez") {
        LrText(
            if (!running) "Activá el panel para poder medirlo." else if (testing) "Abriendo y cerrando el panel. No toques la pantalla." else "Abre y cierra el panel 20 veces y cuenta los cuadros que llegaron tarde, según el propio Android. Dura unos 25 segundos.",
            color = Lr.colors.textSecondary,
        )
        if (running) { Spacer(Modifier.height(12.dp)); Act(if (testing) "Midiendo…" else "Medir", strong = !testing, tap = onMeasure) }
    }
    facts.forEach { s ->
        Card(s.title) {
            s.all.forEach { f ->
                Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                    LrText(f.name, style = Lr.type.caption, color = Lr.colors.textTertiary)
                    LrText(f.value)
                    if (f.note != null) LrText(f.note, style = Lr.type.caption, color = Lr.colors.textSecondary)
                }
            }
        }
    }
}
