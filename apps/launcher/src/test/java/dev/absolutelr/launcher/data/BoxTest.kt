package dev.absolutelr.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppOrderTest {
    private data class A(val name: String, val uses: Int, val day: Long, val system: Boolean)
    private val apps = listOf(A("Ajustes", 1, 1, true), A("Brave", 9, 5, false), A("Chrome", 1, 1, true), A("Zoom", 4, 9, false))
    private fun by(s: AppSort) = AppOrder.sort(apps, s, { it.uses }, { it.day }).map { it.name }

    @Test fun orders() {
        assertEquals(listOf("Ajustes", "Brave", "Chrome", "Zoom"), by(AppSort.AZ))
        assertEquals(listOf("Zoom", "Chrome", "Brave", "Ajustes"), by(AppSort.ZA))
        assertEquals("ties stay alphabetical", listOf("Brave", "Zoom", "Ajustes", "Chrome"), by(AppSort.MOST_USED))
        assertEquals(listOf("Zoom", "Brave", "Ajustes", "Chrome"), by(AppSort.NEWEST))
    }

    @Test fun filters() {
        assertEquals(4, AppOrder.filter(apps, AppFilter.ALL) { it.system }.size)
        assertEquals(listOf("Brave", "Zoom"), AppOrder.filter(apps, AppFilter.MINE) { it.system }.map { it.name })
        assertEquals(listOf("Ajustes", "Chrome"), AppOrder.filter(apps, AppFilter.SYSTEM) { it.system }.map { it.name })
    }

    @Test fun headersFollowTheReverseOrder() {
        val m = DrawerIndex.sectioned(AppOrder.sort(apps, AppSort.ZA, { it.uses }, { it.day }), { AppSearch.normalize(it.name) }, { it.name })
        assertEquals(listOf('Z', 'C', 'B', 'A'), m.index.map { it.first })
        assertTrue(AppOrder.hasLetters(AppSort.ZA)); assertFalse(AppOrder.hasLetters(AppSort.NEWEST))
    }
}

class SearchBehaviourTest {
    private val apps = listOf("WhatsApp", "Clash Royale", "Cámara", "Mercado Pago", "LR Gaming").map { AppSearch.normalize(it) }
    private fun find(q: String, fuzzy: Boolean = true) = AppSearch.rank(q, apps, { it }, { 0 }, fuzzy)

    @Test fun forgivesTyposOnlyWhenAsked() {
        assertEquals("whatsapp", find("watsap").first())
        assertTrue(find("watsap", fuzzy = false).isEmpty())
        assertEquals("camara", find("cámara", fuzzy = false).first())
        assertEquals("mercado pago", find("pago", fuzzy = false).first())
        assertEquals("lr gaming", find("gam", fuzzy = false).first())
    }

    @Test fun fastWithManyApps() {
        val many = (0 until 1000).map { "aplicacion de prueba numero $it" } + "zzz final"
        repeat(20) { AppSearch.rank("final", many, { it }, { 0 }) } // warm up
        val t = System.nanoTime()
        repeat(10) { assertEquals("zzz final", AppSearch.rank("final", many, { it }, { 0 }).first()) }
        assertTrue("a key press must fit well inside a frame", (System.nanoTime() - t) / 10 < 60_000_000)
    }
}

class RailMathTest {
    @Test fun lettersGetCloserWhenTheyDoNotFit() {
        assertEquals(19f, RailMath.pitch(800f, 27, 19f), 0f)
        assertEquals(10f, RailMath.pitch(270f, 27, 19f), 0.001f)
    }

    @Test fun touchFindsTheLetterAndNeverFallsOut() {
        assertEquals(0, RailMath.at(-50f, 19f, 27)); assertEquals(0, RailMath.at(3f, 19f, 27))
        assertEquals(1, RailMath.at(19.5f, 19f, 27)); assertEquals(26, RailMath.at(9999f, 19f, 27))
        assertEquals(-1, RailMath.at(5f, 19f, 0))
    }

    @Test fun swellIsAroundTheFinger() {
        assertEquals(1f, RailMath.swell(100f, 100f, 19f), 0f)
        assertTrue(RailMath.swell(119f, 100f, 19f) > RailMath.swell(138f, 100f, 19f))
        assertEquals(0f, RailMath.swell(400f, 100f, 19f), 0f)
    }
}
