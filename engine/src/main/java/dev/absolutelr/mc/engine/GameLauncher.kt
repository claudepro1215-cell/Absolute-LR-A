package dev.absolutelr.mc.engine

import android.app.Activity
import android.util.Log
import android.view.Surface
import android.view.ViewGroup
import com.oracle.dalvik.VMLauncher
import com.tungsten.fcl.FCLApp
import com.tungsten.fcl.game.sdl.SdlBridge
import com.tungsten.fclauncher.bridge.FCLBridge
import dev.absolutelr.mc.core.EnginePaths
import dev.absolutelr.mc.core.LaunchPlan
import dev.absolutelr.mc.core.Renderer
import dev.absolutelr.mc.core.mergeOptions
import dev.absolutelr.mc.core.writeAtomically
import org.libsdl.app.SDLActivity
import org.lwjgl.glfw.CallbackBridge
import java.io.File

/**
 * Starts Java inside this process and hands it the screen. There is one start per process: a JVM cannot be created twice,
 * which is one of the reasons why the game has a process of its own.
 */
class GameLauncher(
    private val activity: Activity,
    private val plan: LaunchPlan,
    private val engine: EnginePaths,
    private val gameDir: File,
    private val listener: Listener,
) : FCLBridge.Listener {

    interface Listener {
        /** Whole lines of the game's output. Called from the log thread. */
        fun onLogLine(line: String)
        fun onGrabChanged(grabbed: Boolean)
        /** The process ends right after this returns. */
        fun onGameEnded(code: Int)
    }

    private val bridge = FCLBridge(this)
    private val pending = StringBuilder()
    @Volatile private var ended = false

    fun start(surface: Surface, container: ViewGroup, width: Int, height: Int) {
        FCLApp.attach(activity)
        prepareFiles()
        CallbackBridge.setFCLBridge(bridge)
        val redirected = bridge.redirectStdio("")
        if (redirected != 0) onLog("No se pudo capturar la salida del juego ($redirected)\n")
        CallbackBridge.windowWidth = width
        CallbackBridge.windowHeight = height
        SdlBridge.prepareSurface(activity, surface, container, activity)
        CallbackBridge.setupBridgeWindow(surface)
        CallbackBridge.sendUpdateWindowSize(width, height)
        Thread(null, ::run, "lr-jvm", 8L shl 20).apply { priority = Thread.MAX_PRIORITY }.start()
    }

    fun surfaceReplaced(surface: Surface, container: ViewGroup, width: Int, height: Int) {
        CallbackBridge.setupBridgeWindow(surface)
        SdlBridge.prepareSurface(activity, surface, container, activity)
        resized(width, height)
    }

    fun surfaceLost() {
        if (SdlBridge.sdlEnabled) SDLActivity.getSDLSurface()?.surfaceDestroyed()
    }

    fun resized(width: Int, height: Int) {
        CallbackBridge.windowWidth = width
        CallbackBridge.windowHeight = height
        SdlBridge.syncResolution(width, height)
        CallbackBridge.sendUpdateWindowSize(width, height)
    }

    /** options.txt and the settings of loaders that cannot be right on a phone. */
    private fun prepareFiles() {
        val options = File(gameDir, "options.txt")
        writeAtomically(options, mergeOptions(if (options.isFile) options.readText() else FIRST_OPTIONS, plan.options))
        // Forge's own loading window takes the screen before the game and Vulkan then cannot have it.
        val fml = File(gameDir, "config/fml.toml")
        val kept = if (fml.isFile) fml.readLines().filterNot { it.trim().startsWith("earlyWindowControl") } else emptyList()
        writeAtomically(fml, (listOf("earlyWindowControl = false") + kept).joinToString("\n", postfix = "\n"))
    }

    private fun run() {
        try {
            for ((k, v) in plan.env) bridge.setenv(k, v)
            bridge.setenv("DALVIK_JAVAVM", FCLBridge.getJavaVMPointer().toString())
            FCLBridge.jObjectToString(activity.applicationContext)?.let { bridge.setenv("DALVIK_APPLICATION", it) }
            bridge.setenv("PATH", engine.java(plan.java).path + "/bin:" + System.getenv("PATH").orEmpty())

            for (lib in javaLibraries(engine.java(plan.java))) bridge.dlopen(lib.path)
            bridge.dlopen(File(engine.nativeLibs, "libopenal.so").path)
            bridge.dlopen(File(engine.nativeLibs, glLibrary(plan.renderer)).path)

            onLog("Absolute LR: Java ${plan.java}, LWJGL ${plan.lwjgl}, ${plan.renderer}\n")
            plan.printable().forEach { onLog("  $it\n") }
            bridge.chdir(gameDir.path)
            bridge.setLdLibraryPath(plan.env.getValue("LD_LIBRARY_PATH"))
            bridge.setupExitTrap(bridge)
            FCLBridge.initializeHooks()
            val code = VMLauncher.launchJVM((listOf(engine.java(plan.java).path + "/bin/java") + plan.jvmArgs + plan.mainClass + plan.gameArgs).toTypedArray())
            onExit(code)
        } catch (e: Throwable) {
            Log.e("LR-engine", "No se pudo iniciar Java", e)
            onLog("Absolute LR: no se pudo iniciar Java: $e\n")
            onExit(-1)
        }
    }

    /** Order matters: each library needs the previous ones already loaded. */
    private fun javaLibraries(home: File): List<File> {
        val all = home.walk().filter { it.isFile && it.name.endsWith(".so") }.associateBy { it.name }
        val first = listOf("libjli.so", "libjvm.so", "libfreetype.so", "libverify.so", "libjava.so", "libnet.so", "libnio.so", "libawt.so", "libawt_headless.so", "libfontmanager.so")
        return first.mapNotNull { all[it] } + all.filterKeys { it !in first }.values
    }

    private fun glLibrary(r: Renderer) = when (r) {
        Renderer.VULKAN, Renderer.MOBILEGLUES -> "libmobileglues.so"
        Renderer.ZINK -> "libglxshim.so"
        Renderer.NG_GL4ES -> "libng_gl4es.so"
        Renderer.GL4ES -> "libgl4es_114.so"
    }

    /** Output arrives cut anywhere; it is put back together into lines. */
    override fun onLog(text: String) {
        synchronized(pending) {
            pending.append(text)
            while (true) {
                val end = pending.indexOf("\n")
                if (end < 0) break
                listener.onLogLine(pending.substring(0, end).trimEnd('\r'))
                pending.delete(0, end + 1)
            }
        }
    }

    override fun onCursor(grabbed: Boolean) = listener.onGrabChanged(grabbed)

    override fun onExit(code: Int) {
        synchronized(this) { if (ended) return; ended = true }
        listener.onGameEnded(code)
    }

    private companion object {
        /** Only for an instance that has never been opened. Everything here can be changed inside the game. */
        val FIRST_OPTIONS = """
            lang:es_ar
            renderDistance:8
            simulationDistance:6
            maxFps:260
            enableVsync:false
            pauseOnLostFocus:true
            guiScale:3
        """.trimIndent() + "\n"
    }
}
