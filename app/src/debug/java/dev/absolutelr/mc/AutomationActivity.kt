package dev.absolutelr.mc

import android.app.Activity
import android.os.Bundle
import android.util.Log
import dev.absolutelr.mc.core.Fabric
import dev.absolutelr.mc.core.Instance
import dev.absolutelr.mc.core.JvmPolicy
import dev.absolutelr.mc.core.JvmProfile
import dev.absolutelr.mc.core.Loader
import dev.absolutelr.mc.core.Modrinth
import dev.absolutelr.mc.core.Artifact
import dev.absolutelr.mc.core.Renderer
import dev.absolutelr.mc.core.SurfaceMode
import dev.absolutelr.mc.core.safeChild
import dev.absolutelr.mc.engine.ToolService
import dev.absolutelr.mc.game.GameActivity
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.concurrent.thread

/**
 * Installs and opens a version from adb, through the same code the interface uses. Without an account, so always the demo.
 *
 *     am start -n dev.absolutelr.mc/.AutomationActivity --es do install|play|dump|vulkan --es version 1.21.11 --es renderer ZINK …
 */
class AutomationActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val app = App.get(this)
        fun text(k: String) = intent.getStringExtra(k)
        thread {
            try {
                val version = text("version") ?: "1.21.11"
                val fabric = text("loader") == "fabric"
                val loaderVersion = if (fabric) text("loaderVersion") ?: Fabric(app.http).loaders(version).first() else null
                val i = Instance(
                    "auto-$version" + if (fabric) "-fabric" else "", version, version, if (fabric) Loader.FABRIC else Loader.VANILLA, loaderVersion,
                    renderer = text("renderer")?.let(Renderer::valueOf), surface = text("surface")?.let(SurfaceMode::valueOf) ?: SurfaceMode.TEXTURE,
                    jvm = text("jvm")?.let(JvmProfile::valueOf) ?: JvmProfile.REFERENCE, heapMb = text("heap")?.toInt(), scalePercent = text("scale")?.toInt() ?: 100,
                    extraJvm = text("extra")?.split(' ').orEmpty(),
                )
                app.instances.put(i)
                when (text("do")) {
                    "install" -> {
                        val t = System.nanoTime()
                        val v = app.installer.install(i) { stage, p -> if (p == null || p.filesDone % 500 == 0) say("$stage ${p?.filesDone ?: ""}/${p?.filesTotal ?: ""}") }
                        app.runtimes.prepare(v) { say("desempaquetando $it") }
                        if (fabric) Modrinth(app.http).performancePack(version).let { (found, missing) ->
                            dev.absolutelr.mc.core.Downloader(app.http).fetch(found.map { Artifact(it.url, safeChild(File(app.instances.gameDir(i.id), "mods"), it.file), it.sha1, it.size) })
                            say("mods ${found.map { it.file }} faltan $missing")
                        }
                        text("shader")?.let { slug ->
                            val pack = Modrinth(app.http).latest(slug, version, "iris") ?: throw java.io.IOException("$slug no tiene versión para $version")
                            val game = app.instances.gameDir(i.id)
                            dev.absolutelr.mc.core.Downloader(app.http).fetch(listOf(Artifact(pack.url, safeChild(File(game, "shaderpacks"), pack.file), pack.sha1, pack.size)))
                            File(game, "config").mkdirs()
                            File(game, "config/iris.properties").writeText("shaderPack=${pack.file}\nenableShaders=true\n")
                            say("shaders ${pack.file}")
                        }
                        say("INSTALADO $version en ${(System.nanoTime() - t) / 1_000_000} ms")
                    }
                    "dump" -> runBlocking {
                        val java = JvmPolicy.runtimeFor(app.installer.load(i).declaredJava)
                        val r = ToolService.java(this@AutomationActivity, app.runtimes.paths.java(java), listOf("-Xshare:dump"))
                        say("DUMP jre$java código ${r?.first} archivo ${File(app.runtimes.paths.java(java), "lib/server/classes.jsa").length()} ${r?.second?.takeLast(1500)}")
                    }
                    "vulkan" -> runBlocking { say("VULKAN " + ToolService.vulkan(this@AutomationActivity, false)) }
                    "play" -> {
                        // The welcome screen would sit between the start and the menu, and short distances are enough here.
                        val options = File(app.instances.gameDir(i.id), "options.txt")
                        if (!options.isFile) options.writeText("lang:en_us\nonboardAccessibility:false\nguiScale:3\nrenderDistance:4\nsimulationDistance:5\nmaxFps:260\nenableVsync:false\npauseOnLostFocus:false\n")
                        val session = app.sessions.create()
                        say("SESION $session")
                        runOnUiThread { startActivity(GameActivity.intent(this, i.id, session)) }
                    }
                }
            } catch (e: Throwable) {
                Log.e(TAG, "ERROR", e)
                say("ERROR $e")
            }
            runOnUiThread { finish() } // left open, Android would bring it to the front instead of running the next order
        }
    }

    private fun say(s: String) = Log.i(TAG, s)
    private companion object { const val TAG = "LR-auto" }
}
