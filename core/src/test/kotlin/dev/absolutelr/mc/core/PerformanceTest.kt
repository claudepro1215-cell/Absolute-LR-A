package dev.absolutelr.mc.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceTest {
    /** Timestamps for a list of frame times in milliseconds. */
    private fun run(vararg ms: Double): LongArray {
        var t = 1_000_000_000L
        return LongArray(ms.size + 1) { i -> if (i > 0) t += (ms[i - 1] * 1e6).toLong(); t }
    }

    @Test fun `steady 60 FPS gives 60 everywhere and no stutter`() {
        val s = FrameStats.of(run(*DoubleArray(6000) { 1000.0 / 60 }))!!
        assertEquals(60.0, s.averageFps, 0.01)
        assertEquals(60.0, s.low1Fps, 0.01)
        assertEquals(0, s.stutters)
        assertEquals(0.0, s.jitterMs, 0.001)
    }

    @Test fun `the same average can hide a bad run`() {
        // 99 frames of 10 ms and one of 110 ms, over and over: 90.9 FPS on average, 9.1 in the slowest 1%.
        val s = FrameStats.of(run(*DoubleArray(10_000) { if (it % 100 == 99) 110.0 else 10.0 }))!!
        assertEquals(90.9, s.averageFps, 0.1)
        assertEquals(9.09, s.low1Fps, 0.01)
        assertEquals(100, s.stutters)
        assertEquals(110.0, s.worstMs, 0.001)
    }

    @Test fun `too few frames give no numbers`() = assertNull(FrameStats.of(run(*DoubleArray(50) { 16.0 })))

    @Test fun `the frame file reads back what was written`() {
        val f = java.io.File(tempDir(), "f.bin")
        f.appendBytes(FrameFile.encode(longArrayOf(1, 2, 3, 99), 3))
        f.appendBytes(FrameFile.encode(longArrayOf(Long.MAX_VALUE)))
        assertEquals(listOf(1L, 2L, 3L, Long.MAX_VALUE), FrameFile.read(f).toList())
    }

    @Test fun `reads the pauses of G1, ZGC and Java 8`() {
        val g1 = GcLog.parse(sequenceOf(
            "[1.2s][info][gc] GC(0) Pause Young (Normal) (G1 Evacuation Pause) 24M->4M(256M) 3.214ms",
            "[1.3s][info][gc] GC(1) Concurrent Mark Cycle 41.0ms",
            "[2.0s][info][gc] GC(2) Pause Remark 60M->50M(256M) 1.100ms",
            "[9.0s][info][gc] GC(3) Pause Full (System.gc()) 90M->30M(256M) 120.5ms",
        ))
        assertEquals(3, g1.pauses); assertEquals(124.814, g1.totalMs, 0.001); assertEquals(120.5, g1.worstMs, 0.001); assertEquals(1, g1.fullCollections)
        val z = GcLog.parse(sequenceOf("[3.1s][info][gc,phases] GC(4) y: Pause Mark Start (Major) 0.012ms", "[3.1s][info][gc,phases] GC(4) Pause Mark End 0.034ms"))
        assertTrue(z.pauses >= 1 && z.worstMs < 0.1)
        val old = GcLog.parse(sequenceOf("1.234: [GC (Allocation Failure) [PSYoungGen: 65536K->10728K(76288K)] 65536K->10816K(251392K), 0.0312 secs] [Times: user=0.1]", "9.1: [Full GC (Metadata) 1K->1K(2K), 0.2000000 secs]"))
        assertEquals(2, old.pauses); assertEquals(200.0, old.worstMs, 0.001); assertEquals(1, old.fullCollections)
    }

    private fun report(fps: Double, instance: Instance = Instance("a", "a", "26.4"), battery: Double = 30.0, memory: Int = 2000): SessionReport {
        val meta = SessionMeta("s", 0, instance, Renderer.VULKAN, 25, 2048, 1600, 720, "12T Pro", "15", "t", false)
        val frames = run(*DoubleArray((fps * 60).toInt()) { 1000 / fps })
        return SessionReport.of(meta, frames, listOf(Sample(0, memoryMb = memory, batteryC = battery)), null)
    }

    private fun Comparison.verdict(name: String) = lines.first { it.name == name }.verdict

    @Test fun `a real improvement is told from noise`() {
        val c = Comparison(listOf(60.0, 61.0, 59.0).map { report(it) }, listOf(75.0, 76.0, 74.0).map { report(it) })
        assertEquals(Verdict.BETTER, c.verdict("FPS promedio"))
        assertTrue(c.worthKeeping)
        val noisy = Comparison(listOf(50.0, 70.0, 60.0).map { report(it) }, listOf(55.0, 72.0, 62.0).map { report(it) })
        assertEquals(Verdict.SAME, noisy.verdict("FPS promedio"))
        assertFalse(noisy.worthKeeping)
    }

    @Test fun `more FPS in exchange for much more memory is not kept`() {
        val c = Comparison(listOf(60.0, 61.0, 59.0).map { report(it) }, listOf(75.0, 76.0, 74.0).map { report(it, memory = 3000) })
        assertEquals(Verdict.WORSE, c.verdict("Memoria máxima"))
        assertFalse(c.worthKeeping)
    }

    @Test fun `one session per side, another version or a hot phone prove nothing`() {
        assertEquals(Verdict.NOT_COMPARABLE, Comparison(listOf(report(60.0)), listOf(report(90.0))).verdict("FPS promedio"))
        val three = List(3) { report(60.0) }
        assertEquals(listOf("versión del juego"), Comparison(three, List(3) { report(90.0, Instance("a", "a", "1.21.1")) }).problems)
        assertTrue(Comparison(three, List(3) { report(50.0, battery = 41.0) }).problems.single().startsWith("temperatura"))
    }

    @Test fun `loading is left out and falling speed is seen`() {
        val meta = report(60.0).meta
        val slowStart = run(*(DoubleArray(20) { 1000.0 } + DoubleArray(3600) { 1000.0 / 60 }))
        assertEquals(60.0, SessionReport.of(meta, slowStart, emptyList(), null).frames!!.averageFps, 0.5)
        val heats = run(*(DoubleArray(20) { 1000.0 } + DoubleArray(60 * 60 * 3) { 1000.0 / 60 } + DoubleArray(30 * 60 * 3) { 1000.0 / 30 }))
        assertEquals(0.5, SessionReport.of(meta, heats, emptyList(), null).sustained!!, 0.02)
    }

    @Test fun `names the cause only when the log shows it`() {
        val d = Doctor.examine(sequenceOf("[Render thread/ERROR]: net.irisshaders.iris.gl.shader.ShaderCompileException: gbuffers_water.fsh: error", "java.lang.OutOfMemoryError: Java heap space"))
        assertEquals("Se llenó la memoria de Java", d.first().title)
        assertTrue(d.any { it.title == "Un shader no compiló" && "gbuffers_water" in it.evidence })
        assertTrue(Doctor.examine(sequenceOf("Reloading ResourceManager: vanilla", "Stopping!")).isEmpty())
    }

    @Test fun `follows the start of the game in its log`() {
        assertEquals("window", Milestones.of("[12:00:01] [Render thread/INFO]: Backend library: LWJGL version 3.4.1"))
        assertEquals("resourcesLoaded", Milestones.of("[12:00:09] [Render thread/INFO]: Sound engine started"))
        assertNull(Milestones.of("otra cosa"))
        assertEquals("OpenGL, 4.0.0 MobileGlues 2.0.1", Milestones.graphicsOf("[13:53:48] [Render thread/INFO]: Using graphics backend OpenGL, using drivers: 4.0.0 MobileGlues 2.0.1"))
        assertNull(Milestones.graphicsOf("Using graphics device: x"))
    }

    @Test fun `a driver is checked against what each version asks`() {
        val ext = setOf("VK_KHR_synchronization2", "VK_EXT_vertex_attribute_divisor", "VK_KHR_swapchain")
        val f = listOf("multiDrawIndirect", "drawIndirectFirstInstance", "samplerAnisotropy", "shaderDrawParameters", "timelineSemaphore", "hostQueryReset", "synchronization2", "vertexAttributeInstanceRateDivisor").associateWith { true }
        val driver = VulkanInfo(1, 3, 0, ext, f, false)
        assertTrue(VulkanNeeds.missing(driver, "26.4.1").isEmpty())
        assertTrue("VK_KHR_push_descriptor" in VulkanNeeds.missing(driver, "26.3"))
        assertEquals(listOf("Vulkan 1.2"), VulkanNeeds.missing(driver.copy(minor = 1), "26.4"))
        assertNotNull(driver.version)
    }

    @Test fun `a pack that Iris turns off is not taken for one that works`() {
        // Taken from a real session of 1.21.11 in the emulator.
        val w = ShaderWatch()
        assertFalse(w.feed("[15:05:35] [Render thread/INFO]: Using shaderpack: superDuperVanilla.zip"))
        assertEquals("superDuperVanilla.zip", w.pack)
        assertTrue(w.feed("[15:05:48] [Render thread/ERROR]: Failed to create shader rendering pipeline, disabling shaders!"))
        assertTrue(w.feed("java.lang.IllegalStateException: Unexpected error while creating framebuffer: Draw buffers [0, 1, 2, 3] Status: 36054"))
        assertEquals("Unexpected error while creating framebuffer: Draw buffers [0, 1, 2, 3] Status: 36054", w.problem)
        assertFalse(w.feed("\tat net.irisshaders.iris.pipeline.IrisRenderingPipeline.<init>(IrisRenderingPipeline.java:1)"))
        assertTrue(w.feed("[15:20:00] [Render thread/INFO]: Using shaderpack: otro.zip"))
        assertNull(w.problem)
        assertFalse(w.feed("[15:20:00] [Render thread/INFO]: Falling back to normal rendering without shaders because no shaderpack is set"))
    }
}
