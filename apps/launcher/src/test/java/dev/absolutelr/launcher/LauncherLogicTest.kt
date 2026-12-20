package dev.absolutelr.launcher

import dev.absolutelr.launcher.ui.DrawerController
import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherLogicTest {

    // ---- drawer settle

    @Test fun flingUpOpens() = assertEquals(1f, DrawerController.settleTarget(0.1f, 3000f))

    @Test fun flingDownCloses() = assertEquals(0f, DrawerController.settleTarget(0.9f, -3000f))

    @Test fun slowReleaseSnapsToNearest() {
        assertEquals(1f, DrawerController.settleTarget(0.6f, 0f))
        assertEquals(0f, DrawerController.settleTarget(0.4f, 0f))
    }

    @Test fun slowFlingUsesPosition() = assertEquals(0f, DrawerController.settleTarget(0.3f, 800f))
}
