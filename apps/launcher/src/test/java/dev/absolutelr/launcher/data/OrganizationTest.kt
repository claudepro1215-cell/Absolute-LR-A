package dev.absolutelr.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {
    @Test fun encodeDecodeRoundTrip() {
        val s = LauncherSettings(
            homeStyle = HomeStyle.GRID, drawerStyle = DrawerStyle.CATEGORIES, gridColumns = 5, iconSizeDp = 60,
            accent = AccentPreset.MINT, textScale = 1.15f, swipeLeft = GestureAction.OPEN_APP, swipeLeftApp = "com.a/.Main#0",
            motion = MotionSpeed.FAST, clockStyle = ClockStyle.STACKED, wallpaperDim = 0.5f,
            iconSide = IconSide.LEFT, rowSpacing = RowSpacing.AIRY, showFloating = true, floatingSide = FloatingSide.RIGHT,
            floatingIconDp = 52, floatingLabels = true, iconShape = IconShape.TEARDROP,
        )
        assertEquals(s, LauncherSettings.decode(s.encode()))
    }

    @Test fun unknownAndMissingKeysKeepDefaults() {
        val s = LauncherSettings.decode("columns=99\nfoo=bar\nshape=NOPE\ntextScale=x")
        assertEquals(6, s.gridColumns)          // clamped
        assertEquals(IconShape.CIRCLE, s.iconShape) // unknown enum → default
        assertEquals(1f, s.textScale)
        assertEquals(LauncherSettings().drawerStyle, s.drawerStyle)
    }

    @Test fun savesFromBeforeCircularIconsMoveToTheCircleOnce() {
        val old = LauncherSettings.decode("shape=LR\ncolumns=5")
        assertEquals(IconShape.CIRCLE, old.iconShape)
        assertEquals(5, old.gridColumns)
        // once saved in the new format, the person's own choice sticks
        val chosen = old.copy(iconShape = IconShape.ROUNDED)
        assertEquals(IconShape.ROUNDED, LauncherSettings.decode(chosen.encode()).iconShape)
    }

    @Test fun legacyV02SettingsMigrate() {
        val s = LauncherSettings.fromLegacy(columns = 5, labels = false, shape = "SYSTEM", swipeDown = "NONE", alarm = false)
        assertEquals(5, s.gridColumns)
        assertFalse(s.showLabels)
        assertEquals(IconShape.SYSTEM, s.iconShape)
        assertEquals(GestureAction.NONE, s.swipeDown)
        assertFalse(s.showNextAlarm)
    }

    @Test fun snapshotsKeepNewestFirstWithoutDuplicates() {
        val a = SettingsSnapshot(1, "A", LauncherSettings())
        val b = SettingsSnapshot(2, "B", LauncherSettings(gridColumns = 5))
        var list = SettingsSnapshot.push(emptyList(), a)
        list = SettingsSnapshot.push(list, a.copy(timeMs = 3)) // same settings: not stored again
        list = SettingsSnapshot.push(list, b)
        assertEquals(listOf("B", "A"), list.map { it.name })
        assertEquals(list, SettingsSnapshot.decodeAll(SettingsSnapshot.encodeAll(list)))
        var many = emptyList<SettingsSnapshot>()
        repeat(20) { many = SettingsSnapshot.push(many, SettingsSnapshot(it.toLong(), "s$it", LauncherSettings(gridColumns = 3 + it % 4, iconSizeDp = 40 + it))) }
        assertEquals(SettingsSnapshot.MAX, many.size)
    }
}

class OrganizationTest {
    data class App(val key: String, val pkg: String, val cat: Int = -1)

    private val apps = listOf(
        App("a", "com.whatsapp"), App("b", "com.supercell.game", 0), App("c", "com.spotify.music"),
        App("d", "com.android.settings"), App("e", "org.unknown.thing"), App("f", "com.notion.id"),
    )

