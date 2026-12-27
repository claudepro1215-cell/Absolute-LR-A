package dev.absolutelr.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LitterTest {
    private val root = "/storage/emulated/0"; private val now = 1_800_000_000_000L; private val day = 86_400_000L; private var n = 0L
    private fun f(path: String, size: Long = 1_000_000, days: Long = 10) = Paper(++n, "$root/$path", size, now - days * day)
    private val here = setOf("com.whatsapp", "org.telegram.messenger")
    private fun sort(vararg p: Paper) = Litter.sort(p.toList(), root, { it in here }, now)

    @Test fun eachThing_inItsPlace() {
        val l = sort(
            f("Download/LR-Gaming-v3.apk", 9_000_000), f("Download/juego.xapk", 90_000_000), f("Telegram/Telegram Files/app.APK", 20_000_000), f("Download/video.mp4.crdownload", 5_000_000), f("MIUI/debug_log/bugreport-2026.zip", 30_000_000),
            f("bugreport-diting-2026-12-01.zip", 7_000_000), f("Android/media/com.ya.no.esta/foto.jpg", 100), f("Android/media/com.ya.no.esta/sub/otra.jpg", 200),
        )
        assertEquals(listOf("juego.xapk", "app.APK", "LR-Gaming-v3.apk"), l.filter { it.kind == Litter.INSTALLER }.map { it.name }) // the biggest first
        assertEquals(listOf("video.mp4.crdownload"), l.filter { it.kind == Litter.HALF }.map { it.name })
        assertEquals(2, l.count { it.kind == Litter.REPORT })
        val gone = l.single { it.kind == Litter.ORPHAN }; assertEquals("com.ya.no.esta", gone.name); assertEquals(300, gone.size); assertEquals(2, gone.papers.size); assertEquals("Android › media", gone.where)
        assertEquals("Telegram › Telegram Files", l.first { it.name == "app.APK" }.where); assertEquals("Memoria interna", l.first { it.name.startsWith("bugreport-diting") }.where)
    }

    @Test fun whatIsOfSomebody_isNeverHere() {
        assertTrue(sort(
            f("DCIM/Camera/IMG_1.jpg"), f("Movies/vlog.mp4"), f("Documents/tesis.pdf"), f("Download/planos.zip"), f("Download/notas.txt"), f("Download/apk"), // it is called like that and has no extension
            f("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/app.apk"), f("Android/media/com.whatsapp/WhatsApp/.trash/x.tmp"), // of an app that is here
            f("Android/data/com.otra/files/x.apk"), f("Android/obb/com.otra/main.obb"), f("Android/media/suelto.txt"), f("Android/media/.nomedia"),
            f("Musica/tema.tmp"), f("x.tmp"), // it is not where downloads land
            f("Download/en-curso.crdownload", days = 1), f("Download/.trashed-1800000000-viejo.apk"), f("Download/.pending-1800000000-nuevo.apk"),
        ).isEmpty())
        assertTrue("fuera de la memoria compartida", Litter.sort(listOf(Paper(1, "/data/app/x.apk", 1, 0), Paper(2, "/storage/emulated/01/x.apk", 1, 0)), root, { false }, now).isEmpty())
    }

    @Test fun theSameFile_isCountedOnce() { val p = f("Download/a.apk", 50); assertEquals(1, sort(p, p.copy()).size) }

    @Test fun whatAnInstallerIsWorth() {
        assertEquals("Ya instalada, la misma versión", Litter.worth("a.b", 5, 5)); assertEquals("Más vieja que la que tenés", Litter.worth("a.b", 4, 5)); assertEquals("Más nueva que la que tenés", Litter.worth("a.b", 6, 5))
        assertEquals("Esa app no está instalada", Litter.worth("a.b", 6, null)); assertEquals("No se pudo leer: puede estar incompleto", Litter.worth(null, 0, null))
    }

    @Test fun theBin_isReadBack() {
        val b = Binned(7, "raro\tnombre\n.apk", 123, 456); assertEquals(b.copy(name = "raro nombre .apk"), Binned.read(b.write())); assertNull(Binned.read("7\t1")); assertNull(Binned.read("x\t1\t2\ta"))
    }

    @Test fun theDoctor_onlySpeaksIfItIsWorthIt() {
        assertTrue(Doctor.look(Facts(0, litter = 9 to 120L)).findings.isEmpty()); assertTrue(Doctor.look(Facts(0)).checks.single { it.title == "Archivos que quedaron" }.missing != null)
        val x = Doctor.look(Facts(0, litter = 9 to 1_536L)).findings.single(); assertEquals("store.litter", x.id); assertTrue(x.evidence.startsWith("9 archivos")); assertTrue(x.title, "1,5 GB" in x.title); assertEquals(Grade.INFO, x.grade)
    }

    @Test fun threeWaysOfMoving() {
        assertEquals(Motion.FAST, Motion.of(0.5f, 0.5f, 1f)); assertEquals(Motion.EVEN, Motion.of(0.75f, 0.75f, 1f)); assertEquals(Motion.SMOOTH, Motion.of(1f, 1f, 1f)); assertNull(Motion.of(0f, 0.5f, 1f)); assertNull(Motion.of(null, 1f, 1f))
        // the profiles and the three ways say the same, so choosing one of them does not fight with a profile
        fun of(p: Profile) = Motion.of(p.wishes.first { it.setting == "flow.window" }.value.toFloat(), p.wishes.first { it.setting == "flow.transition" }.value.toFloat(), p.wishes.firstOrNull { it.setting == "flow.animator" }?.value?.toFloat() ?: 1f) // MAX leaves it as the person has it
        assertEquals(Motion.FAST, of(Profiles.MAX)); assertEquals(Motion.EVEN, of(Profiles.BALANCED)); assertTrue(Motion.entries.all { m -> m.scales.keys.all { it in Profiles.levers } })
        // measured: under 1× the apps took longer to open. No way of moving and no profile that LR makes asks for it
        assertTrue(Motion.entries.all { it.animator.toFloat() == 1f }); assertTrue(Profiles.made.flatMap { it.wishes }.none { it.setting == "flow.animator" && it.value.toFloat() < 1f })
    }
}
