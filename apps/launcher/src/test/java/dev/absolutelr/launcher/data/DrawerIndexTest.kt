package dev.absolutelr.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DrawerIndexTest {
    private val names = listOf("1Password", "Ajustes", "Álbum", "Cámara", "Chrome", "Zoom")
    private fun model() = DrawerIndex.sectioned(names, { AppSearch.normalize(it) }, { it })

    @Test fun headersOncePerLetter() {
        val headers = model().rows.filterIsInstance<HeaderRow>().map { it.letter }
        assertEquals(listOf('#', 'A', 'C', 'Z'), headers)
    }

    @Test fun accentedNamesShareTheirLetter() {
        val rows = model().rows
        val aIndex = rows.indexOf(HeaderRow('A'))
        assertEquals(AppRow("Ajustes", "Ajustes"), rows[aIndex + 1])
        assertEquals(AppRow("Álbum", "Álbum"), rows[aIndex + 2])
    }

    @Test fun indexPointsAtHeaders() {
        val m = model()
        m.index.forEach { (letter, row) -> assertEquals(HeaderRow(letter), m.rows[row]) }
    }

    @Test fun letterAtCoversTheWholeBar() {
        val idx = model().index
        assertEquals('#', DrawerIndex.letterAt(idx, 0f)!!.first)
        assertEquals('Z', DrawerIndex.letterAt(idx, 1f)!!.first)
        assertEquals('C', DrawerIndex.letterAt(idx, 0.6f)!!.first)
        assertNull(DrawerIndex.letterAt(emptyList(), 0.5f))
    }

    @Test fun flatHasNoHeaders() = assertEquals(0, DrawerIndex.flat(names) { it }.rows.count { it is HeaderRow })
}
