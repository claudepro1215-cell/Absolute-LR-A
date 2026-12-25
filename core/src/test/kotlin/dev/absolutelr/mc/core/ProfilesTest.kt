package dev.absolutelr.mc.core

import dev.absolutelr.mc.core.controls.Act
import dev.absolutelr.mc.core.controls.Aim
import dev.absolutelr.mc.core.controls.Bedrock
import dev.absolutelr.mc.core.controls.Book
import dev.absolutelr.mc.core.controls.BookStore
import dev.absolutelr.mc.core.controls.Layout
import dev.absolutelr.mc.core.controls.LayoutFile
import dev.absolutelr.mc.core.controls.MoveStyle
import dev.absolutelr.mc.core.controls.Placer
import dev.absolutelr.mc.core.controls.Preset
import dev.absolutelr.mc.core.controls.Presets
import dev.absolutelr.mc.core.controls.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ProfilesTest {
    private val dir: File = Files.createTempDirectory("lr-profiles").toFile()
    private val file = File(dir, "launcher/controls.json")

    @Test fun `what is saved is there after closing everything`() {
        val l = Presets.of(Preset.CUSTOM); val moved = l.with(l.item(Act.JUMP)!!.copy(dx = 99f, size = 80f)).copy(opacity = 0.4f, sensitivity = 1.7f)
        BookStore(file).update { it.save(moved) }
        val again = BookStore(file).load() // otro proceso, otro día
        assertEquals("personalizado", again.active); assertEquals(moved, again.current)
        assertEquals(listOf("controls.json"), file.parentFile.list()!!.toList()) // sin restos a medio escribir
    }

    @Test fun `the fixed profiles cannot be lost`() {
        val classic = Presets.of(Preset.CLASSIC)
        val b = Book().save(classic.copy(opacity = 0.2f))
        assertEquals("Bedrock clásico mío", b.current.name); assertEquals(classic, b.layouts.first { it.id == classic.id })
        val c = b.save(classic.copy(opacity = 0.3f)); assertEquals("Bedrock clásico mío 2", c.current.name); assertEquals(6, c.layouts.size)
        assertEquals(c, c.delete("bedrock")); val d = c.delete(c.active); assertEquals(5, d.layouts.size); assertEquals("bedrock", d.active)
    }

    @Test fun `restore goes back to the start and keeps the name`() {
        val b = Book().saveAs(Presets.of(Preset.COMPACT), "Survival").let { it.save(it.current.copy(items = it.current.items.map { i -> i.copy(visible = false) }, opacity = 0.1f)) }
        val r = b.restore(b.active).current
        assertEquals("Survival", r.name); assertEquals(Presets.of(Preset.COMPACT).items, r.items); assertEquals(Presets.of(Preset.COMPACT).opacity, r.opacity, 0f)
    }

    @Test fun `takes the two numbers that existed before profiles`() {
        val old = File(dir, "settings.json").apply { writeText("""{"controlsOpacity":35,"lookSensitivity":150,"closeWhilePlaying":true}""") }
        val b = BookStore(file, old).load()
        val mine = b.layouts.first { it.id == "personalizado" }
        assertEquals(0.35f, mine.opacity, 0.001f); assertEquals(1.5f, mine.sensitivity, 0.001f); assertEquals(Presets.of(Preset.CLASSIC), b.layouts.first())
    }

    @Test fun `a file from the future or a broken one does not leave the player without controls`() {
        BookStore(file).save(Book().use("personalizado"))
        file.writeText(file.readText().replaceFirst("\"act\": \"CHAT\"", "\"act\": \"TELEPORT\"").replace("\"version\": 1", "\"version\": 1, \"nuevo\": 3"))
        val b = BookStore(file).load(); assertEquals("personalizado", b.active); assertEquals(4, b.layouts.size)
        file.writeText("{ esto no es")
        assertEquals(Book(), BookStore(file).load()); assertTrue(File(file.path + ".dañado").isFile)
    }

    @Test fun `a profile travels in a file and arrives within limits`() {
        val l = Presets.of(Preset.EXPERIMENTAL).copy(id = "perfil-9", name = "PvP")
        assertEquals(l, LayoutFile.read(LayoutFile.write(l)))
        val wild = LayoutFile.read(LayoutFile.write(l).replace("\"size\": 72.0", "\"size\": 9000.0").replace("\"opacity\": 0.6", "\"opacity\": -4.0"))
        assertEquals(Layout.MAX_SIZE, wild.item(Act.ATTACK)!!.size, 0f); assertEquals(0.1f, wild.opacity, 0f)
        for (bad in listOf("{}", """{"kind":"otra cosa","version":1}""", """{"kind":"lz-controls","version":99,"layout":{}}""")) assertTrue(bad, runCatching { LayoutFile.read(bad) }.isFailure)
    }

    @Test fun `reads the places of a Bedrock options file`() {
        val s = Screen(2712, 1220, 2.75f)
        val txt = "mp_username:Steve\nctrl_interactionModel:1\nctrl_sensitivity_touch:0.9\nctrl_sprintonmovement:0\ngfx_moveStickX:0.2\ngfx_moveStickY:0.7\ngfx_moveStickScale:0.8\n" +
            "gfx_touchButton5X:0.9\ngfx_touchButton5Y:0.8\ngfx_touchButton5Scale:1.2\ngfx_touchButton5Opacity:0.5\ngfx_touchButton3X:nan\n"
        val r = Bedrock.read(txt, s); val l = r.layout
        assertEquals(Aim.CROSSHAIR, l.aim); assertEquals(MoveStyle.STICK, l.move); assertFalse(l.sprintByPushing); assertEquals(1.5f, l.sensitivity, 0.01f)
        assertEquals(0.2f * 2712, Placer.x(l.item(Act.MOVE)!!, l, s), 1f); assertEquals(0.7f * 1220, Placer.y(l.item(Act.MOVE)!!, l, s), 1f)
        val jump = l.item(Act.JUMP)!!; assertEquals(0.9f * 2712, Placer.x(jump, l, s), 1f); assertEquals(0.5f, jump.opacity, 0f); assertEquals(69.6f, jump.size, 0.1f)
        assertFalse(l.item(Act.DROP)!!.visible); assertTrue(r.guessed); assertTrue("Saltar" in r.taken && "Atacar" !in r.taken)
        val pad = Bedrock.read("ctrl_interactionModel:2\ngfx_touchDpadX:0.135\ngfx_touchDpadY:0.775\n", s); assertEquals(MoveStyle.DPAD, pad.layout.move); assertFalse(pad.guessed)
        assertTrue(runCatching { Bedrock.read("version:4440\nfov:0.5\nkey_key.jump:key.keyboard.space", s) }.isFailure) // el de Java
    }

    @Test fun `mods and shaders are the files of the instance`() {
        val game = File(dir, "game"); val mods = File(game, "mods").apply { mkdirs() }; val shaders = File(game, "shaderpacks").apply { mkdirs() }
        File(mods, "sodium-0.6.jar").writeText("x"); File(mods, "iris.jar").writeText("x"); File(mods, "notas.txt").writeText("x"); File(shaders, "MakeUp.zip").writeText("x")
        File(game, "config").mkdirs(); File(game, "config/iris.properties").writeText("#Iris\nmaxShadowRenderDistance=8\nshaderPack=MakeUp.zip\nenableShaders=true\n")
        val p = Packs(game)
        assertEquals(listOf("iris", "sodium-0.6"), p.mods().map { it.name })
        p.setMod(p.mods()[1], false); assertEquals(listOf(true, false), p.mods().map { it.enabled }); assertTrue(File(mods, "sodium-0.6.jar.disabled").isFile)
        p.setMod(p.mods()[1], true); assertTrue(File(mods, "sodium-0.6.jar").isFile)
        assertTrue(p.shaders().single().enabled); p.useShader(null); assertFalse(p.shaders().single().enabled)
        p.useShader(p.shaders().single()); assertTrue(p.shaders().single().enabled); assertTrue("maxShadowRenderDistance=8" in File(game, "config/iris.properties").readText())
        p.delete(p.shaders().single()); assertTrue(p.shaders().isEmpty()); assertTrue("enableShaders=false" in File(game, "config/iris.properties").readText())
        assertTrue(runCatching { p.delete(Pack(File(dir, "settings.json"), "x", true, 0.0)) }.isFailure)
    }
}
