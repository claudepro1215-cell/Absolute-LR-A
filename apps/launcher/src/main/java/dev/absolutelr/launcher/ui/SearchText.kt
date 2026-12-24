package dev.absolutelr.launcher.ui

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.nativeKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.absolutelr.design.Lr
import dev.absolutelr.design.LrIcon
import dev.absolutelr.design.LrIcons
import dev.absolutelr.design.LrShapes
import dev.absolutelr.design.LrSpacing
import dev.absolutelr.design.LrText
import dev.absolutelr.design.lrPressable
import dev.absolutelr.launcher.SearchModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * What is written in the search field. The field is its only owner: the keyboard writes here, on the same thread and in the same
 * instant, and the search is told afterwards.
 *
 * Until 2.0.1 it went the other way round: each letter was sent to the search, and the field showed the text that came back with
 * the results, sorted on another thread. With two letters closer to each other than that trip, the first answer arrived after the
 * second letter and put the old text (and the old cursor) back: letters were lost or ended up in the middle of the word.
 */
@Stable
internal class SearchText(initial: String = "") {
    val typed = TextFieldState(initial)
    val now: String get() = typed.text.toString()

    /** Something chosen instead of typed: a search from before. */
    fun write(s: String) = typed.setTextAndPlaceCursorAtEnd(s)
    fun clear() { if (typed.text.isNotEmpty()) typed.clearText() }

    /** Tells every change, always the latest one. Nothing comes back from here to the field. */
    suspend fun follow(each: (String) -> Unit) = snapshotFlow { now }.collect { each(it) }

    companion object {
        /** The answer to exactly [wanted]: with a fast "go", the results on screen may still be the ones of the previous letter. */
        suspend fun answer(results: Flow<SearchModel>, wanted: String): SearchModel = results.first { it.query == wanted }
    }
}

/**
 * A delete that comes from a keyboard on the screen without saying so.
 *
 * Holding delete, some keyboards send one key press after another. The field restarts the keyboard after each one that it takes for
 * a physical key while a word is being written, and a keyboard that is restarted lets go of the key: one letter goes and the rest
 * stays. Android gives the device -1 to what no physical keyboard sent.
 */
internal fun looseDelete(action: Int, code: Int, device: Int, flags: Int): Boolean =
    action == KeyEvent.ACTION_DOWN && (code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_FORWARD_DEL) && device == -1 && flags and KeyEvent.FLAG_SOFT_KEYBOARD == 0

/** The same field as always to look at. It composes again only when it goes from empty to written, not with each letter. */
@Composable
internal fun SearchField(text: SearchText, placeholder: String, modifier: Modifier, focus: FocusRequester, onSubmit: () -> Unit) {
    val c = Lr.colors
    val view = LocalView.current
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        state = text.typed,
        modifier = modifier
            .onPreviewKeyEvent { e ->
                // the same press again, now saying where it comes from. The second time around it is not loose any more
                val k = e.nativeKeyEvent
                looseDelete(k.action, k.keyCode, k.deviceId, k.flags) && view.dispatchKeyEvent(KeyEvent.changeFlags(k, k.flags or KeyEvent.FLAG_SOFT_KEYBOARD))
            }
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(LrShapes.pill)
            .background(c.surfaceRaised)
            .border(1.dp, if (focused) c.accent.copy(alpha = 0.6f) else c.outline, LrShapes.pill)
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .padding(horizontal = LrSpacing.l),
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = Lr.type.body.copy(color = c.textPrimary),
        cursorBrush = SolidColor(c.accent),
        // names of apps are not words of the dictionary: the keyboard must not change them on its own
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
        onKeyboardAction = { onSubmit() },
        decorator = { inner ->
            val empty = text.typed.text.isEmpty()
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                LrIcon(LrIcons.Search, tint = c.textTertiary, size = 18.dp)
                Spacer(Modifier.width(LrSpacing.s))
                Box(Modifier.weight(1f)) {
                    if (empty) LrText(placeholder, color = c.textTertiary, maxLines = 1)
                    inner()
                }
                if (!empty) LrIcon(LrIcons.Close, tint = c.textSecondary, size = 18.dp, modifier = Modifier.semantics { contentDescription = "Borrar lo escrito" }.lrPressable(role = Role.Button) { text.clear() })
            }
        },
    )
}
