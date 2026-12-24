package dev.absolutelr.system

import dev.absolutelr.system.panel.Cause
import dev.absolutelr.system.panel.Ending
import dev.absolutelr.system.panel.Exit
import dev.absolutelr.system.panel.Health
import dev.absolutelr.system.panel.Place
import dev.absolutelr.system.ui.Trouble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ServiceTest {
    @Test fun `the permission alone is never shown as working`() {
        assertEquals(Health.OFF, Health.of(false, null, true))
        assertEquals(Health.STARTING, Health.of(true, null, false))
        assertEquals(Health.STUCK, Health.of(true, null, true))
        assertEquals("connected, without a window", Health.FAILED, Health.of(true, Place.FAILED, true))
        assertEquals(Health.RESTING, Health.of(true, Place.RESTING, true))
        assertEquals(Health.WORKING, Health.of(true, Place.LISTENING, false))
        assertEquals(setOf(Health.RESTING, Health.WORKING), Health.entries.filter { it.connected }.toSet())
    }

    /** ProcessPolicy of Xiaomi: only spoken (1), haptic (2) or audible (4). Whoever simplifies the file brings the fault back. */
    @Test fun `the type of the service is one that the cleaner of HyperOS spares`() {
        val type = Regex("accessibilityFeedbackType=\"([^\"]+)\"").find(File("src/main/res/xml/panel_service.xml").readText())!!.groupValues[1]
        val values = mapOf("feedbackSpoken" to 1, "feedbackHaptic" to 2, "feedbackAudible" to 4, "feedbackVisual" to 8, "feedbackGeneric" to 16)
        assertTrue(type, type.split('|').sumOf { values.getValue(it) } and 7 != 0)
    }

    @Test fun `what HyperOS writes down of each cleaning`() {
        // 13 = other, 10 = requested by the person: HyperOS uses both
        for ((said, cause) in listOf(
            "SwipeUpClean" to Cause.SWIPED, "[UNKNOWN] SwipeUpClean" to Cause.SWIPED, "OneKeyClean" to Cause.CLEARED, "LockScreenClean" to Cause.LOCKED, "GarbageClean" to Cause.CLEANED,
            "AutoPowerKill" to Cause.CLEANED, "PeriodicCleaner(3|2|pressure)" to Cause.CLEANED, "ScreenOffCPUCheckKill over +25m0s475ms used +45m1s910ms" to Cause.CLEANED,
        )) assertEquals(said, cause, Cause.of(13, said))
        assertEquals(Cause.SWIPED, Cause.of(10, "[FORCE STOP] stop dev.absolutelr.system due to SwipeUpClean"))
        assertEquals(Cause.REMOVED, Cause.of(10, "[REMOVE TASK] remove task"))
        assertEquals(Cause.STOPPED, Cause.of(10, "[FORCE STOP] stop dev.absolutelr.system due to from pid 4021"))
        assertEquals("a fault is a fault whatever the words", Cause.CRASH, Cause.of(4, "SwipeUpClean"))
        assertEquals(Cause.FROZE, Cause.of(6, "bg anr")); assertEquals(Cause.MEMORY, Cause.of(3, null)); assertEquals(Cause.UPDATED, Cause.of(16, null)); assertEquals(Cause.SYSTEM, Cause.of(13, "[KILL UID] something new"))
        assertEquals(setOf(Cause.CRASH, Cause.FROZE, Cause.SELF), Cause.entries.filter { it.ours }.toSet())
    }

    private fun exit(at: Long, reason: Int = 13, said: String = "SwipeUpClean") = Exit(at, Cause.of(reason, said), reason, said, true)

    @Test fun `how the last connection ended`() {
        assertEquals("never connected", Ending.None, Ending.of(0, 0, false, exit(50), 0, false))
        assertEquals("it is running", Ending.None, Ending.of(100, 0, false, exit(50), 0, true))
        assertEquals(Ending.Closed(exit(150)), Ending.of(100, 0, false, exit(150), 0, false))
        assertEquals("an old one explains nothing", Ending.Unknown, Ending.of(100, 0, false, exit(50), 0, false))
        assertEquals(Ending.ByHand(120), Ending.of(100, 120, true, exit(150), 0, false))
        assertEquals(Ending.LetGo(120), Ending.of(100, 120, false, exit(150), 0, false))
        assertEquals(Ending.Restarted(200), Ending.of(100, 0, false, exit(150), 200, false))
    }

    private fun trouble(h: Health, e: Ending, xiaomi: Boolean = true, auto: Boolean? = false) = Trouble.of(h, e, null, xiaomi, auto, { }, { })

    @Test fun `it only warns when something went wrong`() {
        val swiped = Ending.Closed(exit(150))
        for (h in listOf(Health.WORKING, Health.RESTING, Health.STARTING)) assertNull(trouble(h, swiped))
        assertNull("the person turned it off", trouble(Health.OFF, Ending.ByHand(120)))
        assertNull("never turned on", trouble(Health.OFF, Ending.None))
        assertNull("killed, and then turned off by the person", trouble(Health.OFF, swiped))
        assertNotNull("a force stop takes the permission away", trouble(Health.OFF, Ending.Closed(exit(150, 10, "stop dev.absolutelr.system due to SwipeUpClean"))))
        val t = trouble(Health.STUCK, swiped)!!
        assertTrue(t.why, "recientes" in t.why); assertNotNull(t.onAutostart)
        assertNull("already allowed", trouble(Health.STUCK, swiped, auto = true)!!.onAutostart)
        assertNull("not a Xiaomi", trouble(Health.STUCK, swiped, xiaomi = false, auto = null)!!.onAutostart)
        assertTrue("its own faults are not blamed on HyperOS", "error de la app" in trouble(Health.STUCK, Ending.Closed(exit(150, 4, "crash")))!!.why)
        assertFalse("nothing is made up", "HyperOS cerró" in trouble(Health.STUCK, Ending.Unknown)!!.why)
    }
}