    @Test fun automaticCategories() {
        val o = Organization()
        val groups = o.byCategory(apps, { it.key }) { AppCategories.auto(it.pkg, it.cat) }.associate { it.first.id to it.second.map { a -> a.key } }
        assertEquals(listOf("a"), groups[AppCategories.SOCIAL])
        assertEquals(listOf("b"), groups[AppCategories.GAMES])
        assertEquals(listOf("c"), groups[AppCategories.MEDIA])
        assertEquals(listOf("d"), groups[AppCategories.TOOLS])
        assertEquals(listOf("f"), groups[AppCategories.PRODUCTIVITY])
        assertEquals(listOf("e"), groups[AppCategories.OTHER])
    }

    @Test fun userCategoriesAndOverridesSurviveRoundTrip() {
        var o = Organization().addCategory("u1", "Facultad").setCategory("e", "u1").setCategory("a", AppCategories.TOOLS)
        o = Organization.decode(o.encode())
        val groups = o.byCategory(apps, { it.key }) { AppCategories.auto(it.pkg, it.cat) }.associate { it.first.id to it.second.map { a -> a.key } }
        assertEquals(listOf("e"), groups["u1"])
        assertTrue("a" in groups[AppCategories.TOOLS]!!)
        // deleting the user category sends its apps back to their automatic category
        val back = o.deleteCategory("u1").byCategory(apps, { it.key }) { AppCategories.auto(it.pkg, it.cat) }.associate { it.first.id to it.second.map { a -> a.key } }
        assertEquals(listOf("e"), back[AppCategories.OTHER])
        assertFalse(back.containsKey("u1"))
    }

    @Test fun sectionsKeepManualOrderAndUnsortedAtTheEnd() {
        var o = Organization().addSection("s1", "Diario").addSection("s2", "Trabajo")
        o = o.moveToSection("c", "s1").moveToSection("a", "s1").moveToSection("f", "s2")
        o = o.moveWithinSection("a", -1) // a before c
        val out = Organization.decode(o.encode()).bySections(apps) { it.key }
        assertEquals(listOf("Diario", "Trabajo", "Sin ordenar"), out.map { it.first.name })
        assertEquals(listOf("a", "c"), out[0].second.map { it.key })
        assertEquals(listOf("f"), out[1].second.map { it.key })
        assertEquals(listOf("b", "d", "e"), out[2].second.map { it.key })
        // an app lives in one section only
        val moved = o.moveToSection("a", "s2")
        assertEquals(listOf("c"), moved.sections[0].keys)
        assertEquals(listOf("f", "a"), moved.sections[1].keys)
        assertEquals(listOf("s2", "s1"), o.moveSection("s2", -1).sections.map { it.id })
    }

    @Test fun missingAppsAreSkippedNotDeleted() {
        val o = Organization().addSection("s1", "X").moveToSection("zzz", "s1").moveToSection("a", "s1")
        val out = o.bySections(apps) { it.key }
        assertEquals(listOf("a"), out[0].second.map { it.key })
        assertEquals(listOf("zzz", "a"), o.sections[0].keys)
    }

    @Test fun hiddenRoundTrip() {
        val o = Organization().setHidden("a", true).setHidden("b", true).setHidden("b", false)
        assertEquals(setOf("a"), Organization.decode(o.encode()).hidden)
    }
}

class UsageTest {
    @Test fun launchesAreCountedAndRecentIsMostRecentFirst() {
        var u = Usage()
        listOf("a", "b", "a", "c").forEach { u = u.launched(it) }
        assertEquals(2, u.count("a"))
        assertEquals(listOf("c", "a", "b"), u.recent)
        assertEquals(u, Usage.decode(u.encode()))
    }

    @Test fun countsDecaySoHabitsCanChange() {
        var u = Usage()
        repeat(201) { u = u.launched("a") }
        assertTrue(u.count("a") in 90..110)
    }

    @Test fun searchHistory() {
        var u = Usage()
        listOf("whats", "spo", "Whats", "x").forEach { u = u.searched(it) }
        assertEquals(listOf("Whats", "spo"), u.queries)
        assertTrue(u.clearHistory().queries.isEmpty())
    }
}
