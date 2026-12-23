package dev.absolutelr.gaming

import dev.absolutelr.gaming.perf.*
import org.junit.Assert.*
import org.junit.Test

class PerfTest {
    private val ms = 1_000_000L

    @Test fun latencyKeepsOnlyFramesThatReachedTheScreen() {
        val d = Latency.parse("8333333\n0\t0\t0\n100\t200\t150\n300\t9223372036854775807\t310\n250\t400\t260\n")!!
        assertEquals(8333333L, d.refreshNs)
        assertArrayEquals(longArrayOf(200, 400), d.presents)
        assertNull(Latency.parse("Unknown option"))
        assertNull(Latency.parse(""))
    }

    @Test fun layerNamesOfSeveralAndroidVersions() {
        val list = """
            Background for SurfaceView[com.game/com.game.Main]#90
            com.game/com.game.Main#88
            SurfaceView[com.game/com.game.Main](BLAST)#91
            RequestedLayerState{SurfaceView[com.game/com.game.Main]@2(BLAST)#120 parentId=119 relativeParentId=4294967295 isMirror=0}
            ActivityRecord{abc u0 com.game/.Main}#80
            com.gamelauncher/com.gamelauncher.Home#12
            Splash Screen com.game#13
        """.trimIndent()
        assertEquals(listOf("SurfaceView[com.game/com.game.Main](BLAST)#91", "SurfaceView[com.game/com.game.Main]@2(BLAST)#120", "com.game/com.game.Main#88"), Latency.candidates(list, "com.game"))
    }

    @Test fun picksTheLayerThatMoves() {
        val old = Latency.Dump(1, LongArray(128) { it * 8 * ms })
        val now = Latency.Dump(1, LongArray(60) { 90_000 * ms + it * 16 * ms })
        assertEquals("b", Latency.liveliest(mapOf("a" to old, "b" to now, "c" to Latency.Dump(1, LongArray(0)))))
    }

    @Test fun overlappingWindowsCountEachFrameOnce() {
        val m = FrameMeter()
        val all = LongArray(240) { 1_000 * ms + it * 1_000_000_000L / 120 }
        var frames = 0
        var fps = 0f
        for (end in 60..240 step 60) {
            val w = all.copyOfRange(maxOf(0, end - 128), end)
            val p = m.push(w, w.last())
            frames += p.frames.size
            fps = p.fps ?: 0f
        }
        assertEquals(239, frames)
        assertEquals(120f, fps, 0.5f)
    }

    @Test fun aStillPictureIsZeroNotTheLastValue() {
        val m = FrameMeter()
        assertNull(m.push(LongArray(0), 5_000 * ms).fps)
        m.push(LongArray(30) { it * 16 * ms + 1 }, 480 * ms)
        assertEquals(0f, m.push(LongArray(0), 3_000 * ms).fps!!, 0f)
    }

    @Test fun histogramStatistics() {
        val h = FrameHistogram()
        repeat(990) { h.add(16.6f) }
        repeat(10) { h.add(50f) }
        h.add(4_000f) // a pause, ignored
        assertEquals(1000, h.count)
        assertEquals(16.6f, h.quantile(0.5f)!!, 0.2f)
        assertEquals(20f, h.low()!!, 0.2f)
        assertEquals(0.97f, h.steadiness()!!, 0.01f)
        assertNull(FrameHistogram().low())
        val slow = FrameHistogram().apply { repeat(200) { add(250f) } }
        assertEquals("a game at 4 FPS cannot have a 1 % of 8", 4f, slow.low()!!, 0.01f)
        assertEquals(250f, slow.quantile(0.5f)!!, 0.01f)
    }

    @Test fun cpuLoadNeedsTwoReadings() {
        val c = CpuLoad()
        assertNull(c.push("cpu  100 0 0 100 0 0 0 0 0 0\ncpu0 50 0 0 50 0 0 0 0\nintr 1"))
        val l = c.push("cpu  175 0 0 125 0 0 0 0 0 0\ncpu0 140 0 0 60 0 0 0 0\nintr 1")!!
        assertEquals(75f, l.total, 0.01f)
        assertEquals(90f, l.peak, 0.01f)
    }

    @Test fun thermalServicePrefersTheHalNow() {
        val t = ThermalDump.parse("""
            Cached temperatures:
            	Temperature{mValue=30.0, mType=0, mName=CPU0, mStatus=0}
            Current temperatures from HAL:
            	Temperature{mValue=61.2, mType=0, mName=CPU0, mStatus=0}
            	Temperature{mValue=64.8, mType=0, mName=CPU7, mStatus=0}
            	Temperature{mValue=58.0, mType=1, mName=GPU0, mStatus=0}
            	Temperature{mValue=0.0, mType=3, mName=skin-off, mStatus=0}
            	Temperature{mValue=39.5, mType=3, mName=skin, mStatus=0}
            Current cooling devices from HAL:
        """.trimIndent())!!
        assertEquals(64.8f, t.cpu!!, 0f); assertEquals(58f, t.gpu!!, 0f); assertEquals(39.5f, t.skin!!, 0f); assertNull(t.battery)
        assertNull(ThermalDump.parse("Thermal Status: 0"))
    }

