package dev.absolutelr.mc.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.absolutelr.mc.BuildConfig
import dev.absolutelr.mc.DiagnosticsProvider
import dev.absolutelr.mc.design.Glyphs

@Composable
fun SettingsScreen(s: State, launcher: Launcher, nav: Nav) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding), Arrangement.spacedBy(Space.xl)) {
        Head("Ajustes")
        Section("Cuenta de Minecraft") {
            val code = s.signIn
            when {
                s.player != null -> {
                    Txt("Entraste como ${s.player}.")
                    Btn("Cerrar sesión", tone = Tone.DANGER, onClick = launcher::signOut)
                }
                code != null -> {
                    Txt("Escribí este código en la página de Microsoft:", color = Ink.soft)
                    Txt(code.userCode, Type.display, Ink.accentText)
                    MainButton("Abrir la página") { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code.page))) }
                    Btn("Cancelar", onClick = launcher::cancel)
                }
                launcher.canSignIn -> {
                    Txt("Entrás en la página de Microsoft. Esta app nunca ve tu contraseña: recibe un permiso, que se guarda cifrado en el teléfono.", color = Ink.soft)
                    MainButton("Entrar con Microsoft", glyph = Glyphs.ACCOUNT, enabled = s.work == null, onClick = launcher::signIn)
                }
                else -> {
                    Txt("Esta compilación todavía no puede iniciar sesión.", color = Ink.warn)
                    Txt("Falta registrar LZ Launcher en Microsoft y que Mojang apruebe la app. Mientras tanto se puede jugar la demo oficial.", color = Ink.soft)
                }
            }
        }
        Section("Al jugar") {
            Switch("Cerrar el launcher mientras jugás", s.settings.closeWhilePlaying, "Le devuelve su memoria al juego.") { launcher.change(s.settings.copy(closeWhilePlaying = it)) }
        }
        Column {
            Txt("Ayuda", Type.title)
            Line("Diagnósticos", "Cómo terminó cada sesión y por qué", Glyphs.WARN) { nav.go(Route.DIAGNOSTICS) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Mark(Modifier.size(44.dp))
            Column {
                Txt("LZ Launcher ${BuildConfig.VERSION_NAME}", Type.head)
                Txt("Parte de Absolute LR. Compilación ${BuildConfig.COMMIT.take(7)}", Type.small, Ink.soft)
            }
        }
        Txt("LZ Launcher no es un producto oficial de Minecraft y no está aprobado por Mojang ni Microsoft. El motor es de Fold Craft Launcher y Amethyst; el código es GPL-3.0. La tipografía es Archivo, con licencia OFL.", Type.small, Ink.faint)
    }
}

@Composable
fun DiagnosticsScreen(launcher: Launcher, nav: Nav) {
    val context = LocalContext.current
    var list by remember { mutableStateOf<List<Checkup>?>(null) }
    LaunchedEffect(Unit) { list = launcher.checkups() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding) {
        item { Column { Head("Diagnósticos", launcher.deviceSummary(), nav::back); Txt("Las causas salen del registro de cada sesión. Cuando el registro no prueba ninguna, lo dice.", Type.small, Ink.faint) } }
        val all = list
        if (all != null && all.isEmpty()) item { Txt("Todavía no jugaste ninguna sesión.", color = Ink.soft, modifier = Modifier.padding(top = Space.m)) }
        items(all.orEmpty(), key = { it.session.meta.id }) { c ->
            val m = c.session.meta
            val well = m.exitCode == 0
            val date = java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale("es")).format(java.util.Date(m.startedAt))
            val how = when {
                m.shaderProblem != null -> "Cerró bien, sin shaders: ${m.shaderProblem}"
                well -> "Cerró bien"
                c.diagnoses.isNotEmpty() -> c.diagnoses.first().let { it.title + ". " + it.advice }
                m.exitCode == null -> "Terminó sin avisar: Android o un error nativo lo cerraron"
                else -> "Código ${m.exitCode}, sin una causa conocida en el registro"
            }
            Line(m.instance.name, "$date\n$how", glyph = if (well) Glyphs.CHECK else Glyphs.WARN, detailColor = if (well && m.shaderProblem == null) Ink.soft else Ink.warn, end = { Icon(Glyphs.SHARE, 18.dp, Ink.soft) }) {
                context.startActivity(DiagnosticsProvider.share(context, m.id))
            }
        }
    }
}
