package dev.absolutelr.gaming

import dev.absolutelr.gaming.link.Orders
import dev.absolutelr.gaming.memory.*
import dev.absolutelr.gaming.profile.Sweep
import org.junit.Assert.*
import org.junit.Test

class MemoryTest {
    private fun app(pkg: String, adj: Int, mb: Int, cpu: Float? = null) = AppLoad(pkg, listOf(Proc(pkg.hashCode() and 0xFFFF, 10_100, adj, mb * 1024L, 0, 0, 1, pkg)), cpu)
    private val phone = listOf(app("com.game", 0, 2400), app("com.whatsapp", 900, 260), app("com.discord", 920, 340), app("com.spotify.music", 200, 210), app("com.shop", 905, 420), app("com.maps", 600 - 100, 310), app("com.tiny", 950, 9), app("com.news", 940, 90), app("com.launcher", 600, 200), app("com.keyboard", 100, 120))
    private val vital = setOf("com.keyboard")
    private fun run(s: Sweep, protected: Set<String> = emptySet(), free: Long = 900_000, stubborn: Set<String> = emptySet()) = Roster.victims(Roster.choose(phone, s, "com.game", { it in vital }, protected) { it in stubborn }, s, free, 8_000_000).map { it.pkg }

    @Test fun aProtectedAppIsNeverClosedWhateverTheMode() {
        val mine = setOf("com.whatsapp", "com.discord")
        for (s in Sweep.entries) for (free in listOf(0L, 500_000L, 7_000_000L)) assertTrue("$s con $free", run(s, mine, free).none { it in mine })
        assertEquals("y se dice por qué", Spare.PROTECTED, Roster.choose(phone, Sweep.RELENTLESS, "com.game", { false }, mine).first { it.app.pkg == "com.whatsapp" }.spare)
    }

    @Test fun neitherTheGameNorThePhoneNorWhatCanBeHeard() { for (s in Sweep.entries) assertTrue("$s", run(s, free = 0).none { it in setOf("com.game", "com.keyboard", "com.launcher", "com.spotify.music") }) }

    @Test fun eachLevelGoesFurther() {
        assertEquals(emptyList<String>(), run(Sweep.NONE))
        assertEquals("con lugar de sobra no se cierra nada", emptyList<String>(), run(Sweep.SHORT, free = 4_000_000))
        assertEquals("solo lo que hace falta, empezando por lo más pesado", listOf("com.discord", "com.shop", "com.whatsapp").sorted(), run(Sweep.SHORT).sorted())
        assertEquals(setOf("com.discord", "com.shop", "com.whatsapp"), run(Sweep.HEAVY).toSet())
        assertEquals(setOf("com.discord", "com.shop", "com.whatsapp", "com.news"), run(Sweep.ALL).toSet())
        assertEquals("solo Extreme llega a lo que tiene un servicio andando", setOf("com.discord", "com.shop", "com.whatsapp", "com.news", "com.maps"), run(Sweep.RELENTLESS).toSet())
    }

    @Test fun whatComesBackByItselfIsLeftAlone() { assertFalse("com.shop" in run(Sweep.ALL, stubborn = setOf("com.shop"))) }

    @Test fun looksAgainOnlyIfRoomIsMissing() {
        assertFalse(Roster.again(Sweep.NONE, 0, 8_000)); assertFalse(Roster.again(Sweep.ALL, 2_000, 8_000)); assertTrue(Roster.again(Sweep.ALL, 800, 8_000)); assertTrue(Roster.again(Sweep.RELENTLESS, 1_900, 8_000)); assertFalse(Roster.again(Sweep.RELENTLESS, 3_000, 8_000))
    }

    @Test fun readsWhatRuns() {
        val a = Census.parse("1000\t100\n10\t10100\t900\t51200\t1024\t50\t7\tcom.a\n11\t10100\t0\t1024\t0\t10\t8\tcom.a:push\nroto\n12\t10101\t-800\t10\t0\t0\t9\tsystem")!!
        val b = Census.parse("3000\t100\n10\t10100\t900\t51200\t1024\t150\t7\tcom.a\n11\t10100\t0\t1024\t0\t30\t99\tcom.a:push")!!
        assertEquals(3, a.all.size); assertNull(Census.parse("")); assertNull(Census.parse("x\ty"))
        val l = b.apps(a) { if (it.uid == 10100) "com.a" else null }.single()
        assertEquals("la app vale por su proceso más importante", 0, l.adj); assertFalse(l.idle); assertEquals(53_248, l.own); assertEquals("un proceso que renació no cuenta", 50f, l.cpu!!, 0.1f)
    }

    @Test fun hyperOsLocks() {
        assertEquals(setOf("com.whatsapp", "com.discord"), HyperLocks.parse("""[{"u":-100,"pkgs":["com.other"]},{"u":0,"pkgs":["com.whatsapp","com.discord"]}]"""))
        for (t in listOf(null, "", "null", "{", "[3]")) assertTrue("$t", HyperLocks.parse(t).isEmpty())
    }

    private fun ok(s: String) = Orders.accepts(s.split(' '))

    @Test fun whatTheLinkAgreesToDo() {
        for (s in listOf(
            "am kill --user 0 com.shop", "am stop-app --user 0 com.shop", "cmd game mode performance com.game", "cmd game set --downscale 0.80 --fps 0 com.game", "cmd game set --mode 2 --downscale disable --fps 60 com.game", "cmd game list-modes com.game", "settings put system peak_refresh_rate 120", "settings get system locked_apps",
            "settings put global low_power 0", "cmd appops set --user 0 com.shop RUN_ANY_IN_BACKGROUND ignore", "cmd appops set --user 0 com.shop RUN_ANY_IN_BACKGROUND default", "cmd wifi set-scan-always-available disabled", "cmd package compile -m speed -f com.game", "cmd package compile --reset com.game", "cmd power set-fixed-performance-mode-enabled true",
            "setprop ${Orders.FREE_RATE} true", "getprop ro.gfx.angle.supported", "input keyevent 120", "pidof com.game",
            """settings put system expert_data {"color_gamut":2,"color_saturation":-8,"gamma":220}""",
        )) assertTrue(s, ok(s))
    }

    @Test fun whatItRefuses() {
        for (s in listOf(
            "am kill-all", "am force-stop com.shop", "am kill --user 0 com.android.systemui", "am stop-app --user 0 com.google.android.gms", "am kill --user 0 dev.absolutelr.launcher", "am kill --user 0 moe.shizuku.privileged.api", "cmd appops set --user 0 com.miui.securitycenter RUN_ANY_IN_BACKGROUND ignore", "cmd appops set --user 0 com.shop CAMERA ignore",
            "cmd thermalservice override-status 0", "setprop debug.otra.cosa 1", "settings put secure default_input_method x", "settings put global adb_enabled 0", "settings put system locked_apps x", "sh -c ls", "pm uninstall com.shop", "input tap 1 1", "cmd package compile -m speed -a", "dumpsys meminfo", "dumpsys wifi", "cmd game mode performance com.game;reboot", "reboot", "",
            """settings put system expert_data {"a":"$(x)"}""",
        )) assertFalse(s, ok(s))
    }
}
