package dev.absolutelr.mc.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class InstallTest {
    private val root = tempDir()
    private val paths = GamePaths(root)

    private fun server() = FakeHttp().apply {
        page(VersionManifest.URL, """{"latest":{"release":"26.4","snapshot":"26.4"},"versions":[{"id":"26.4","type":"release","url":"https://m/26.4.json","sha1":"${hash(MODERN)}","releaseTime":"2026-12-08"}]}""")
        page("https://m/26.4.json", MODERN)
        page("https://piston-data.mojang.com/client.jar", "client")
        for (n in listOf("com.mojang:brigadier:1.3.10", "net.java.dev.jna:jna:5.19.1-mojang")) page("$LIBS/${Library.mavenPath(n)}", n)
        val sound = hash("sonido")
        val index = """{"objects":{"minecraft/sounds/a.ogg":{"hash":"$sound","size":6}}}"""
        page("https://piston-meta.mojang.com/31.json", index)
        page("https://resources.download.minecraft.net/${sound.take(2)}/$sound", "sonido")
        // MODERN declares hash("index"): give it the real one
        val real = MODERN.replace(hash("index"), hash(index)).replace(""""size":5}""", """"size":${index.length}}""")
        page("https://m/26.4.json", real)
        page(VersionManifest.URL, """{"latest":{"release":"26.4","snapshot":"26.4"},"versions":[{"id":"26.4","type":"release","url":"https://m/26.4.json","sha1":"${hash(real)}","releaseTime":"2026-12-08"}]}""")
    }

    private val instance = Instance("i", "i", "26.4")

    @Test fun `installs a version whole and then needs no network`() {
        val http = server()
        val installer = Installer(http, paths)
        assertFalse(installer.isInstalled(instance))
        val stages = mutableListOf<Stage>()
        installer.install(instance) { s, _ -> stages += s }
        assertEquals(Stage.READY, stages.last())
        assertTrue(installer.isInstalled(instance))
        assertFalse("no baja el LWJGL de escritorio", http.asked.any { "lwjgl" in it })
        http.asked.clear()
        installer.install(instance)
        assertTrue(http.asked.isEmpty())
    }

    @Test fun `notices a missing file and brings only that one`() {
        val http = server()
        val installer = Installer(http, paths).apply { install(instance) }
        paths.versionJar("26.4").delete()
        assertFalse(installer.isInstalled(instance))
        http.asked.clear()
        installer.install(instance)
        assertEquals(listOf("https://piston-data.mojang.com/client.jar"), http.asked.toList())
    }

    @Test fun `without network the saved list is used`() {
        Installer(server(), paths).manifest()
        assertEquals("26.4", Installer(FakeHttp(), paths).manifest().latestRelease)
        assertThrows(IOException::class.java) { Installer(FakeHttp(), GamePaths(tempDir())).manifest() }
    }

    @Test fun `Fabric goes on top of the game with every hash known`() {
        val lib = "net.fabricmc:fabric-loader:0.18.0"
        val withoutHash = "org.ow2.asm:asm:9.9"
        val http = server().apply {
            page("https://meta.fabricmc.net/v2/versions/loader/26.4/0.18.0/profile/json", """
                {"id":"fabric-loader-0.18.0-26.4","inheritsFrom":"26.4","type":"release","mainClass":"net.fabricmc.loader.impl.launch.knot.KnotClient",
                 "arguments":{"game":[],"jvm":["-DFabricMcEmu= net.minecraft.client.main.Main "]},
                 "libraries":[{"name":"$lib","url":"https://maven.fabricmc.net/","sha1":"${hash(lib)}","size":${lib.length}},{"name":"$withoutHash","url":"https://maven.fabricmc.net/"}]}""")
            page("https://maven.fabricmc.net/${Library.mavenPath(lib)}", lib)
            page("https://maven.fabricmc.net/${Library.mavenPath(withoutHash)}", withoutHash)
            page("https://maven.fabricmc.net/${Library.mavenPath(withoutHash)}.sha1", hash(withoutHash))
        }
        val i = instance.copy(loader = Loader.FABRIC, loaderVersion = "0.18.0")
        val v = Installer(http, paths).install(i)
        assertEquals("net.fabricmc.loader.impl.launch.knot.KnotClient", v.mainClass)
        assertEquals("31", v.assetsId)
        assertEquals(25, v.declaredJava)
        assertTrue(v.classpath(Host()).map { it.module }.containsAll(listOf("fabric-loader", "asm", "brigadier")))
        assertTrue(v.jvmArguments(Host())!!.any { it.startsWith("-DFabricMcEmu") })
        assertTrue("el juego del padre se conserva", "--demo" in v.gameArguments(Host(features = setOf("is_demo_user"))))
    }

    @Test fun `when two copies of a library meet, the loader's wins`() {
        val v = VersionInfo.parse("""{"id":"x","libraries":[${library("org.ow2.asm:asm:9.9")},${library("org.ow2.asm:asm:9.3")}]}""")
        assertEquals(listOf("9.9"), v.classpath(Host()).map { it.version })
    }

    @Test fun `Modrinth prefers finished releases and says what is missing`() {
        fun v(type: String, n: String) = """{"version_number":"$n","version_type":"$type","files":[{"primary":true,"filename":"$n.jar","url":"https://cdn/$n.jar","hashes":{"sha1":"${hash(n)}"},"size":3}]}"""
        fun url(p: String) = "https://api.modrinth.com/v2/project/$p/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%2226.4%22%5D"
        val http = FakeHttp().apply {
            page(url("fabric-api"), "[${v("release", "f1")}]")
            page(url("sodium"), "[${v("beta", "s2")},${v("release", "s1")}]")
            page(url("iris"), "[]")
        }
        val (found, missing) = Modrinth(http).performancePack("26.4")
        assertEquals(listOf("f1", "s1"), found.map { it.version })
        assertEquals(listOf("iris"), missing)
        assertNull(Modrinth(http).latest("iris", "26.4"))
    }

    @Test fun `settings survive a cut and a damaged file is kept aside`() {
        val file = File(root, "s.json")
        val store = JsonStore(file, Settings.serializer()) { Settings() }
        store.save(Settings(selectedInstance = "a"))
        assertEquals("a", store.load().selectedInstance)
        file.writeText("{roto")
        assertEquals(Settings(), store.load())
        assertEquals("{roto", File(root, "s.json.bad").readText())
    }

    @Test fun `instances get ids that are safe as folders`() {
        val all = Instances(root)
        val a = all.newId("Mi mundo: ¡Súper!")
        assertTrue(a, a.matches(Regex("[a-z0-9.-]+")))
        all.put(Instance(a, "x", "26.4"))
        assertEquals("$a-2", all.newId("Mi mundo: ¡Súper!"))
        assertEquals("instancia", all.newId("../.."))
        all.remove(a)
        assertNull(all[a])
    }
}
