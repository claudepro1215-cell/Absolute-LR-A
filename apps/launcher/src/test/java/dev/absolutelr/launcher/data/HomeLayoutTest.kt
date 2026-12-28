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

    // ------------------------------------------------------------ LR Optimizer in the place of LR Center

    private val center = "dev.absolutelr.center/.CenterActivity#0"; private val heir = "dev.absolutelr.optimizer/.MainActivity#0"
    private val old = { k: String -> k.substringBefore('/') == LrApp.CENTER }

    @Test fun the_heir_goes_where_the_old_one_was() {
        val l = HomeLayout(listOf(HomeItem.App("a"), HomeItem.App(center), HomeItem.Folder("f", "LR", listOf("b", "c"))), listOf("d"), listOf(center, "e"))
        val n = l.replace(old, heir)
        assertEquals(listOf(HomeItem.App("a"), HomeItem.App(heir), HomeItem.Folder("f", "LR", listOf("b", "c"))), n.grid); assertEquals(listOf(heir, "e"), n.floating); assertEquals(listOf("d"), n.dock)
        assertEquals("la segunda vez no hay nada que hacer", n, n.replace(old, heir)); assertEquals(n, HomeLayout.decode(n.encode()))
    }

    @Test fun the_heir_is_never_twice() {
        val l = HomeLayout(listOf(HomeItem.App(heir), HomeItem.Folder("f", "LR", listOf(center, "b")), HomeItem.App(center)), listOf(center), listOf(center, heir))
        val n = l.replace(old, heir)
        assertEquals(listOf(HomeItem.App(heir), HomeItem.App("b")), n.grid); assertTrue(n.dock.isEmpty()); assertEquals(listOf(heir), n.floating)
        assertEquals(listOf(heir), HomeLayout(dock = listOf(center)).replace(old, heir).dock)
    }

    @Test fun its_section_and_its_category_too() {
        val o = Organization(sections = listOf(Section("s", "LR", listOf("a", center))), categoryOverride = mapOf(center to "tools", "a" to "games"), hidden = setOf(center)).replace(old, heir)
        assertEquals(listOf("a", heir), o.sections[0].keys); assertEquals(mapOf("a" to "games", heir to "tools"), o.categoryOverride); assertTrue(heir !in o.hidden)
    }

    @Test fun lr_gaming_has_a_trial_too() {
        val trial = "dev.absolutelr.gaming.prueba"; val final = "dev.absolutelr.gaming"
        assertEquals(trial, LrApp.GAMING.among(listOf("x", trial)) { it }); assertEquals(final, LrApp.GAMING.among(listOf(trial, final)) { it })
        assertTrue(LrApp.isPast(trial, final)); assertFalse(LrApp.isPast(final, trial))
        assertFalse("LR Gaming no hereda el lugar de LR Center", LrApp.isPast(LrApp.CENTER, final)); assertFalse(LrApp.isPast(LrApp.CENTER, trial)); assertFalse(LrApp.isPast("dev.absolutelr.optimizer.prueba", final))
    }

    @Test fun the_final_one_goes_before_the_trial_one() {
        val all = listOf("x", "dev.absolutelr.optimizer.prueba", "dev.absolutelr.optimizer")
        assertEquals("dev.absolutelr.optimizer", LrApp.OPTIMIZER.among(all) { it }); assertEquals("dev.absolutelr.optimizer.prueba", LrApp.OPTIMIZER.among(all.dropLast(1)) { it })
        assertTrue(LrApp.isPast("dev.absolutelr.center", all[1])); assertTrue(LrApp.isPast(all[1], all[2])); assertFalse("la definitiva no le deja su lugar a la de prueba", LrApp.isPast(all[2], all[1])); assertFalse(LrApp.isPast("dev.absolutelr.gaming", all[2])); assertFalse(LrApp.isPast(all[2], all[2]))
        assertNull(LrApp.OPTIMIZER.among(listOf("dev.absolutelr.center")) { it }); assertNull(LrApp.GAMING.among(all) { it }); assertEquals(listOf("dev.absolutelr.gaming", "dev.absolutelr.optimizer"), LrApp.entries.map { it.packageName })
    }
}
