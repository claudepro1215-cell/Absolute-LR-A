package dev.absolutelr.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    private fun app(k: String) = HomeItem.App(k)
    private val base = HomeLayout(grid = listOf(app("a"), app("b"), app("c")))

    @Test fun addToGrid_appendsOnce() {
        val l = base.addToGrid("d")!!
        assertEquals(listOf("a", "b", "c", "d"), l.grid.map { (it as HomeItem.App).key })
        assertNull(l.addToGrid("d"))
    }

    @Test fun addToGrid_fullReturnsNull() {
        val full = HomeLayout(grid = (1..HomeLayout.MAX_GRID).map { app("k$it") })
        assertNull(full.addToGrid("x"))
    }

    @Test fun createFolder_keepsPosition() {
        val l = base.createFolder("b", "Juegos", "f1")!!
        assertEquals(HomeItem.Folder("f1", "Juegos", listOf("b")), l.grid[1])
        assertEquals(3, l.grid.size)
    }

    @Test fun addToFolder_movesAppFromGrid() {
        val l = base.createFolder("b", "Juegos", "f1")!!.addToFolder("c", "f1")!!
        assertEquals(listOf(app("a"), HomeItem.Folder("f1", "Juegos", listOf("b", "c"))), l.grid)
        assertTrue(l.isOnHome("c"))
    }

    @Test fun takeOut_leavesSingleAppFolderAsApp() {
        val l = base.createFolder("b", "X", "f1")!!.addToFolder("c", "f1")!!.takeOutOfFolder("c")
        assertEquals(listOf(app("a"), app("b"), app("c")), l.grid)
    }

    @Test fun removingOtherAppDoesNotDissolveOneAppFolder() {
        val l = base.createFolder("b", "X", "f1")!!.remove("a")
        assertEquals(listOf(HomeItem.Folder("f1", "X", listOf("b")), app("c")), l.grid)
    }

    @Test fun removeFromFolderNormalizes() {
        val l = base.createFolder("b", "X", "f1")!!.addToFolder("c", "f1")!!.remove("c")
        assertEquals(listOf(app("a"), app("b")), l.grid)
    }

    @Test fun dock_moveAndBack() {
        val docked = base.toggleDock("a")!!
        assertEquals(listOf("a"), docked.dock)
        assertFalse(docked.grid.any { it is HomeItem.App && it.key == "a" })
        val back = docked.toggleDock("a")!!
        assertTrue(back.dock.isEmpty())
        assertTrue(back.isOnHome("a"))
    }

    @Test fun dock_limit() {
        var l = HomeLayout(grid = (1..5).map { app("k$it") })
        (1..4).forEach { l = l.toggleDock("k$it")!! }
        assertNull(l.toggleDock("k5"))
    }

    @Test fun dissolveAndRename() {
        val l = base.createFolder("b", "X", "f1")!!.addToFolder("c", "f1")!!.renameFolder("f1", "  ")
        assertEquals(HomeLayout.DEFAULT_FOLDER_NAME, (l.grid[1] as HomeItem.Folder).name)
        assertEquals(listOf(app("a"), app("b"), app("c")), l.dissolveFolder("f1").grid)
    }

    @Test fun encodeDecode_roundTripWithSpecialCharacters() {
        val l = HomeLayout(
            grid = listOf(app("com.x/.Main#0"), HomeItem.Folder("f9", "Fotos | Video, 2026 ✓", listOf("p/.A#0", "q/.B#10"))),
            dock = listOf("d/.D#0"),
        )
        assertEquals(l, HomeLayout.decode(l.encode()))
    }

    @Test fun decode_ignoresGarbage() = assertEquals(HomeLayout(), HomeLayout.decode("X|y\n\nF|only\n"))

    @Test fun legacyPins() =
        assertEquals(HomeLayout(grid = listOf(app("a"), app("b"))), HomeLayout.fromLegacyPins(listOf("a", "b", "a")))

    @Test fun floatingColumn_isIndependentOrderedAndPersisted() {
        var l = HomeLayout(grid = listOf(app("a")))
        l = l.toggleFloating("a")!!.toggleFloating("b")!!.toggleFloating("c")!!
        assertEquals(listOf("a", "b", "c"), l.floating)
        assertTrue(l.isOnHome("a")) // still a favourite too
        l = l.moveFloating("c", -1)
        assertEquals(listOf("a", "c", "b"), l.floating)
        assertEquals(l, HomeLayout.decode(l.encode()))
        assertEquals(listOf("c", "b"), l.toggleFloating("a")!!.floating)
        var full = HomeLayout()
        repeat(HomeLayout.MAX_FLOATING) { full = full.toggleFloating("k$it")!! }
        assertNull(full.toggleFloating("extra"))
    }
}
