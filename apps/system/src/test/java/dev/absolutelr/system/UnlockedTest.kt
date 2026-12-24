package dev.absolutelr.system

import dev.absolutelr.system.panel.Unlocked
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [Unlocked] with what Android sends: screen on, screen off, person present; and the lock answering late that it is still there. */
class UnlockedTest {
    private val u = Unlocked()
    private fun off() = u.screen(on = false, unlocked = false)
    private fun on() = u.screen(on = true, unlocked = false)
    private fun unlock() = u.screen(on = true, unlocked = true)

    @Test fun `the strip comes back although the lock answers late`() { repeat(4) { off(); on(); assertTrue(u.locked(true)); unlock(); assertFalse(u.locked(true)) } }

    @Test fun `with the fingerprint, unlocked before the screen is said to be on`() { off(); unlock(); on(); assertFalse(u.locked(true)) }

    @Test fun `it is locked again as soon as the screen goes off`() { unlock(); off(); assertTrue(u.locked(true)); on(); assertTrue(u.locked(true)) }

    @Test fun `just started after turning on the phone, the lock decides`() { assertTrue(u.locked(true)); assertFalse(u.locked(false)); on(); assertTrue(u.locked(true)); unlock(); assertFalse(u.locked(true)) }

    @Test fun `without a lock there is nothing to wait for`() { off(); on(); assertFalse(u.locked(false)) }
}
