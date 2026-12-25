package dev.absolutelr.mc.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

class LaunchTest {
    private val root = tempDir()
    private val engine = EnginePaths(File(root, "rt"), File(root, "lib"), File(root, "cache"), "arm64-v8a", "15", "SM8475").also { e ->
        for (v in listOf("3.3.3", "3.4.1")) for (j in listOf("lwjgl.jar", "lwjgl-lwjglx.jar", "lwjgl-vulkan.jar")) File(e.lwjgl(v), j).apply { parentFile.mkdirs(); writeText("") }
        File(e.runtime, "jna/5.19.1").mkdirs()
    }
    private val game = GamePaths(File(root, "game"))

    private fun plan(json: String, player: Player = Player.Demo, instance: (Instance) -> Instance = { it }): LaunchPlan {
        val v = VersionInfo.parse(json)
        val i = instance(Instance("i", "i", v.id))
        return LaunchPlanner.plan(LaunchRequest(i, v, File(root, "g"), File(root, "s"), player, 2048, 1600, 720), engine, game)
    }

    private fun after(list: List<String>, key: String) = list[list.indexOf(key) + 1]

    @Test fun `without an account there is only the demo, in old and new versions`() {
        assertTrue("--demo" in plan(MODERN).gameArgs)
        assertTrue("--demo" in plan(OLD).gameArgs)
        val mine = Player.Account("Agus", "abc", "secreto")
        assertFalse("--demo" in plan(MODERN, mine).gameArgs)
        assertFalse("--demo" in plan(OLD, mine).gameArgs)
    }

    @Test fun `a version that cannot do the demo is refused without an account`() {
        val noDemo = MODERN.replace(""""--demo"""", """"--otro"""")
        assertThrows(IllegalStateException::class.java) { plan(noDemo) }
        plan(noDemo, Player.Account("a", "b", "c"))
    }

    @Test fun `the token never reaches the log`() {
        val p = plan(MODERN, Player.Account("Agus", "abc", "secreto"))
        assertEquals("secreto", after(p.gameArgs, "--accessToken"))
        assertFalse(p.printable().any { "secreto" in it })
    }

    @Test fun `each version gets its Java and its LWJGL`() {
        val new = plan(MODERN); val old = plan(OLD)
        assertEquals(25 to "3.4.1", new.java to new.lwjgl)
        assertEquals(8 to "3.3.3", old.java to old.lwjgl)
        assertTrue(after(old.jvmArgs, "-cp").contains("lwjgl-lwjglx.jar"))
        assertFalse(after(new.jvmArgs, "-cp").contains("lwjgl-lwjglx.jar"))
    }

    @Test fun `the classpath has the adapted LWJGL and nothing for other systems`() {
        val cp = after(plan(MODERN).jvmArgs, "-cp").split(":").map { File(it).name }
        assertEquals("lwjgl.jar", cp.first())
        assertEquals("26.4.jar", cp.last())
        assertTrue("brigadier-1.3.10.jar" in cp)
        assertFalse(cp.any { "natives" in it || "objc" in it || it == "lwjgl-3.4.1.jar" })
    }

    @Test fun `rules of other systems and architectures do not apply`() {
        val a = plan(MODERN).jvmArgs
        assertFalse("-XstartOnFirstThread" in a)
        assertFalse("-Xss1M" in a)
        assertEquals("1600", after(plan(MODERN).gameArgs, "--width"))
    }

    @Test fun `no variable is left without a value`() {
        for (j in listOf(MODERN, OLD)) plan(j).let { p -> assertFalse((p.jvmArgs + p.gameArgs).any { "\${" in it }) }
        assertThrows(IllegalStateException::class.java) { plan(MODERN.replace("launcher_name", "algo_nuevo")) }
    }

    @Test fun `the renderer decides the environment and the option of the game`() {
        val vk = plan(MODERN)
        assertEquals(Renderer.VULKAN, vk.renderer)
        assertEquals("vulkan", vk.options["preferredGraphicsBackend"])
        val zink = plan(MODERN) { it.copy(renderer = Renderer.ZINK, driver = VulkanDriver.TURNIP) }
        assertEquals("opengl", zink.options["preferredGraphicsBackend"])
        assertEquals("opengles3_desktopgl_zink_kopper", zink.env["POJAV_RENDERER"])
        assertFalse("VULKAN_DRIVER_SYSTEM" in zink.env)
        assertEquals("1", vk.env["VULKAN_DRIVER_SYSTEM"])
        assertFalse("preferredGraphicsBackend" in plan(OLD).options)
    }

    @Test fun `Java's folders are for the linker, never for LD_LIBRARY_PATH`() {
        for (j in listOf(MODERN, OLD)) plan(j).let { p ->
            assertFalse("/java/jre" in p.env.getValue("LD_LIBRARY_PATH"))
            assertTrue("/java/jre${p.java}/lib" in p.linkerPath)
        }
    }

    @Test fun `knows which versions have Vulkan`() {
        assertTrue(listOf("26.2", "26.3", "26.4.1", "26.4-pre-1", "27.1").all(LaunchPlanner::hasVulkan))
        assertFalse(listOf("26.1", "1.21.11", "1.8.9", "23w13a").any(LaunchPlanner::hasVulkan))
    }

    @Test fun `heap follows the phone and leaves room for the driver`() {
        val free = Device(7500, 4200, 8)
        assertEquals(2048, JvmPolicy.heapMb(free, modded = false))
        assertEquals(2944, JvmPolicy.heapMb(free, modded = true)) // 40% of the phone, below the 3072 wanted
        assertTrue(JvmPolicy.heapMb(Device(7500, 1500, 8), true) < 1024)
        assertTrue(JvmPolicy.heapMb(Device(16000, 12000, 8), true) == 3072)
    }

    @Test fun `profiles add only what the Java in use understands`() {
        assertEquals(listOf("-Xmx1024m"), JvmPolicy.arguments(JvmProfile.REFERENCE, 8, 1024))
        assertEquals(listOf("-Xmx1024m", "-Xshare:off"), JvmPolicy.arguments(JvmProfile.REFERENCE, 25, 1024))
        assertEquals(listOf("-Xmx1024m"), JvmPolicy.arguments(JvmProfile.CLASS_ARCHIVE, 25, 1024))
        assertTrue("-XX:+ZGenerational" in JvmPolicy.arguments(JvmProfile.LOW_PAUSE, 21, 1024))
        assertFalse("-XX:+ZGenerational" in JvmPolicy.arguments(JvmProfile.LOW_PAUSE, 25, 1024))
    }

    @Test fun `the first language is written the way each version reads it`() {
        assertTrue(plan(OLD).firstOptions.startsWith("lang:es_AR\n"))
        assertTrue(plan(MODERN).firstOptions.startsWith("lang:es_ar\n"))
    }

    @Test fun `options of the player survive`() {
        assertEquals("fov:0.5\ntouchscreen:false\nfullscreen:false\n", mergeOptions("fov:0.5\ntouchscreen:true\n", mapOf("touchscreen" to "false", "fullscreen" to "false")))
    }
}
