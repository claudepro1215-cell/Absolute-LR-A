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

class AppSearchFuzzyTest {
    private fun n(s: String) = AppSearch.normalize(s)

    @Test fun toleratesOneTypo() {
        org.junit.Assert.assertTrue(AppSearch.score(n("whatsap"), n("WhatsApp")) > 0)
        org.junit.Assert.assertTrue(AppSearch.score(n("spotfy"), n("Spotify")) > 0)
        org.junit.Assert.assertTrue(AppSearch.score(n("insatgram"), n("Instagram")) > 0)   // swapped letters
        org.junit.Assert.assertTrue(AppSearch.score(n("calcuadora"), n("Calculadora")) > 0)
    }

    @Test fun typosRankBelowRealMatches() {
        val list = listOf("Spotify", "Sporty", "Ajustes").map(::n)
        val ranked = AppSearch.rank("spot", list, { it }, { 0 })
        org.junit.Assert.assertEquals(n("Spotify"), ranked.first())
    }

    @Test fun usageBreaksTiesAmongEqualMatches() {
        val list = listOf("Chrome", "Calendario", "Cámara").map(::n)
        val ranked = AppSearch.rank("c", list, { it }) { if (it == n("Cámara")) 30 else 0 }
        org.junit.Assert.assertEquals(n("Cámara"), ranked.first())
    }

    @Test fun unrelatedDoesNotMatch() {
        org.junit.Assert.assertTrue(AppSearch.score(n("xyz"), n("WhatsApp")) < 0)
    }
}
