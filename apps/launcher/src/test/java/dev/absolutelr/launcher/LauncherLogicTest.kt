package dev.absolutelr.launcher

import dev.absolutelr.launcher.data.HomeItem
import dev.absolutelr.launcher.data.HomeLayout
import dev.absolutelr.launcher.ui.DrawerController
import dev.absolutelr.launcher.ui.Presence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherLogicTest {

    // ---- drawer settle

    @Test fun flingUpOpens() = assertEquals(1f, DrawerController.settleTarget(0.1f, 3000f))

    @Test fun flingDownCloses() = assertEquals(0f, DrawerController.settleTarget(0.9f, -3000f))

    /** Since 2.1.0. Before, the finger had to get to the middle of the screen, from either side. */
    @Test fun aThirdOfTheWaySaysWhereTheFingerGoes() {
        assertEquals(1f, DrawerController.settleTarget(0.34f, 0f, wasOpen = false))
        assertEquals(0f, DrawerController.settleTarget(0.25f, 0f, wasOpen = false))
        assertEquals(0f, DrawerController.settleTarget(0.66f, 0f, wasOpen = true))
        assertEquals(1f, DrawerController.settleTarget(0.75f, 0f, wasOpen = true))
    }

    @Test fun slowFlingUsesPosition() = assertEquals(0f, DrawerController.settleTarget(0.3f, 800f))

    // ---- the explanation of how to add apps

    @Test fun explainsOnlyWhileNothingWasAdded() {
        assertTrue(HomeLayout().isEmpty)
        assertFalse(HomeLayout(grid = listOf(HomeItem.App("a"))).isEmpty)
        assertFalse(HomeLayout(dock = listOf("a")).isEmpty)
        assertFalse(HomeLayout(floating = listOf("a")).isEmpty)
    }

    // ---- home coming in

    @Test fun everyPieceArrives() = (0..30).forEach {
        assertEquals(0f, Presence.lagged(0f, it))
        assertEquals(1f, Presence.lagged(1f, it))
        assertTrue(Presence.lagged(0.5f, it) >= Presence.lagged(0.5f, it + 1))
    }
}
