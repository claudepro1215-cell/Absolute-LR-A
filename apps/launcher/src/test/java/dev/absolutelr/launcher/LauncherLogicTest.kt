package dev.absolutelr.launcher

import dev.absolutelr.launcher.data.PinnedStore
import dev.absolutelr.launcher.ui.DrawerController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LauncherLogicTest {

    // ---- pins

    @Test fun pin_appends() = assertEquals(listOf("a", "b"), PinnedStore.toggled(listOf("a"), "b", 20))

    @Test fun pin_removesKeepingOrder() = assertEquals(listOf("a", "c"), PinnedStore.toggled(listOf("a", "b", "c"), "b", 20))

    @Test fun pin_fullReturnsNull() = assertNull(PinnedStore.toggled(listOf("a", "b"), "c", 2))

    @Test fun pin_removeWorksWhenFull() = assertEquals(listOf("a"), PinnedStore.toggled(listOf("a", "b"), "b", 2))

    // ---- drawer settle

    @Test fun flingUpOpens() = assertEquals(1f, DrawerController.settleTarget(0.1f, 3000f))

    @Test fun flingDownCloses() = assertEquals(0f, DrawerController.settleTarget(0.9f, -3000f))

    @Test fun slowReleaseSnapsToNearest() {
        assertEquals(1f, DrawerController.settleTarget(0.6f, 0f))
        assertEquals(0f, DrawerController.settleTarget(0.4f, 0f))
    }

    @Test fun slowFlingUsesPosition() = assertEquals(0f, DrawerController.settleTarget(0.3f, 800f))
}
