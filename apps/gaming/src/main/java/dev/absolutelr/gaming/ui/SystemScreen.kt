package dev.absolutelr.gaming.ui

import dev.absolutelr.design.LrShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.absolutelr.gaming.auto.Command
import dev.absolutelr.gaming.hole.HoleQuality
import dev.absolutelr.gaming.link.LinkState
import dev.absolutelr.gaming.system.Kin

/** What the app may do on this phone, what it is for, and what no app can do. */
@Composable
fun SystemScreen(ui: Ui, o: Orders) {
    val a = ui.allowed
    Row(Modifier.fillMaxSize().padding(LocalEdges.current)) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
            if (a.owed) Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).background(Horizon.Coal.copy(alpha = 0.82f), LrShapes.medium).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Say("Quedaron cambios sin reponer", color = Horizon.Alarm)
                Say(if (a.link == LinkState.READY || a.link == LinkState.CONNECTED) "Si este aviso sigue, HyperOS no lo permite: activá «Depuración USB (ajustes de seguridad)»." else "Una partida se cortó de golpe. Al iniciar Shizuku, todo vuelve solo a como estaba.", style = Type.small, color = Horizon.Titanium)
                if (a.link == LinkState.STOPPED) Act("Abrir Shizuku", { o.allow(Permit.LINK) }, weight = Weight.QUIET)
            }
            Permission("Mostrar sobre otras apps", "HUD, panel, brillo, orientación y frecuencia de pantalla durante el juego.", a.overlay) { o.allow(Permit.OVERLAY) }
            Permission("Acceso al uso de apps", "Saber cuándo entrás y salís del juego, y cuánto jugaste. Sin esto, la sesión no se pausa sola.", a.usage) { o.allow(Permit.USAGE) }
            Permission("No molestar", "Silenciar notificaciones mientras jugás.", a.quiet) { o.allow(Permit.QUIET) }
            Permission("Notificaciones", "El aviso de la sesión, con los botones Panel y Terminar.", a.notifications) { o.allow(Permit.NOTIFICATIONS) }
            if (a.xiaomi) Permission("Abrir ventanas en segundo plano", "Permiso propio de HyperOS: hace falta para capturar o grabar desde el panel." + if (a.popup == null) " HyperOS no informa si está dado." else "", a.popup == true) { o.allow(Permit.POPUP) }
            Permission("Sin restricciones de batería", "Que HyperOS no corte la sesión en partidas largas.", a.battery) { o.allow(Permit.BATTERY) }
            Hairline(Modifier.padding(vertical = 10.dp))
            LinkBlock(a, o)
            Spacer(Modifier.height(16.dp))
        }
        Spacer(Modifier.width(36.dp))
        Column(Modifier.weight(0.86f).fillMaxHeight().verticalScroll(rememberScrollState())) {
            Say("Quién decide", style = Type.title)
            Spacer(Modifier.height(6.dp))
            Choice(Command.entries.map { it to it.title }, ui.settings.command, o::command)
            Say(ui.settings.command.about, style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(top = 6.dp))
            Toggle("Detectar cuando abrís un juego", ui.settings.detect, o::detect, detail = if (!a.usage) "Necesita el acceso al uso de apps" else "Aplica su modo aunque lo abras desde otro lado. Deja una notificación fija y mira qué hay en pantalla cada dos segundos y medio, solo con la pantalla encendida")
            Toggle("Cuidar los bordes en todos los juegos", ui.settings.edges, { v -> o.settings { it.copy(edges = v) } }, detail = "Dos franjas que se tragan los toques de las palmas")
            Hairline(Modifier.padding(vertical = 6.dp))
            Say("El agujero negro", style = Type.title)
            Say("Se detiene y libera su memoria al salir de la app: durante un juego no usa nada.", style = Type.small, color = Horizon.Titanium)
            Spacer(Modifier.height(8.dp))
            Choice(listOf(HoleQuality.AUTO to "Automático", HoleQuality.HIGH to "Alta", HoleQuality.LOW to "Bajo consumo", HoleQuality.STILL to "Quieto"), ui.settings.hole, { v -> o.settings { it.copy(hole = v) } })
            Say(when (ui.settings.hole) { HoleQuality.AUTO -> "Baja la calidad solo si pierde cuadros, el teléfono se calienta o activás el ahorro de batería."; HoleQuality.HIGH -> "Siempre al máximo, salvo que el teléfono se caliente."; HoleQuality.LOW -> "Menos resolución y 30 cuadros por segundo."; HoleQuality.STILL -> "Se dibuja una vez y no vuelve a gastar." }, style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(top = 6.dp))
            Toggle("Menos movimiento", ui.settings.reducedMotion, { v -> o.settings { it.copy(reducedMotion = v) } }, detail = "Los cambios de sección son inmediatos")
            Hairline(Modifier.padding(vertical = 6.dp))
            Say("Grabación", style = Type.title)
            Spacer(Modifier.height(6.dp))
            Choice(listOf(720 to "720p", 1080 to "1080p", 1220 to "Original"), ui.settings.recordHeight, { v -> o.settings { it.copy(recordHeight = v) } })
            Spacer(Modifier.height(6.dp))
            Choice(listOf(30 to "30 FPS", 60 to "60 FPS"), ui.settings.recordFps, { v -> o.settings { it.copy(recordFps = v) } })
            Toggle("Grabar el sonido del juego", ui.settings.recordAudio, { v -> o.settings { it.copy(recordAudio = v) } }, detail = "Algunos juegos no lo permiten y el video queda mudo")
            Hairline(Modifier.padding(vertical = 6.dp))
            Line("Terminar la sesión sola", detail = "Después de este tiempo fuera del juego") { Choice(listOf(1, 3, 10).map { it to "$it min" }, ui.settings.autoEnd, { v -> o.settings { it.copy(autoEnd = v) } }) }
            Hairline(Modifier.padding(vertical = 6.dp))
            Say("El resto de Absolute LR", style = Type.title)
            Kin.entries.forEach { k -> Line(k.title, detail = k.about) { if (k in a.kin) Act("Abrir", { o.visit(k) }) else Say("No instalada", style = Type.label, color = Horizon.Dim) } }
            Hairline(Modifier.padding(vertical = 6.dp))
            Say("Lo que ninguna app puede hacer", style = Type.title)
            Say(
                "Cambiar frecuencias o voltajes de la CPU y la GPU, elegir gobernadores, mover los límites de temperatura. Para eso hace falta root y un kernel que lo permita, y puede dañar el teléfono: LR Gaming no lo intenta.\n\nCerrar apps solo ayuda si falta memoria: por eso siempre se dice cuánta se ganó.",
                color = Horizon.Titanium, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
            )
        }
    }
}

