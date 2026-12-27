package dev.absolutelr.optimizer

import dev.absolutelr.optimizer.ui.Page
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File

/** What the icon offers when it is held down. Each one opens a page that exists, in the app that it belongs to. */
class ShortcutsTest {
    private fun read(where: String) = File("src/$where/res/xml/shortcuts.xml").readText()
    private fun all(text: String, name: String) = Regex("""android:$name="([^"]*)"""").findAll(text).map { it.groupValues[1] }.toList()

    @Test fun theTrialHasTheSameOnes() = assertEquals(read("main").replace("targetPackage=\"dev.absolutelr.optimizer\"", "targetPackage=\"dev.absolutelr.optimizer.prueba\""), read("prueba"))

    @Test fun eachOneOpensAPageOfItsOwnApp() {
        for ((where, pkg) in listOf("main" to "dev.absolutelr.optimizer", "prueba" to "dev.absolutelr.optimizer.prueba")) {
            val x = read(where)
            assertEquals(List(4) { pkg }, all(x, "targetPackage"))
            assertEquals(List(4) { "dev.absolutelr.optimizer.MainActivity" }, all(x, "targetClass"))
            for (page in all(x, "value")) assertNotNull(page, Page.of(page))
            assertEquals(listOf("settings", "optimize", "ram", "diagnosis"), all(x, "value"))
        }
    }
}
