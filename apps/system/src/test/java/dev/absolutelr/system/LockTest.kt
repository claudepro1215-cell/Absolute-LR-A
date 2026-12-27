package dev.absolutelr.system

import android.app.Notification
import dev.absolutelr.system.panel.Pull
import dev.absolutelr.system.phone.Shown
import dev.absolutelr.system.phone.Veil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is shown of a notification with the phone locked: what the person chose in Android, and in doubt, less. */
class LockTest {
    private val public = Notification.VISIBILITY_PUBLIC
    private val private = Notification.VISIBILITY_PRIVATE
    private val secret = Notification.VISIBILITY_SECRET
    private val hiding = Veil(closed = true, any = true, private = false)

    @Test fun `unlocked, everything`() { for (v in listOf(public, private, secret)) assertEquals(Shown.WHOLE, Veil.OPEN.over(v)) }

    @Test fun `without private content, only what the app calls public`() {
        assertEquals(Shown.HIDDEN, hiding.over(private)); assertEquals(Shown.WHOLE, hiding.over(public)); assertEquals(Shown.NOT, hiding.over(secret))
    }

    @Test fun `what the person said for one app is worth more`() {
        val all = hiding.copy(private = true)
        assertEquals(Shown.WHOLE, all.over(private)); assertEquals(Shown.NOT, all.over(secret))
        assertEquals("this app, without its content", Shown.HIDDEN, all.over(private, private)); assertEquals(Shown.HIDDEN, all.over(public, private))
        assertEquals("this app, never", Shown.NOT, all.over(public, secret)); assertEquals(Shown.NOT, hiding.over(public, secret))
    }

    @Test fun `with the notifications of the lock screen turned off there is none`() { for (v in listOf(public, private, secret)) assertEquals(Shown.NOT, hiding.copy(any = false, private = true).over(v)) }

    @Test fun `a short and slow pull opens, going back closes`() {
        assertTrue("it used to close", Pull.opens(0.135f, 95f)); assertTrue("a flick", Pull.opens(0.03f, 400f))
        assertFalse("a tremble", Pull.opens(0.03f, 20f)); assertFalse("they regretted it", Pull.opens(0.5f, -300f)); assertTrue("held still", Pull.opens(0.3f, 0f))
    }

    @Test fun `if the system takes the finger away, what it had done counts`() { assertTrue(Pull.opens(0.08f, 0f, cancelled = true)); assertTrue(Pull.opens(0.2f, -400f, cancelled = true)); assertFalse(Pull.opens(0.01f, 0f, cancelled = true)) }
}
