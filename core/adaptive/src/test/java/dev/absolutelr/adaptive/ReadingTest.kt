package dev.absolutelr.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** What a real Android 15 answered (tools/emulator/sonda_optimizer.py), and what each reader understands of it. */
class ReadingTest {
    private fun real(name: String) = javaClass.getResource("/android15/$name.txt")!!.readText()

    @Test fun memory_partsAddUp() {
        val m = MemoryMap.parse(real("proc_meminfo"))
        assertEquals(3_497_828L, m.total); assertEquals(1_462_536L, m.available)
        assertEquals(m.total, m.free + m.recoverable + m.apps + m.system)
        assertEquals(2_623_364L - 2_040_708L, m.swapUsed)
        assertTrue(m.apps > 1_000_000 && m.system > 0)
    }

    @Test fun memory_nothingToRead() { val m = MemoryMap.parse(null); assertFalse(m.known); assertEquals(0L, m.recoverable); assertEquals(Room.NORMAL, room(0, 0, 0, false)) }

    @Test fun room_ofAPhoneOf8GB() {
        val total = 7_600_000L; val limit = 221_184L
        assertEquals(Room.WIDE, room(3_100_000, total, limit, false)); assertEquals(Room.NORMAL, room(1_700_000, total, limit, false))
        assertEquals(Room.TIGHT, room(900_000, total, limit, false)); assertEquals(Room.LOW, room(250_000, total, limit, false)); assertEquals(Room.LOW, room(3_000_000, total, limit, true))
    }

    @Test fun churn_perMinute_andNotAcrossARestart() {
        val a = Churn.parse(real("proc_vmstat")); assertTrue(a.getValue("pswpin") >= 0 && a.size > 100)
        val b = a.toMutableMap().apply { put("pswpin", a.getValue("pswpin") + 500); put("pgfault", a.getValue("pgfault") + 1) }
        assertEquals(1000L, Churn.between(a, b, 30_000)!!.back); assertNull(Churn.between(b, a, 30_000)); assertNull(Churn.between(a, b, 10))
    }

    @Test fun exits_realOnes() {
        val zone = ZoneId.of("UTC"); val all = Exit.parse(real("exit_info_despues"), zone)
        assertTrue(all.size >= 15); assertTrue(all.zipWithNext().all { (a, b) -> a.at >= b.at })
        val mine = all.filter { it.by == Ender.LR }
        assertTrue(mine.any { it.pkg == "com.google.android.apps.wellbeing" && it.said == "kill background" })
        assertEquals(Ender.ITSELF, all.first { it.process == "WebViewLoader-x86_64" }.by)
        assertEquals("2026-12-27T07:15:35.759Z", java.time.Instant.ofEpochMilli(all.first { it.pkg == "com.google.android.apps.wellbeing" }.at).toString())
        assertTrue(all.none { it.pkg.isEmpty() || it.process.isEmpty() })
    }

    @Test fun exits_wordsOfXiaomi() {
        // as they were seen in phones with HyperOS, and as Xiaomi explains them to developers
        assertEquals(Ender.CLEANER, Exit.who(13, 0, "SwipeUpClean")); assertEquals(Ender.CLEANER, Exit.who(10, 21, "[FORCE STOP] stop com.foo due to SwipeUpClean"))
        assertEquals(Ender.CLEANER, Exit.who(13, 0, "OneKeyClean")); assertEquals(Ender.XIAOMI, Exit.who(13, 0, "AutoPowerKill")); assertEquals(Ender.XIAOMI, Exit.who(13, 0, "AutoThermalKill"))
        assertEquals(Ender.MEMORY, Exit.who(3, 0, "")); assertEquals(Ender.QUOTA, Exit.who(13, 2, "too many cached")); assertEquals(Ender.QUOTA, Exit.who(13, 3, "empty #17"))
        assertEquals(Ender.PERSON, Exit.who(10, 21, "stop com.foo due to from pid 1")); assertEquals(Ender.STUCK, Exit.who(6, 0, "")); assertEquals(Ender.FAULT, Exit.who(4, 0, "crash"))
    }

    @Test fun reloads_countAppsAndNotProcesses() {
        fun x(pkg: String, at: Long, imp: Int = 400, reason: Int = 3) = Exit(pkg, pkg, at, reason, 0, imp, "")
        val r = Reloads(listOf(x("a", 100_000), x("a", 100_900), x("a", 500_000), x("b", 100_000), x("c", 100_000, imp = 100), x("d", 10), x("e", 200_000, reason = 6)), 50_000)
        assertEquals(3, r.memory.size); assertEquals("a" to 2, r.most.first())
    }

