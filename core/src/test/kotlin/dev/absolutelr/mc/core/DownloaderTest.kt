package dev.absolutelr.mc.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class DownloaderTest {
    private val dir = tempDir()

    @Test fun `keeps a file only when its hash matches`() {
        val http = FakeHttp().apply { page("https://x/a", "bueno"); page("https://x/b", "cambiado") }
        Downloader(http, attempts = 1).fetch(listOf(Artifact("https://x/a", File(dir, "s/a"), hash("bueno"), 5)))
        assertEquals("bueno", File(dir, "s/a").readText())
        assertThrows(IOException::class.java) { Downloader(http, attempts = 1).fetch(listOf(Artifact("https://x/b", File(dir, "s/b"), hash("original")))) }
        assertEquals("no queda nada a medias", listOf("a"), File(dir, "s").list()!!.toList())
    }

    @Test fun `a cut download is tried again`() {
        var n = 0
        val http = FakeHttp().apply { page("https://x/a") { (if (n++ == 0) "bue" else "bueno").encodeToByteArray() } }
        Downloader(http, attempts = 2).fetch(listOf(Artifact("https://x/a", File(dir, "a"), hash("bueno"), 5)))
        assertEquals(2, n)
        assertEquals("bueno", File(dir, "a").readText())
    }

    @Test fun `does not ask for what is already there, and repair finds silent damage`() {
        val file = File(dir, "a").apply { writeText("malo!") } // right size, wrong content
        val http = FakeHttp().apply { page("https://x/a", "bueno") }
        val a = listOf(Artifact("https://x/a", file, hash("bueno"), 5))
        Downloader(http).fetch(a)
        assertTrue(http.asked.isEmpty())
        Downloader(http).fetch(a, Downloader.Check.SHA1)
        assertEquals("bueno", file.readText())
    }

    @Test fun `a missing page is not asked for again`() {
        val http = FakeHttp()
        assertThrows(HttpException::class.java) { Downloader(http).fetch(listOf(Artifact("https://x/no", File(dir, "n"), null))) }
        assertEquals(1, http.asked.size)
    }

    @Test fun `cancelling stops and leaves nothing behind`() {
        val http = FakeHttp().apply { page("https://x/a", "bueno") }
        assertThrows(IOException::class.java) { Downloader(http).fetch(listOf(Artifact("https://x/a", File(dir, "c/a"), null)), cancelled = { true }) }
        assertFalse(File(dir, "c/a").exists())
    }

    @Test fun `paths from the network cannot leave the folder`() {
        assertEquals(File(dir, "a/b.jar").absoluteFile, safeChild(dir, "a/b.jar").absoluteFile)
        for (bad in listOf("../x", "a/../../x", "..\\x", "/etc/passwd", "", ".")) assertThrows(bad, IOException::class.java) { safeChild(dir, bad) }
    }

    @Test fun `plain http is refused`() {
        assertThrows(IOException::class.java) { UrlHttp("t").get("http://example.com/x") }
    }
}
