package dev.absolutelr.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {
    /** Every setting, each with a value that is not its default. */
    private val everythingChanged = LauncherSettings(
        homeStyle = HomeStyle.GRID, favoritesAlign = FavoritesAlign.CENTER, eco = EcoStyle.ROWS, hand = Hand.LEFT,
        showFavoriteIcons = false, showDock = false, showAlphabetRail = false, showWidgets = false,
        backdrop = Backdrop.BLACK, holeFrame = HoleFrame.HORIZON, holeTone = HoleTone.MARINE, holeIntensity = 0.7f, holeSpeed = 2.2f,
        holePower = HolePower.STILL, holeAutoSave = false, holeStars = true, holeDust = false, holeVisits = Visits.OFTEN,
        sort = AppSort.NEWEST, filter = AppFilter.MINE, boxTab = BoxTab.RECENTS, boxOpacity = 0.6f,
        drawerStyle = DrawerStyle.CATEGORIES, gridColumns = 5, iconSizeDp = 60, gridSpacing = 2, showLabels = false, showRecents = false,
        iconShape = IconShape.TEARDROP, iconSide = IconSide.RIGHT, rowPadDp = 14,
        showFloating = true, floatingSide = FloatingSide.RIGHT, floatingIconDp = 52, floatingLabels = true,
        textScale = 1.15f, font = FontChoice.READABLE, accent = AccentPreset.MINT, wallpaperDim = 0.5f, blur = false,
        clockStyle = ClockStyle.STACKED, clockAlign = ClockAlign.CENTER, showDate = false, showBattery = false, showNextAlarm = false,
        motion = MotionSpeed.FAST, transition = BoxTransition.FADE, cascade = false, railWave = false, maxRefresh = false,
        swipeDown = GestureAction.NOTIFICATIONS, swipeLeft = GestureAction.OPEN_APP, swipeRight = GestureAction.DRAWER, doubleTap = GestureAction.CUSTOMIZE,
        swipeLeftApp = "com.a/.Main#0", swipeRightApp = "com.b/.Main#0", doubleTapApp = "com.c/.Main#0",
        searchHistory = false, searchPlace = SearchPlace.TOP, searchOnOpen = true, searchAutoOpen = true, searchFuzzy = false, searchActions = false, searchHidden = true,
        boldText = true, highContrast = true, lessTransparency = true, haptics = false,
        desk = Desk(407f, 904f, mapOf("a:com.a/.Main$1#0" to Spot(Side.RIGHT, 12.5f, 300f, 1.25f, 0f, 0f, true, NameAt.BELOW, 80f, 90f)), DeskRules(grid = true)),
        icons = IconPicks().set(IconPlace.FLOATING, "com.a/.Main#0", IconPick.OfApp("com.b/.Main#0")),
    )

    @Test fun everySettingSurvivesClosingTheLauncher() {
        // fails if a new setting is added and nobody writes it to disk
        val d = LauncherSettings()
        LauncherSettings::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.forEach { f ->
            f.isAccessible = true
            assertNotEquals("${f.name} is not in the sample", f.get(d), f.get(everythingChanged))
        }
        assertEquals(everythingChanged, LauncherSettings.decode(everythingChanged.encode()))
        assertEquals(d, LauncherSettings.decode(d.encode()))
    }

    @Test fun comingFrom12TheLayoutChangesAndChoicesStay() {
        val saved = "homeStyle=LIST\nfavAlign=BOTTOM\ncolumns=5\niconSize=52\nshape2=TEARDROP\niconSide=RIGHT\nrowSpacing=AIRY\nfont=SYSTEM\naccent=CYAN\neco=false\nclock=STACKED\nswipeDown=NONE\nhistory=false"
        assertTrue(LauncherSettings.isOld(saved))
        val before = LauncherSettings.decode(saved)
        assertEquals(EcoStyle.HIDDEN, before.eco)
        assertEquals(IconSide.RIGHT, before.iconSide)
        val s = before.toV2()
        assertEquals(IconSide.LEFT, s.iconSide)
        assertEquals(Backdrop.HOLE, s.backdrop)
        assertEquals(FontChoice.LR, s.font)
        assertEquals(AccentPreset.SILVER, s.accent)
        // chosen on purpose
        assertEquals(IconShape.TEARDROP, s.iconShape); assertEquals(5, s.gridColumns); assertEquals(13, s.rowPadDp); assertEquals(EcoStyle.HIDDEN, s.eco)
        assertEquals(ClockStyle.STACKED, s.clockStyle); assertEquals(GestureAction.NONE, s.swipeDown); assertFalse(s.searchHistory)
        // and it happens only once
        assertFalse(LauncherSettings.isOld(s.encode()))
        assertEquals(IconSide.RIGHT, LauncherSettings.decode(s.copy(iconSide = IconSide.RIGHT).encode()).iconSide)
    }

    @Test fun comingFrom2TheLightTurnsToSilverOnceAndChoicesStay() {
        val saved = "v=3\nholeTone=ULTRAMARINE\nholeStars=true\naccent=ELECTRIC\nholeFrame=CENTER\nholeSpeed=0.5\nfloating=true\nfont=SERIF"
        assertEquals(3, LauncherSettings.versionOf(saved))
        val s = LauncherSettings.decode(saved).toV4()
        assertEquals(HoleTone.SILVER, s.holeTone); assertFalse(s.holeStars); assertEquals(AccentPreset.SILVER, s.accent)
        assertEquals(HoleFrame.CENTER, s.holeFrame); assertEquals(0.5f, s.holeSpeed); assertTrue(s.showFloating); assertEquals(FontChoice.SERIF, s.font)
        // an accent that was not the blue of the launcher was a choice
        assertEquals(AccentPreset.AMBER, LauncherSettings.decode("v=3\naccent=AMBER").toV4().accent)
        // it does not happen twice: whoever goes back to blue stays there
        assertEquals(LauncherSettings.VERSION, LauncherSettings.versionOf(s.encode()))
        assertEquals(HoleTone.ULTRAMARINE, LauncherSettings.decode(s.copy(holeTone = HoleTone.ULTRAMARINE).encode()).holeTone)
        assertEquals(0, LauncherSettings.versionOf("homeStyle=LIST"))
    }

    @Test fun theHoleGoesAboveAndTheRestBelowItOnce() {
        val s = LauncherSettings.decode("v=4\nholeTone=SILVER\nholeFrame=SIDE\nfavAlign=TOP\naccent=ELECTRIC\nholeSpeed=2.5").upTo5(4)
        assertEquals(HoleFrame.FILM, s.holeFrame); assertEquals(FavoritesAlign.BOTTOM, s.favoritesAlign); assertEquals(2.5f, s.holeSpeed)
        assertEquals(AccentPreset.ELECTRIC, s.accent) // from 4 on, the blue is a choice
        assertEquals(FavoritesAlign.CENTER, LauncherSettings.decode("v=3\nfavAlign=CENTER").upTo5(3).favoritesAlign)
        // whoever goes back to the side stays there
        val back = LauncherSettings.decode(s.copy(holeFrame = HoleFrame.SIDE, favoritesAlign = FavoritesAlign.TOP).encode())
        assertEquals(HoleFrame.SIDE, back.upTo5(LauncherSettings.VERSION).holeFrame); assertEquals(FavoritesAlign.TOP, back.upTo5(LauncherSettings.VERSION).favoritesAlign)
    }

    @Test fun theHoleOf21MovesToFullFluidityOnlyOnce() {
        assertEquals(HolePower.SMOOTH, LauncherSettings.decode("v=2\nholePower=BALANCED").holePower)
        // chosen on purpose, before or now
        assertEquals(HolePower.SAVER, LauncherSettings.decode("v=2\nholePower=SAVER").holePower)
        assertEquals(HolePower.STILL, LauncherSettings.decode("v=2\nholePower=STILL").holePower)
        assertEquals(HolePower.BALANCED, LauncherSettings.decode(LauncherSettings(holePower = HolePower.BALANCED).encode()).holePower)
    }

    @Test fun brokenNumbersDoNotBreakTheLauncher() {
        val s = LauncherSettings.decode("v=2\nholeLight=NaN\nholeSpeed=-4\nboxOpacity=9\nrowPad=900\ntextScale=Infinity")
        assertEquals(1f, s.holeIntensity); assertEquals(0.1f, s.holeSpeed); assertEquals(1f, s.boxOpacity); assertEquals(22, s.rowPadDp); assertEquals(1f, s.textScale)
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
        u = u.launched("a")
        assertTrue(u.clearHistory().queries.isEmpty()); assertEquals(listOf("a"), u.clearHistory().recent)
        assertTrue(u.clearRecents().recent.isEmpty()); assertEquals(u.queries, u.clearRecents().queries)
    }
}