@Composable
private fun Permission(title: String, use: String, on: Boolean, onAsk: () -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
    Light(on)
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) { Say(title, lines = 1); Say(use, style = Type.small, color = Horizon.Titanium) }
    Spacer(Modifier.width(10.dp))
    if (on) Say("Listo", style = Type.label, color = Horizon.Dim) else Act("Dar permiso", onAsk)
}

@Composable
private fun Light(on: Boolean) = Canvas(Modifier.size(16.dp)) {
    val r = size.minDimension / 2 - 2.dp.toPx()
    if (on) { halo(center, r, 1.6f, 0.6f); drawCircle(Horizon.Void, r); photon(center, r, 2.dp.toPx(), -50f) } else drawCircle(Horizon.Dim, r, style = Stroke(1.2.dp.toPx()))
}

@Composable
private fun LinkBlock(a: Allowed, o: Orders) {
    val on = a.link == LinkState.READY || a.link == LinkState.CONNECTED
    Row(verticalAlignment = Alignment.CenterVertically) {
        Light(on)
        Spacer(Modifier.width(14.dp))
        Say("Shizuku", style = Type.title, modifier = Modifier.weight(1f))
        if (on) Say(if (a.root) "Activo con root" else "Activo por ADB", style = Type.label, color = Horizon.Flare)
    }
    Column(Modifier.padding(start = 30.dp)) {
        Say("Es opcional. Android no deja que una app común vea los cuadros, la carga ni el modo de otra. ADB sí puede, y Shizuku le presta ese permiso a LR Gaming, sin root y sin PC.", style = Type.small, color = Horizon.Titanium)
        Spacer(Modifier.height(6.dp))
        Say("Con él: FPS y tiempo de cada cuadro, CPU y GPU, temperaturas, tope de FPS, resolución, modo rendimiento, liberar memoria, frenar el segundo plano y Vivid. Solo puede dar una lista cerrada de órdenes, y ninguna toca datos de otras apps.", style = Type.small, color = Horizon.Titanium)
        Spacer(Modifier.height(8.dp))
        when (a.link) {
            LinkState.ABSENT -> { Act("Conseguir Shizuku", { o.allow(Permit.LINK) }, weight = Weight.MAIN); Say("Es una app gratuita y de código abierto. Después de instalarla, volvé acá.", style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(top = 6.dp)) }
            LinkState.STOPPED -> {
                Act("Abrir Shizuku", { o.allow(Permit.LINK) }, weight = Weight.MAIN)
                Say("Tocá «Iniciar mediante depuración inalámbrica» y seguí los pasos; la primera vez hay que estar conectado a una red Wi-Fi. En HyperOS activá también «Depuración USB (ajustes de seguridad)». Sin root hay que iniciarlo de nuevo cada vez que se reinicia el teléfono.", style = Type.small, color = Horizon.Titanium, modifier = Modifier.padding(top = 6.dp))
            }
            LinkState.DENIED -> Act("Autorizar a LR Gaming", { o.allow(Permit.LINK) }, weight = Weight.MAIN)
            else -> Say("Funciona solo mientras la app o una sesión lo necesitan.", style = Type.small, color = Horizon.Dim)
        }
    }
}
