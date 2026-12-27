package dev.absolutelr.system

import dev.absolutelr.system.data.Curve
import dev.absolutelr.system.data.Tile
import dev.absolutelr.system.link.Orders
import dev.absolutelr.system.phone.Audit
import dev.absolutelr.system.ui.ago
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LogicTest {
    @Test fun `brightness goes there and back`() {
        for ((min, max) in listOf(1 to 255, 1 to 2047, 10 to 4095)) {
            assertEquals(min, Curve.toSetting(0f, min, max))
            assertEquals(max, Curve.toSetting(1f, min, max))
            var last = -1
            for (i in 0..100) { val v = Curve.toSetting(i / 100f, min, max); assertTrue("never goes down", v >= last); last = v }
            for (v in min..max step 7) assertTrue("$v of $max", abs(Curve.toSetting(Curve.toSlider(v, min, max), min, max) - v) <= 1)
        }
    }

    @Test fun `half of the slider is a dim light, as in Android`() = assertEquals(22f, Curve.toSetting(0.5f, 1, 255).toFloat(), 1f)

    @Test fun `the buttons are saved and read in order`() {
        val some = listOf(Tile.TORCH, Tile.NFC, Tile.BLUETOOTH)
        assertEquals(some, Tile.read(Tile.write(some)))
        assertEquals(Tile.DEFAULT, Tile.read(null))
        assertEquals("none is a choice too", emptyList<Tile>(), Tile.read(""))
        assertEquals("from another version, or repeated", listOf(Tile.TORCH), Tile.read("torch,hologram,torch"))
    }

    @Test fun `moving a button never loses one`() {
        val some = listOf(Tile.TORCH, Tile.NFC, Tile.LOCK)
        assertEquals(listOf(Tile.NFC, Tile.TORCH, Tile.LOCK), Tile.move(some, Tile.NFC, -1))
        assertEquals(some, Tile.move(some, Tile.TORCH, -1))
        assertEquals(some, Tile.move(some, Tile.LOCK, 1))
        assertEquals(some, Tile.move(some, Tile.DARK, 1))
    }

    @Test fun `every order has its opposite, and none can carry another one behind`() {
        assertEquals(37, Orders.ALL.size)
        // words, one of the keys of Xiaomi, its button or its provider: nothing with which a shell could do something else
        val word = "[a-z0-9-]+|POWER_[A-Z_]+_OPEN|com\\.miui\\.[A-Za-z.]+/com\\.miui\\.[A-Za-z.]+|--[a-z]+|content://com\\.miui\\.powercenter\\.powersaver|change[A-Za-z]+|POWER_[A-Z_]+_OPEN:b:(true|false)"
        for (o in Orders.ALL) assertTrue(o, Regex("(svc|cmd|content) [a-z_]+( ($word))+").matches(o))
    }

    @Test fun `the modes of Xiaomi are their own, and the extreme saver is never touched`() {
        assertEquals("cmd settings put system POWER_SAVE_MODE_OPEN 1", Orders.MI_SAVER.of(true).single())
        assertEquals("cmd settings put system POWER_PERFORMANCE_MODE_OPEN 0", Orders.MI_PERFORMANCE.of(false).single())
        assertTrue(Orders.ALL.none { "SUPER" in it || "freq" in it || "thermal" in it })
    }

    @Test fun `coming from 0_1 there is a performance button, and nothing else moves`() {
        val before = Tile.read("bluetooth,torch,saver,rotation,location,quiet,sound,plane,nfc,shot,gaming,center")
        assertEquals(Tile.DEFAULT, Tile.optimizer(Tile.record(Tile.upgrade(before))))
        assertEquals(before, Tile.DEFAULT.take(12))
        val mine = listOf(Tile.NFC, Tile.SAVER, Tile.LOCK)
        assertEquals(mine + Tile.PERFORMANCE, Tile.upgrade(mine))
        assertEquals("already there", listOf(Tile.PERFORMANCE, Tile.NFC), Tile.upgrade(listOf(Tile.PERFORMANCE, Tile.NFC)))
        assertEquals("nobody wanted buttons", emptyList<Tile>(), Tile.upgrade(emptyList()))
    }

    @Test fun `coming from 0_2 the recorder goes to the end, once`() {
        val mine = listOf(Tile.NFC, Tile.SAVER)
        assertEquals(mine + Tile.RECORD, Tile.record(mine))
        assertEquals(mine + Tile.RECORD, Tile.record(Tile.record(mine)))
        assertEquals("nobody wanted buttons", emptyList<Tile>(), Tile.record(emptyList()))
    }

    @Test fun `coming from 0_2_6 LR Optimizer and LR Settings go where LR Center is, once`() {
        val had = Tile.read("bluetooth,torch,saver,rotation,location,quiet,sound,plane,nfc,shot,gaming,center,performance,dark,hotspot,lock,record")
        assertEquals("the ones of the factory", Tile.DEFAULT, Tile.optimizer(had))
        assertEquals(listOf(Tile.CENTER, Tile.OPTIMIZER, Tile.SETTINGS, Tile.NFC), Tile.optimizer(listOf(Tile.CENTER, Tile.NFC)))
        assertEquals("without LR Center, at the end", listOf(Tile.NFC, Tile.OPTIMIZER, Tile.SETTINGS), Tile.optimizer(listOf(Tile.NFC)))
        assertEquals("one of them was taken away on purpose", listOf(Tile.SETTINGS), Tile.optimizer(listOf(Tile.SETTINGS)))
        assertEquals("nobody wanted buttons", emptyList<Tile>(), Tile.optimizer(emptyList()))
        assertEquals(Tile.DEFAULT, Tile.read(Tile.write(Tile.DEFAULT)))
    }

    @Test fun `the bridge only touches the button of the recorder of Xiaomi`() {
        val o = Orders.recorder("com.miui.screenrecorder.service.QuickService")!!
        assertEquals("cmd statusbar click-tile com.miui.screenrecorder/com.miui.screenrecorder.service.QuickService", o)
        assertTrue(Orders.accepts(o))
        for (bad in listOf("", "a b.C", "x.Y; reboot", "x.Y\nreboot", "../x.Y", "x.Y extra", "\$(x).Y", "x.")) assertEquals(bad, null, Orders.recorder(bad))
        for (bad in listOf("reboot", "$o reboot", "cmd statusbar click-tile com.other/com.other.Tile", "cmd statusbar disable-for-setup true")) assertTrue(bad, !Orders.accepts(bad))
    }

    @Test fun `how long ago`() {
        assertEquals("ahora", ago(1_000_000, 1_020_000)); assertEquals("5 min", ago(0, 300_000)); assertEquals("3 h", ago(0, 3 * 3_600_000L)); assertEquals("ayer", ago(0, 30 * 3_600_000L)); assertEquals("4 días", ago(0, 100 * 3_600_000L))
        assertEquals("the clock of the phone went back", "ahora", ago(500_000, 0))
    }

    @Test fun `properties of the phone`() = assertEquals(
        mapOf("ro.product.device" to "diting", "empty" to "", "odd" to "a]: b"),
        Audit.parse(sequenceOf("[ro.product.device]: [diting]", "[empty]: []", "noise", "[odd]: [a]: b]")),
    )
}