    @Test fun adrenoAndGameModes() {
        assertEquals(61f, Adreno.percent("61 %")!!, 0f)
        assertNull(Adreno.percent("Permission denied"))
        assertEquals(25f, Adreno.ratio("250 1000")!!, 0f)
        val s = GameModes.parse("com.game current mode: standard, available game modes: [standard,performance,custom]")
        assertEquals("standard", s.current); assertTrue("performance" in s.available); assertFalse("battery" in s.available)
    }

    @Test fun doesNotTalkAboutAGpuItCouldNotSee() {
        val b = Analysis.bottleneck(track(60) { mapOf(Metric.FPS to 41f + it % 9, Metric.CPU_PEAK to 99f) })
        assertEquals(Limit.CPU, b.limit); assertTrue(b.detail, b.detail.contains("Sin datos de la GPU"))
    }

    private fun track(n: Int, f: (Int) -> Map<Metric, Float>) = Track(4).apply { repeat(n) { add(f(it)) } }

    @Test fun findsADropAndItsCause() {
        val t = track(120) { i -> val bad = i in 60..64; mapOf(Metric.FPS to if (bad) 31f else 60f, Metric.GPU to if (bad) 98f else 70f, Metric.CPU_PEAK to 60f) }
        val d = Analysis.drops(t)
        assertEquals(1, d.size)
        assertEquals(60, d[0].start); assertEquals(65, d[0].end); assertEquals(31f, d[0].worst, 0f); assertEquals(Cause.GPU, d[0].cause)
    }

    @Test fun pausesAreNotDrops() {
        val t = track(120) { i -> mapOf(Metric.FPS to if (i in 40..70) 0f else 60f) }
        assertTrue(Analysis.drops(t).isEmpty())
    }

    @Test fun withoutDataItDoesNotGuess() {
        val t = track(120) { i -> mapOf(Metric.FPS to if (i % 40 in 20..23) 25f else 55f + (i % 7)) }
        assertTrue(Analysis.drops(t).all { it.cause == Cause.UNKNOWN })
        assertEquals(Limit.UNKNOWN, Analysis.bottleneck(t).limit)
        assertEquals(Limit.UNKNOWN, Analysis.bottleneck(track(5) { mapOf(Metric.FPS to 60f) }).limit)
    }

    @Test fun recognisesACapAndHeat() {
        assertEquals(Limit.CAP, Analysis.bottleneck(track(100) { mapOf(Metric.FPS to 59.8f, Metric.GPU to 55f, Metric.CPU_PEAK to 95f) }).limit)
        val hot = track(100) { i -> mapOf(Metric.FPS to if (i > 50) 38f else 58f, Metric.GPU to 90f, Metric.THERMAL to if (i > 50) 3f else 0f) }
        assertEquals(Limit.HEAT, Analysis.bottleneck(hot).limit)
        val adv = Analysis.advice(hot, FrameHistogram(), emptyList(), Analysis.bottleneck(hot))
        assertEquals(45, adv.first { it.cap != null }.cap)
    }

    @Test fun clockFallingWithWorkPendingIsHeat() {
        val t = track(100) { i -> val b = i in 60..70; mapOf(Metric.FPS to if (b) 35f else 60f, Metric.GPU to 96f, Metric.GPU_MHZ to if (b) 500f else 900f, Metric.T_GPU to 82f) }
        assertEquals(Cause.HEAT, Analysis.drops(t).single().cause)
    }

    @Test fun smallDifferencesAreNotConclusive() {
        val a = Summary(60f, 50f, 61f, 48f, 0.95f, 16.6f, 21f, 2, 40f, Metric.T_SKIN, 5, 4f)
        val r = Compare.rows(a, a.copy(avgFps = 61f, lowFps = 55f, maxTemp = 36f, maxTempFrom = Metric.T_BATTERY))
        assertEquals(Compare.Verdict.EVEN, r[0].verdict)
        assertEquals(Compare.Verdict.BETTER, r[1].verdict)
        assertEquals(Compare.Verdict.NO_DATA, r[5].verdict)
    }

    // The texts below are what a real Android 15 answered (docs/LR-AI.md), shortened.

