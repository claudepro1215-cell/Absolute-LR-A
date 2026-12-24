package dev.absolutelr.launcher

import android.view.KeyEvent
import androidx.compose.runtime.BroadcastFrameClock
import dev.absolutelr.launcher.ui.DrawerController
import dev.absolutelr.launcher.ui.looseDelete
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The box frame by frame, at 120 per second. */
class DrawerMotionTest {
    private val clock = BroadcastFrameClock()
    private var now = 1_000_000_000L
    private val drawer = DrawerController(CoroutineScope(Dispatchers.Unconfined + clock)).apply { heightPx = 1500f }

    private fun frame(): Float { now += 8_333_333L; clock.sendFrame(now); return drawer.progress }
    private fun frames(n: Int) = List(n) { frame() }

    @Test fun `it opens and closes to the very end, without jumps`() {
        drawer.animateTo(1f)
        val up = listOf(0f) + frames(120)
        assertEquals(1f, up.last(), 0f)
        assertTrue(up.zipWithNext { a, b -> b - a }.all { it < 0.09f })
        drawer.animateTo(0f)
        val down = listOf(1f) + frames(120)
        assertEquals(0f, down.last(), 0f)
        assertTrue(down.zipWithNext { a, b -> a - b }.all { it < 0.09f })
    }

    @Test fun `told to close while it opens, it brakes before it turns`() {
        drawer.animateTo(1f)
        val before = frames(9)
        val last = before[8] - before[7]
        drawer.animateTo(0f)
        frame() // the first frame of a movement only sets its clock
        val next = frame() - before[8]
        assertTrue("it was going at $last per frame and went to $next", next > 0f && next < last)
        assertEquals(0f, frames(160).last(), 0f)
    }

    @Test fun `the finger takes it wherever it is, and it does not go on with the old impulse`() {
        drawer.animateTo(1f); frames(9)
        val at = drawer.progress
        drawer.dragBy(0f)
        assertEquals(at, frames(5).last(), 0f)
        drawer.settle(0f)
        frame()
        assertTrue(frame() - at < 0.01f)
    }

    @Test fun `a held delete is told apart from a physical key`() {
        val down = KeyEvent.ACTION_DOWN; val del = KeyEvent.KEYCODE_DEL; val soft = KeyEvent.FLAG_SOFT_KEYBOARD
        assertTrue(looseDelete(down, del, -1, 0))
        assertFalse("once marked it goes through", looseDelete(down, del, -1, soft))
        assertFalse("a keyboard with a cable", looseDelete(down, del, 7, 0))
        assertFalse(looseDelete(KeyEvent.ACTION_UP, del, -1, 0))
        assertFalse(looseDelete(down, KeyEvent.KEYCODE_ENTER, -1, 0))
    }
}
