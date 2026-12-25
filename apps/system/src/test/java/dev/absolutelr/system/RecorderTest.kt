package dev.absolutelr.system

import dev.absolutelr.system.link.Awake
import dev.absolutelr.system.link.Orders
import dev.absolutelr.system.phone.Hands
import dev.absolutelr.system.phone.Took
import dev.absolutelr.system.phone.press
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecorderTest {
    private val name = "com.miui.screenrecorder.service.QuickService"
    private val button = Orders.recorder(name)!!
    private val screen = Orders.recorderScreen("com.miui.screenrecorder.activity.Home")!!

    /** A phone like the one of Android: it only hands over the touch with the button connected, a moment after its panel opens, and always answers "well". */
    private class Fake(var attends: Boolean = true, var listed: Boolean = true, val afterClosing: Boolean = false, val asleep: Boolean = false, val bridge: Boolean = true) : Hands {
        val done = mutableListOf<String>()
        var panel = false; var held = false; var touched = false; var recording = false; var kept = 0; var woken = 0L
        var slept = 0L
        override var deaf: String? = null
        override suspend fun run(order: String): Boolean {
            assertTrue(order, Orders.accepts(order))
            if (!bridge) return false
            done += order
            when {
                order == Orders.PANEL_OPEN -> panel = true
                order == Orders.PANEL_CLOSE -> { panel = false; held = false; if (touched && afterClosing) recording = !recording }
                "click-tile" in order -> if (asleep) { held = false; woken = slept + 6500 } else if (!held) kept++ else if (attends) { touched = true; if (!afterClosing) recording = !recording }
            }
            return true
        }
        override suspend fun look() = if (bridge) Awake(listed, listOfNotNull("b com.miui.screenrecorder/.service.QuickService".takeIf { held }, "s com.miui.screenrecorder/.service.RecorderService sf".takeIf { recording })) else null
        override suspend fun rest(ms: Long) { slept += ms; if (woken > 0) { if (slept >= woken) { recording = true; held = true } } else if (panel && listed) held = true }
    }

    private fun Fake.touch(button: String? = name, screen: String? = this@RecorderTest.screen, version: Long = 1) = runBlocking { done.clear(); slept = 0; press(this@touch, button, screen, version) }

    @Test fun `the button is touched with the panel of the system open, and the panel does not stay`() {
        val p = Fake()
        assertEquals(Took.BUTTON, p.touch())
        assertEquals(listOf(Orders.PANEL_OPEN, button, Orders.PANEL_CLOSE), p.done)
        assertTrue(p.recording && !p.panel)
        assertEquals("and again, to stop", Took.BUTTON, p.touch()); assertTrue(!p.recording)
    }

    @Test fun `a button that waits for the panel to leave counts too`() {
        val p = Fake(afterClosing = true)
        assertEquals(Took.BUTTON, p.touch()); assertTrue(p.recording); assertNull(p.deaf)
    }

    @Test fun `if the recorder was asleep, the touch arrives late and nothing else is opened`() {
        val p = Fake(asleep = true)
        assertEquals(Took.BUTTON, p.touch()); assertTrue(p.recording); assertTrue(screen !in p.done); assertNull(p.deaf)
    }

    @Test fun `if nobody attends it, the recorder opens, and the next time it opens at once`() {
        val p = Fake(attends = false)
        assertEquals(Took.SCREEN, p.touch())
        assertEquals(listOf(Orders.PANEL_OPEN, button, Orders.PANEL_CLOSE, screen), p.done); assertTrue("${p.slept}", p.slept < 6000)
        assertEquals(Took.SCREEN, p.touch()); assertEquals(listOf(screen), p.done); assertEquals(0L, p.slept)
    }

    @Test fun `it is tried again when the recorder is updated or its button is put in the panel`() {
        val p = Fake(listed = false)
        assertEquals(Took.SCREEN, p.touch())
        assertEquals("a touch that Android would keep for later is never sent", listOf(Orders.PANEL_OPEN, Orders.PANEL_CLOSE, screen), p.done); assertEquals(0, p.kept)
        p.listed = true; assertEquals(Took.BUTTON, p.touch()); assertNull(p.deaf)
        p.attends = false; assertEquals(Took.SCREEN, p.touch())
        p.attends = true; assertEquals("the same one", Took.SCREEN, p.touch()); assertEquals("a newer one", Took.BUTTON, p.touch(version = 2))
    }

    @Test fun `without a button, without a screen, without a bridge`() {
        assertEquals(Took.SCREEN, Fake().touch(button = null))
        assertEquals(Took.NOTHING, Fake(attends = false).touch(screen = null))
        val p = Fake(bridge = false); assertEquals(Took.NOTHING, p.touch()); assertNull("that says nothing about the button", p.deaf)
    }

    @Test fun `the bridge only opens the recorder`() {
        assertTrue(Orders.accepts(screen))
        for (bad in listOf("", "a b.C", "x.Y; reboot", "x.Y\nreboot", "../x.Y", "x.Y --user 0", "x.")) assertNull(bad, Orders.recorderScreen(bad))
        for (bad in listOf("$screen --es a b", screen.replace("com.miui.screenrecorder/", "com.other/"), "cmd activity start-activity -n com.other/com.other.A")) assertTrue(bad, !Orders.accepts(bad))
    }

    @Test fun `what Android says of its services`() {
        val said = """
            ACTIVITY MANAGER SERVICES (dumpsys activity services)
              User 0 active services:
              * ServiceRecord{5f0c1f u0 com.miui.screenrecorder/.service.QuickService c:com.android.systemui}
                intent={act=android.service.quicksettings.action.QS_TILE cmp=com.miui.screenrecorder/.service.QuickService}
                packageName=com.miui.screenrecorder
                * IntentBindRecord{8f8 CREATE}:
              * ServiceRecord{77aa01 u0 com.miui.screenrecorder/.service.RecorderService c:com.miui.screenrecorder}
                packageName=com.miui.screenrecorder
                isForeground=true foregroundId=9 types=0x20
                startRequested=true delayedStop=false
              * ServiceRecord{77aa02 u0 com.other/.Service}
                startRequested=true
        """.trimIndent()
        val a = Awake(true, Awake.services(said.lineSequence()))
        assertEquals(listOf("b com.miui.screenrecorder/.service.QuickService", "s com.miui.screenrecorder/.service.RecorderService fs"), a.all)
        assertEquals("the button is only connected", listOf("s com.miui.screenrecorder/.service.RecorderService fs"), a.parts)
        assertTrue(a.holds(name)); assertTrue(!a.holds("$name.Other")); assertTrue(!Awake(true, emptyList()).holds(name))
        assertEquals(emptyList<String>(), Awake.services(sequenceOf("(nothing)")))
    }

    @Test fun `what Android says of its windows`() {
        val said = """
            WINDOW MANAGER WINDOWS (dumpsys window windows)
              Window #0 Window{a1 u0 StatusBar}:
                mDisplayId=0 rootTaskId=1 mSession=Session{x} mClient=android.os.BinderProxy@1
                mOwnerUid=10100 showForAllUsers=true package=com.android.systemui appop=NONE
                mAttrs={(0,0)(fillx96) package=com.miui.screenrecorder}
              Window #1 Window{b2 u0 recorder float: 1}:
                mOwnerUid=10101 showForAllUsers=false package=com.miui.screenrecorder appop=SYSTEM_ALERT_WINDOW
              Window #2 Window{c3 u0 com.miui.screenrecorderX/com.a.B}:
                mOwnerUid=10102 showForAllUsers=false package=com.miui.screenrecorderX appop=NONE
        """.trimIndent()
        assertEquals(listOf("w recorder float: 1"), Awake.windows(said.lineSequence()))
    }

    @Test fun `it crosses from one process to the other whole`() {
        for (a in listOf(Awake(true, listOf("x", "w y z")), Awake(false, emptyList()))) assertEquals(a, Awake.read(a.write()))
        assertNull(Awake.read("")); assertNull(Awake.read(null))
    }
}