    @Test fun `every published sensor, with its limits`() {
        val l = ThermalSensors.parse("""Thermal Status: 0
Cached temperatures:
	Temperature{mValue=30.8, mType=3, mName=test temperature sensor, mStatus=0}
HAL Ready: true
Current temperatures from HAL:
	Temperature{mValue=31.8, mType=3, mName=test temperature sensor, mStatus=0}
	Temperature{mValue=54.1, mType=0, mName=CPU0, mStatus=0}
Current cooling devices from HAL:
	CoolingDevice{mValue=100, mType=0, mName=test cooling device}
Temperature static thresholds from HAL:
	TemperatureThreshold{mType=3, mName=test temperature sensor, mHotThrottlingThresholds=[NaN, NaN, NaN, 48.0, NaN, NaN, 60.0], mColdThrottlingThresholds=[NaN, NaN, NaN, NaN, NaN, NaN, NaN]}""")
        assertEquals(2, l.size)
        assertEquals(31.8f, l[0].value, 0.01f); assertEquals("Carcasa", l[0].what); assertEquals(48f, l[0].severe!!, 0f)
        assertEquals("CPU", l[1].what); assertEquals(null, l[1].severe)
    }

    @Test fun `the size of the picture and who joins it`() {
        val name = "SurfaceView[dev.absolutelr.testgame/dev.absolutelr.testgame.GameActivity](BLAST)#153"
        val text = """  - Output Layer 0x1(Wallpaper#9)
      forceClientComposition=false displayFrame=[0 0 1080 2400] sourceCrop=[0.000000 0.000000 1080.000000 2400.000000]
      hwc: layer=0x01 composition=CLIENT (1)
  - Output Layer 0x71245b93e220($name)
        Region visibleRegion (this=0x71245b93e238, count=1)
      forceClientComposition=false clearClientTarget=false displayFrame=[0 0 1080 2400] sourceCrop=[0.000000 0.000000 160.000000 72.000000] bufferTransform=ROT_90 (4)
      hwc: layer=0x081c composition=DEVICE (2)
  - Output Layer 0x2(Dim#1)"""
        assertEquals(Picture(160, 72, true), Picture.parse(text, name))
        assertEquals(null, Picture.parse(text, "SurfaceView[otro](BLAST)#1"))
        assertEquals(null, Picture.parse("", name))
    }

    @Test fun `the thread that never rests`() {
        val t = ThreadLoad()
        assertEquals(null, t.push("1000\n10\t500\tUnityMain\n11\t100\tAudio", 0))
        val l = t.push("1200\n10\t690\tUnityMain\n11\t110\tAudio\n12\t5\tnuevo", 2_000_000_000L)!!
        assertEquals("UnityMain", l.name); assertEquals(95f, l.peak, 0.1f); assertEquals(100f, l.total, 0.1f); assertEquals(1200 * 4096L, l.ram)
        assertEquals("un proceso nuevo empieza de cero", 0f, t.push("1200\n10\t3\tUnityMain", 4_000_000_000L)!!.peak, 0f)
        assertEquals(null, t.push("", 5_000_000_000L))
    }

    @Test fun `the GPU's part of each frame, only when the phone says it`() {
        fun dump(ready: Long) = "8333333\n" + (1..40).joinToString("\n") { val t = it * 16_000_000L; "$t\t${t + 20_000_000}\t${t + ready}" }
        assertEquals(12f, Latency.parse(dump(12_000_000))!!.tail!!, 0.1f)
        assertEquals("lo que contestó el emulador: sin marca", null, Latency.parse(dump(0))!!.tail)
    }

    @Test fun `the limit that Android wrote down`() {
        assertEquals(30, GameModes.fps("dev.absolutelr.testgame interventions: \n[Name:dev.absolutelr.testgame Modes: {4=[Game Mode:4,Scaling:-1.0,Use Angle:false,Fps:30,Loading Boost Duration:-1]}]"))
        assertEquals(null, GameModes.fps("No interventions found for x"))
    }

    @Test fun `looking late is not a hitch of the game`() {
        val m = FrameMeter(); val step = 8_333_333L
        fun window(end: Int) = LongArray(128) { (end - 127 + it) * step }
        m.push(window(200), 200 * step)
        // two seconds without looking: 240 frames, and only the last 128 are left
        val late = m.push(window(440), 440 * step)
        assertTrue(late.frames.all { it < 9f }); assertEquals(127, late.frames.size); assertEquals(120f, late.fps!!, 1f)
        // a real stop of the game is still seen: the window overlaps with the last one
        val stop = window(440).drop(3).toLongArray() + longArrayOf(500 * step, 501 * step, 502 * step)
        assertEquals(500f, m.push(stop, 502 * step).frames.max(), 1f)
    }
}