    @Test fun services() {
        val all = Services.parse(real("activity_services"))
        assertEquals(6, all.size)
        val j = all.first(); assertEquals("com.google.android.apps.messaging", j.pkg); assertEquals("com.google.android.ims.service.JibeService", j.name); assertEquals("com.google.android.apps.messaging:rcs", j.process)
        assertTrue(j.asked); assertFalse(j.front); assertEquals(94L, j.age)
        assertTrue(all.any { it.pkg == "com.google.android.gms" && it.name == "com.google.android.gms.nearby.sharing.ReceiveSurfaceService" })
        val f = Services.parse("  * ServiceRecord{9b u0 com.spotify.music/.MusicService c:com.spotify.music}\n    createTime=-1h2m3s4ms startingBgTimeout=--\n    isForeground=true foregroundId=8 types=0x00000002 foregroundNoti=Notification()\n").single()
        assertTrue(f.front); assertEquals(2, f.types); assertEquals("com.spotify.music.MusicService", f.name); assertEquals(3723L, f.age)
    }

    @Test fun spans() { assertEquals(94L, Services.span("-1m34s753ms")); assertEquals(0L, Services.span("-753ms")); assertEquals(93_784L, Services.span("-1d2h3m4s5ms")); assertNull(Services.span("--")) }

    @Test fun prepared() {
        val all = Dexopt.parse(real("dexopt")); assertTrue(all.size > 15)
        assertTrue(all.first { it.pkg == "com.google.android.youtube" }.raw); assertTrue(all.none { it.status == "unknown" })
        assertFalse(Prepared("a", "speed-profile", "bg-dexopt").raw); assertFalse(Prepared("a", "speed", "cmdline").raw)
        assertEquals(all.size, all.map { it.pkg }.distinct().size)
    }

    @Test fun standby() { val b = Standby.parse(real("standby")); assertEquals(10, b["com.google.android.youtube"]); assertTrue(b.size > 200); assertEquals("Restringida", Standby.name(45)) }

    @Test fun batteryUse() {
        val (capacity, all) = BatteryUse.parse(real("battery_usage"))
        assertEquals(3000, capacity); assertTrue(all.size > 30); assertEquals(1000, all.first().uid)
        val g = all.first { it.uid == 10143 }; assertEquals(0.000514f, g.mah, 1e-6f); assertEquals(0.000509f, g.behind, 1e-6f); assertEquals(1_010_005, BatteryUse.uid("u10a5"))
    }

    @Test fun frames() { val f = Frames.parse(real("gfxinfo"))!!; assertEquals(173, f.total); assertEquals(160, f.late); assertEquals(150, f.median); assertEquals(350, f.p95); assertNull(Frames.parse("Total frames rendered: 0\nJanky frames: 0 (0.00%)")) }

    @Test fun packed() {
        val a = Packed.parse(real("meminfo_c"))!!; assertEquals(210_332L, a.takes); assertEquals(2_623_364L - 2_003_588L, a.holds); assertEquals(2.9f, a.ratio, 0.1f)
        val b = Packed.parse(real("meminfo_final"))!!; assertEquals(209_292L, b.takes); assertEquals(605_696L, b.holds)
    }

    @Test fun sensors() {
        val s = Sensor.parse(real("thermalservice")).single(); assertEquals(30.8f, s.celsius, 0.01f); assertEquals("Carcasa", s.what); assertEquals(48f, s.severe!!, 0.01f)
        assertTrue(Sensor.parse("Temperature{mValue=0.0, mType=0, mName=off, mStatus=0}").isEmpty())
    }

    @Test fun keeper() { val k = Keeper.parse(real("activity_settings")); assertEquals(true, k.freezer); assertEquals(true, k.compaction); assertEquals(32, k.waiting); assertNull(Keeper.parse("").freezer) }
    @Test fun opening() { assertEquals(1603, Opening.parse("Status: ok\nLaunchState: COLD\nTotalTime: 1603\nWaitTime: 1616")!!.ms); assertNull(Opening.parse("Error type 3")) }

    @Test fun cpu_threeWays() {
        val s = StatMeter(); assertNull(s.push(real("proc_stat"))); val l = s.push("cpu  9157 7359 13555 6820 1154 833 496 10372 0 0\ncpu0 2651 1819 3383 1594 189 271 28 2470 0 0\ncpu1 1687 2113 3095 2206 437 152 168 2631 0 0")!!
        assertEquals(25f, l.total, 0.1f); assertEquals(100f, l.cores[0], 0.1f); assertEquals(0f, l.cores[1], 0.1f)
        val i = IdleMeter(); assertNull(i.push(longArrayOf(0, 0), longArrayOf(0, 0), 0)); val k = i.push(longArrayOf(1_000_000, 250_000), longArrayOf(9, 9), 1_000_000)!!; assertEquals(37.5f, k.total, 0.1f); assertEquals(75f, k.cores[1], 0.1f)
        assertNull(i.push(longArrayOf(1), longArrayOf(1), 9_000_000))
        val a = Speeds.parse("300000 100\n1200000 0\n2000000 0")!!; val b = Speeds.parse("300000 150\n1200000 0\n2000000 50")!!
        assertEquals((300 + 2000) / 2f / 2000, b.since(a)!!.effort, 0.01f); assertEquals(0.5f, b.since(a)!!.thirds()[2], 0.01f); assertNull(a.since(a))
    }

