package dev.absolutelr.launcher

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import dev.absolutelr.launcher.ui.loadedFor
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

/** Reordering favourites moves names between rows that stay where they are: each row has to end up with the icon of its app. */
class LoadedTest {
    private class NoTree : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }

    /** Shows [before], lets everything load, changes to [after] in the same places, and returns what each place shows. */
    private fun afterChanging(before: List<String>, after: List<String>, row: @Composable (String) -> String?): Map<String, String?> = runBlocking {
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext + clock)
        val job = launch(clock, start = CoroutineStart.UNDISPATCHED) { recomposer.runRecomposeAndApplyChanges() }
        var apps by mutableStateOf(before)
        val shown = LinkedHashMap<String, String?>()
        val composition = Composition(NoTree(), recomposer)
        composition.setContent {
            shown.clear()
            apps.forEach { shown[it] = row(it) }
        }
        suspend fun settle() = repeat(12) { Snapshot.sendApplyNotifications(); yield(); clock.sendFrame(it * 16_000_000L); yield() }
        settle()
        apps = after
        settle()
        composition.dispose()
        recomposer.cancel()
        job.cancelAndJoin()
        shown
    }

    private val wanted = mapOf("Claude" to "icon of Claude", "Mercado Pago" to "icon of Mercado Pago")

    @Test fun `each app keeps its own icon when the order changes`() {
        val got = afterChanging(listOf("Mercado Pago", "Claude"), listOf("Claude", "Mercado Pago")) { app ->
            val icon by loadedFor(app, { null }) { "icon of $app" }
            icon
        }
        assertEquals(wanted, got)
    }

    @Test fun `also when the icons were already in the cache`() {
        val got = afterChanging(listOf("Mercado Pago", "Claude"), listOf("Claude", "Mercado Pago")) { app ->
            val icon by loadedFor(app, { "icon of $app" }) { error("it was in the cache") }
            icon
        }
        assertEquals(wanted, got)
    }

    /** What the launcher did until 2.0.0. If this stops being so, this harness no longer proves anything. */
    @Test fun `produceState alone leaves the icons where they were`() {
        val got = afterChanging(listOf("Mercado Pago", "Claude"), listOf("Claude", "Mercado Pago")) { app ->
            val icon by produceState<String?>(null, app) { if (value == null) value = "icon of $app" }
            icon
        }
        assertEquals(mapOf("Claude" to "icon of Mercado Pago", "Mercado Pago" to "icon of Claude"), got)
    }
}
