package dev.absolutelr.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSearchTest {

    private val labels = listOf("Calculadora", "Cámara", "Gmail", "Google Maps", "Música", "WebCam Viewer")
    private fun rank(q: String) = AppSearch.rank(q, labels) { AppSearch.normalize(it) }

    @Test fun normalize_stripsAccentsAndCase() = assertEquals("camara musica", AppSearch.normalize("  Cámara MÚSICA "))

    @Test fun emptyQuery_returnsEverythingInOrder() = assertEquals(labels, rank(""))

    @Test fun accentInsensitive() = assertEquals(listOf("Cámara", "WebCam Viewer"), rank("cam"))

    @Test fun prefixBeatsInitials() = assertEquals(listOf("Gmail", "Google Maps"), rank("gm"))

    @Test fun wordStartMatches() = assertEquals(listOf("Google Maps"), rank("maps"))

    @Test fun exactWins() = assertEquals("Música", rank("musica").first())

    @Test fun noMatch() = assertTrue(rank("zzz").isEmpty())

    @Test fun subsequenceNeedsThreeChars() {
        assertTrue(AppSearch.score("cl", "calculadora") < 0)
        assertTrue(AppSearch.score("clc", "calculadora") > 0)
    }
}
