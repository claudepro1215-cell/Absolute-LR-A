package dev.absolutelr.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {
    private val full = Backup(
        LauncherSettings(gridColumns = 5, eco = EcoStyle.ROWS, backdrop = Backdrop.BLACK, showLabels = false),
        HomeLayout(grid = listOf(HomeItem.App("com.x/.Main#0"), HomeItem.Folder("f1", "Fotos | Ñandú = 1", listOf("p/.A#0", "q/.B#0"))), dock = listOf("d/.D#0"), floating = listOf("e/.E#0")),
        Organization().addSection("s1", "Facultad").moveToSection("com.x/.Main#0", "s1").setHidden("h/.H#0", true),
        Usage().launched("com.x/.Main#0").searched("mapas"),
        listOf(SettingsSnapshot(5L, "Mi configuración", LauncherSettings(gridColumns = 3))),
        mapOf("ab.webp" to "UklGR-_x", "cd.webp" to "AAAA"),
    )

    @Test fun everythingComesBackAsItWas() = assertEquals(full, Backup.decode(full.encode()))
    @Test fun aFileThatWentThroughAnotherProgram() = assertEquals(full, Backup.decode("\uFEFF" + full.encode().replace("\n", "\r\n")))
    @Test fun anEmptyLauncherToo() = Backup(LauncherSettings(), HomeLayout(), Organization(), Usage()).let { assertEquals(it, Backup.decode(it.encode())) }
    @Test fun oneFromBeforeTheFreeDesktop() { val old = full.encode().lines().filterNot { it.startsWith("imagenes=") }.joinToString("\n"); assertEquals(full.copy(pictures = emptyMap()), Backup.decode(old)) }
    @Test fun whatIsNotOne() { for (t in listOf("", "hola", "%PDF-1.4", "LR Launcher · copia 1", full.encode().substringBefore("uso="), full.encode().replace("inicio=", "inicio=%"))) assertNull(t.take(30), Backup.decode(t)) }
}