    /** A core that sleeps for eight seconds in a row writes nothing down until it wakes up. It is not busy, and the sleep must not be counted twice. */
    @Test fun a_core_that_sleeps_is_not_a_core_that_works() {
        // the second core is the one that asks: it rests for a moment between one question and the next, and always writes something down
        val m = IdleMeter(); val s = 1_000_000L; var n = 0L
        fun first(rest: Long, count: Long, at: Long, fast: Boolean = false) = m.push(longArrayOf(rest, 0), longArrayOf(count, ++n), at) { fast }?.cores?.get(0)
        assertNull(first(0, 1, 0))
        assertEquals(0f, first(0, 1, 2 * s)!!, 0f); assertEquals(0f, first(0, 1, 4 * s)!!, 0f)
        // it woke up at 5 s, after five of rest, and has worked since then: four were already counted
        assertEquals(50f, first(5 * s, 2, 6 * s)!!, 0.1f)
        // the same silence, with its group at full speed, is work
        assertEquals(100f, first(5 * s, 2, 8 * s, true)!!, 0f)
        assertEquals(75f, first(5 * s + s / 2, 3, 10 * s)!!, 0.1f)
    }

    /** Android on a virtual machine has the files and never writes in them: that is not a phone at rest. */
    @Test fun a_table_that_nobody_fills_in_is_not_a_reading() { val m = IdleMeter(); for (i in 0..5) assertNull(m.push(longArrayOf(0, 0), longArrayOf(0, 0), i * 2_000_000L)) }

    @Test fun census() {
        val a = Census.parse("1000\t100\n10\t10123\t0\t200000\t0\t500\t77\tcom.foo\n11\t10123\t905\t50000\t90000\t10\t80\tcom.foo:remote\n12\t0\t-1000\t9000\t0\t5\t1\t/system/bin/logd\nbroken line\n13\t10200\t930\t70000\t1000\t1\t99\tcom.bar")!!
        val b = Census.parse("3000\t100\n10\t10123\t0\t210000\t0\t600\t77\tcom.foo\n11\t10123\t905\t50000\t90000\t10\t81\tcom.foo:remote\n13\t10200\t930\t70000\t1000\t1\t99\tcom.bar")!!
        assertEquals(4, a.all.size)
        val apps = b.apps(a) { p -> Census.named(p.name).takeIf { '.' in it && '/' !in it } }
        assertEquals(listOf("com.foo", "com.bar"), apps.map { it.pkg }); val foo = apps.first()
        assertEquals(350_000L, foo.own); assertEquals(Weight.FRONT, foo.weight); assertFalse(foo.idle); assertEquals(50f, foo.cpu!!, 0.1f) // the second one is another process with the same number
        assertTrue(apps.last().idle); assertNull(Census.parse("")); assertNotNull(b.load(b.all[0], a))
    }

    /** Chrome waiting: its mould is a process of Android that never ends, and the bridge of LR runs as ADB. Neither says what the app is doing. */
    @Test fun an_app_weighs_what_it_does() {
        val c = Census.parse("1000\t100\n20\t10150\t905\t90000\t60000\t0\t1\tcom.android.chrome\n21\t10150\t-1000\t9000\t3000\t0\t1\tcom.android.chrome_zygote\n22\t99001\t915\t40000\t9000\t0\t1\tcom.android.chrome:sandboxed\n30\t10160\t0\t60000\t0\t0\t1\tdev.absolutelr.optimizer\n31\t2000\t-1000\t9000\t0\t0\t1\tdev.absolutelr.optimizer:link\n40\t1000\t-900\t200000\t0\t0\t1\tsystem_server")!!
        val a = c.apps { p -> Census.named(p.name).removeSuffix("_zygote") }.associateBy { it.pkg }
        assertEquals(Weight.READY, a["com.android.chrome"]!!.weight); assertTrue(a["com.android.chrome"]!!.idle); assertEquals(3, a["com.android.chrome"]!!.procs.size); assertEquals(211_000L, a["com.android.chrome"]!!.own); assertEquals(130_000L, a["com.android.chrome"]!!.loose)
        assertEquals(Weight.FRONT, a["dev.absolutelr.optimizer"]!!.weight); assertEquals(Weight.CORE, a["system_server"]!!.weight)
    }

    @Test fun weights() { assertEquals(Weight.CORE, Weight.of(-800)); assertEquals(Weight.WORKING, Weight.of(500)); assertEquals(Weight.WORKING, Weight.of(800)); assertEquals(Weight.HOME, Weight.of(600)); assertEquals(Weight.RECENT, Weight.of(700)); assertEquals(Weight.READY, Weight.of(999)); assertEquals(Weight.FELT, Weight.of(225)) }

    @Test fun aSpeedOfZero_isNotASpeed() { assertNull(Speeds.parse("0 121\n0 4000")); assertNull(Speeds.parse("1 90210\n2 12")); assertNull(Speeds.parse("")); assertEquals(1, Speeds.parse("300000 10")!!.mhz.size) }
}
