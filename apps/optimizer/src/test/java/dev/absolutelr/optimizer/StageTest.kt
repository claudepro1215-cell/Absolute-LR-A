package dev.absolutelr.optimizer

import androidx.compose.ui.geometry.Rect
import dev.absolutelr.optimizer.ui.Page
import dev.absolutelr.optimizer.ui.Stage
import dev.absolutelr.optimizer.ui.smooth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StageTest {
    private val stage = Stage(CoroutineScope(Dispatchers.Unconfined), still = true)
    private fun pages() = stage.layers.map { it.page }

    @Test fun pages_go_one_over_the_other_and_come_back_in_order() {
        stage.open(Page.SEARCH); stage.open(Page.SCREEN, Rect(0f, 0f, 10f, 10f), "screen.font")
        assertEquals(listOf(Page.SEARCH, Page.SCREEN), pages())
        assertEquals("screen.font", stage.top?.focus)
        stage.close(); assertEquals(listOf(Page.SEARCH), pages())
        stage.close(); stage.close(); assertNull(stage.top)
    }

    @Test fun touching_twice_opens_once() { stage.open(Page.SOUND); stage.open(Page.SOUND); assertEquals(listOf(Page.SOUND), pages()) }

    @Test fun a_place_with_no_size_is_no_place() { stage.open(Page.SOUND, Rect.Zero); assertNull(stage.top?.from) }

    @Test fun the_curve_starts_and_ends_still() { assertEquals(0f, smooth(0.2f, 0.8f, 0.1f)); assertEquals(1f, smooth(0.2f, 0.8f, 0.9f)); assertEquals(0.5f, smooth(0f, 1f, 0.5f)) }

    @Test fun each_app_is_a_page_of_its_own() {
        stage.open(Page.APP, null, "com.foo"); stage.open(Page.APP, null, "com.foo"); stage.open(Page.APP, null, "com.bar")
        assertEquals(listOf("com.foo", "com.bar"), stage.layers.map { it.focus })
    }

    @Test fun pages_are_found_by_the_name_that_the_diagnosis_uses() {
        for (n in listOf("ram", "processes", "storage", "battery", "flow", "auto", "phone", "advanced", "diagnosis", "history", "screen")) assertEquals(n, Page.of(n)!!.first.name.lowercase())
        assertEquals(Page.APP to "com.foo", Page.of("app:com.foo")); assertNull(Page.of("app")); assertNull(Page.of("nada"))
    }
}
