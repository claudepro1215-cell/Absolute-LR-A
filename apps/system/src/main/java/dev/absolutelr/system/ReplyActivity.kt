package dev.absolutelr.system

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.system.phone.NoticeAct
import dev.absolutelr.system.ui.Space
import dev.absolutelr.system.ui.SystemTheme
import dev.absolutelr.system.ui.glass

/**
 * Where a message is answered. The panel is above everything, the keyboard included, so writing inside it would be writing blind:
 * this is a small window under it, over the app that was open.
 */
class ReplyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        show(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); show(i) }

    private fun show(i: Intent) {
        val app = App.get(this)
        val key = i.getStringExtra(KEY)
        val act = NoticeAct(i.getStringExtra(TITLE).orEmpty(), i.getIntExtra(INDEX, -1), reply = true)
        val n = key?.let(app.notices::about)
        if (n == null) { finish(); return }
        setContent {
            val look by app.prefs.look.collectAsState()
            var text by remember { mutableStateOf("") }
            var failed by remember { mutableStateOf(false) }
            val focus = remember { FocusRequester() }
            val rise = remember { Animatable(0f) }
            LaunchedEffect(Unit) { focus.requestFocus() }
            LaunchedEffect(Unit) { rise.animateTo(1f, spring(0.86f, 420f)) }
            fun send() { if (text.isBlank()) return; if (app.notices.reply(key, act, text.trim())) finish() else failed = true }
            SystemTheme(look.accent) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = rise.value.coerceIn(0f, 1f) }.background(Space.Void.copy(alpha = 0.72f)).pointerInput(Unit) { detectTapGestures { finish() } }.safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
                    Column(
                        Modifier.fillMaxWidth().padding(14.dp).graphicsLayer { translationY = (1 - rise.value) * 60.dp.toPx() }.clip(RoundedCornerShape(26.dp)).background(Space.Abyss).glass(26.dp, 0.9f, Lr.colors.accentContainer)
                            .pointerInput(Unit) { detectTapGestures { } }.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LrText("${n.app} · ${n.title}", style = Lr.type.caption, color = Lr.colors.textTertiary, maxLines = 1)
                        LrText(n.more.ifEmpty { n.text }, style = Lr.type.label, color = Lr.colors.textSecondary, maxLines = 6)
                        if (failed) LrText("${n.app} ya no acepta esta respuesta.", style = Lr.type.caption, color = Lr.colors.warning)
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Box(Modifier.weight(1f).heightIn(min = 46.dp).clip(RoundedCornerShape(23.dp)).background(Color(0xFF111A47)).padding(horizontal = 18.dp, vertical = 12.dp)) {
                                if (text.isEmpty()) LrText("Responder", color = Space.Dim)
                                BasicTextField(text, { text = it; failed = false }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Respuesta" }, textStyle = Lr.type.body.copy(color = Space.Ice), cursorBrush = SolidColor(Space.Sky), maxLines = 5, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                            }
                            Spacer(Modifier.width(10.dp))
                            Box(Modifier.size(46.dp).semantics { contentDescription = "Enviar" }.lrPressable(enabled = text.isNotBlank(), role = Role.Button) { send() }.clip(CircleShape).glass(23.dp, 0.9f, Lr.colors.accentContainer) { if (text.isNotBlank()) 1f else 0f }, contentAlignment = Alignment.Center) {
                                LrIcon(LrIcons.ChevronRight, tint = Space.Ice, size = 22.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    companion object { const val KEY = "key"; const val INDEX = "index"; const val TITLE = "title" }
}
