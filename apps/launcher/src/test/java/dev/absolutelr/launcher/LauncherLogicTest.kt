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

    @Test fun slowReleaseSnapsToNearest() {
        assertEquals(1f, DrawerController.settleTarget(0.6f, 0f))
        assertEquals(0f, DrawerController.settleTarget(0.4f, 0f))
    }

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
