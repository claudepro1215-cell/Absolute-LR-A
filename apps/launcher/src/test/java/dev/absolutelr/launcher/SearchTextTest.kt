package dev.absolutelr.launcher

import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.insert
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.text.TextRange
import dev.absolutelr.launcher.ui.SearchText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Typing faster than the search answers: what is written is what was typed, in the same order and with the cursor in its place. */
class SearchTextTest {

    /** The search as in the launcher: on another thread and late, here much later than in a phone. */
    private class Slow(scope: CoroutineScope, late: Long) {
        val asked = MutableStateFlow("")
        val answers = asked.conflate().map { delay(late); SearchModel(it) }.flowOn(Dispatchers.Default)
            .stateIn(scope, SharingStarted.Eagerly, SearchModel())
    }

    private fun typing(late: Long, pause: Long, hands: suspend Hands.() -> Unit) = runBlocking {
        val all = CoroutineScope(coroutineContext + Job(coroutineContext.job))
        val search = Slow(all, late)
        val text = SearchText()
        all.launch { text.follow { search.asked.value = it } }
        yield()
        Hands(text, pause).hands()
        // and the search ends up answering to exactly that
        val end = System.currentTimeMillis() + 5_000
        while (search.answers.value.query != text.now && System.currentTimeMillis() < end) { Snapshot.sendApplyNotifications(); delay(2) }
        assertEquals(text.now, search.answers.value.query)
        all.coroutineContext.job.cancel()
    }

    /** What a keyboard does with the field: it writes and deletes at the cursor. After each key, it checks everything. */
    private class Hands(val text: SearchText, val pause: Long) {
        private val expected = StringBuilder()
        private var cursor = 0

        private suspend fun check() {
            Snapshot.sendApplyNotifications()
            if (pause > 0) delay(pause) else yield()
            assertEquals(expected.toString(), text.now)
            assertEquals(TextRange(cursor), text.typed.selection)
        }

        suspend fun type(s: String) = s.forEach { c ->
            text.typed.edit { insert(selection.start, c.toString()) }
            expected.insert(cursor++, c)
            check()
        }

        suspend fun back(n: Int) = repeat(n) {
            text.typed.edit { delete(selection.start - 1, selection.start) }
            expected.deleteCharAt(--cursor)
            check()
        }

        suspend fun moveTo(at: Int) { text.typed.edit { selection = TextRange(at) }; cursor = at; check() }
    }

    private val long = "electroencefalografista"

    private suspend fun Hands.everything() {
        type(long)
        back(9)
        type("grama")
        moveTo(7) // in the middle of the word
        back(3)
        type("ctrónica")
        type("supercalifragilístico")
        moveTo(text.now.length)
        type(" y más")
        back(text.now.length)
        type("mercado pago")
    }

    @Test fun `fast typing, deleting and correcting in the middle, with a search that is always late`() = typing(late = 40, pause = 3) { everything() }

    @Test fun `without a pause between letters`() = typing(late = 25, pause = 0) { repeat(20) { everything(); back(text.now.length) } }

    @Test fun `with a search that answers at once`() = typing(late = 0, pause = 1) { everything() }

    @Test fun `what is chosen from the history goes in whole, and typing goes on after it`() = typing(late = 30, pause = 2) {
        text.write("whats")
        Snapshot.sendApplyNotifications()
        assertEquals(TextRange(5), text.typed.selection)
        text.typed.edit { insert(selection.start, "a") }
        assertEquals("whatsa", text.now)
        text.clear()
        assertEquals("", text.now)
    }

    /** What the launcher did until 2.0.1: the field shows what comes back. If this stops failing, the tests above prove nothing. */
    @Test fun `with the text coming back from the search, letters are lost`() = runBlocking {
        val all = CoroutineScope(coroutineContext + Job(coroutineContext.job))
        val search = Slow(all, 40)
        long.forEach { c -> search.asked.value = search.answers.value.query + c; delay(3) }
        delay(200)
        assertNotEquals(long, search.answers.value.query)
        all.coroutineContext.job.cancel()
    }

    @Test fun `go opens what was typed, not the result of the letter before`() = runBlocking {
        val results = MutableStateFlow(SearchModel("cal"))
        val answer = async { SearchText.answer(results, "calc") }
        yield()
        results.value = SearchModel("calc", history = listOf("this one"))
        assertEquals(listOf("this one"), answer.await().history)
    }
}
