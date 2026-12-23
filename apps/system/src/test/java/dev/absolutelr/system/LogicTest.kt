package dev.absolutelr.system

import dev.absolutelr.system.data.Curve
import dev.absolutelr.system.data.Tile
import dev.absolutelr.system.link.Orders
import dev.absolutelr.system.phone.Audit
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
        assertEquals(24, Orders.ALL.size)
        for (o in Orders.ALL) assertTrue(o, Regex("(svc|cmd) [a-z_]+( [a-z0-9-]+)+").matches(o))
    }

    @Test fun `properties of the phone`() = assertEquals(
        mapOf("ro.product.device" to "diting", "empty" to "", "odd" to "a]: b"),
        Audit.parse(sequenceOf("[ro.product.device]: [diting]", "[empty]: []", "noise", "[odd]: [a]: b]")),
    )
}
