package dev.absolutelr.mc.core

import java.io.File

/** Where the engine keeps its pieces on this device. */
data class EnginePaths(
    /** Unpacked runtimes: java/jre25, lwjgl/3.4.1, jna, caciocavallo… */
    val runtime: File,
    /** The app's native libraries (renderers, bridge, OpenAL). */
    val nativeLibs: File,
    val cache: File,
    /** Android's name for the architecture: arm64-v8a, x86_64… */
    val abi: String,
    val androidRelease: String,
    val soc: String,
) {
    fun java(major: Int) = File(runtime, "java/jre$major")
    fun lwjgl(version: String) = File(runtime, "lwjgl/$version")
}

/** Where the game's files are shared between instances. */
data class GamePaths(val root: File) {
    val versions = File(root, "versions")
    val libraries = File(root, "libraries")
    val assets = File(root, "assets")
    fun versionJson(id: String) = safeChild(versions, "$id/$id.json")
    fun versionJar(id: String) = safeChild(versions, "$id/$id.jar")
}

/** Who plays. Without a verified account the only thing on offer is the demo that Mojang built into the game. */
sealed interface Player {
    data object Demo : Player
    data class Account(val name: String, val uuid: String, val accessToken: String) : Player
}

data class LaunchRequest(
    val instance: Instance,
    val version: VersionInfo,
    val gameDir: File,
    val sessionDir: File,
    val player: Player,
    val heapMb: Int,
    val width: Int,
    val height: Int,
    val language: String = "es",
    val country: String = "AR",
    val timezone: String = "UTC",
    val quickPlayWorld: String? = null,
)

/** Everything a start needs, decided before touching the JVM. Being plain data, it can be tested, shown and logged. */
data class LaunchPlan(
    val java: Int,
    val lwjgl: String,
    val renderer: Renderer,
    val jvmArgs: List<String>,
    val mainClass: String,
    val gameArgs: List<String>,
    val env: Map<String, String>,
    /** Where the linker of this process looks for libraries, Java's own included. Not the same as LD_LIBRARY_PATH. */
    val linkerPath: String,
    /** options.txt entries this app needs in a given state. The rest of the file belongs to the player. */
    val options: Map<String, String>,
    /** options.txt of an instance that has never been opened. All of it can be changed inside the game. */
    val firstOptions: String,
) {
    /** For the log: the token is a credential. */
    fun printable(): List<String> {
        val all = jvmArgs + mainClass + gameArgs
        return all.mapIndexed { i, a -> if (i > 0 && all[i - 1] == "--accessToken") "***" else a }
    }
}

object LaunchPlanner {
    /** First version with a Vulkan renderer of its own. */
    private const val FIRST_VULKAN = "26.2"

    fun hasVulkan(gameVersion: String): Boolean {
        val release = Regex("""^(\d+)\.(\d+)""").find(gameVersion) ?: return false // old snapshots such as 23w13a
        val major = release.groupValues[1].toInt()
        val minor = release.groupValues[2].toInt()
        return major > 26 || (major == 26 && minor >= FIRST_VULKAN.substringAfter('.').toInt())
    }

    /** Default path when the player has not chosen: the game's own Vulkan if it exists, else MobileGlues. */
    fun defaultRenderer(gameVersion: String, vulkanUsable: Boolean): Renderer = when {
        hasVulkan(gameVersion) && vulkanUsable -> Renderer.VULKAN
        else -> Renderer.MOBILEGLUES
    }

    fun plan(r: LaunchRequest, engine: EnginePaths, game: GamePaths): LaunchPlan {
        val java = JvmPolicy.runtimeFor(r.version.declaredJava)
        val lwjgl = if (VersionOrder.compare(r.version.lwjglVersion ?: "2.9.4", "3.4.1") >= 0) "3.4.1" else "3.3.3"
        val legacyLwjgl = VersionOrder.compare(r.version.lwjglVersion ?: "2.9.4", "3.0") < 0
        val renderer = r.instance.renderer ?: defaultRenderer(r.instance.gameVersion, vulkanUsable = true)
        val host = Host(
            features = buildSet {
                add("has_custom_resolution")
                if (r.player is Player.Demo) add("is_demo_user")
                if (r.quickPlayWorld != null) add("is_quick_play_singleplayer")
            },
        )
        val gl = glLibrary(renderer, engine)
        val egl = eglLibrary(renderer)
        val classpath = classpath(r, engine, game, lwjgl, legacyLwjgl, host)
        val vars = variables(r, engine, game, classpath)
        val libraryPath = libraryPath(engine, java, lwjgl)

        val jvm = buildList {
            addAll(awtArguments(java, engine, r.width, r.height))
            addAll(JvmPolicy.arguments(r.instance.jvm, java, r.heapMb, File(engine.cache, "cds/${r.version.id}-jre$java.jsa")))
            addAll(r.instance.extraJvm)
            add(JvmPolicy.gcLogArgument(java, File(r.sessionDir, "gc.log")))
            add("-Dfile.encoding=UTF-8")
            if (java < 19) { add("-Dsun.stdout.encoding=UTF-8"); add("-Dsun.stderr.encoding=UTF-8") }
            else { add("-Dstdout.encoding=UTF-8"); add("-Dstderr.encoding=UTF-8") }
            // Log4Shell (CVE-2021-44228) in the versions that Mojang did not rebuild.
            add("-Dlog4j2.formatMsgNoLookups=true")
            add("-Dcom.sun.jndi.rmi.object.trustURLCodebase=false")
            add("-Dcom.sun.jndi.cosnaming.object.trustURLCodebase=false")
            add("-Dext.net.resolvPath=${File(engine.runtime, "resolv.conf")}")
            add("-Djava.io.tmpdir=${engine.cache}")
            add("-Dos.name=Linux")
            add("-Dos.version=Android-${engine.androidRelease}")
            add("-Duser.home=${r.gameDir}")
            add("-Duser.language=${r.language}")
            add("-Duser.country=${r.country}")
            add("-Duser.timezone=${r.timezone}")
            add("-Dorg.lwjgl.opengl.libname=$gl")
            add("-Dorg.lwjgl.egl.libname=$egl")
            add("-Dorg.lwjgl.openal.libname=${File(engine.nativeLibs, "libopenal.so")}")
            add("-Dorg.lwjgl.vulkan.libname=libvulkan.so")
            add("-Dorg.lwjgl.spvc.libname=spirv-cross-c-shared")
            add("-Dorg.lwjgl.librarypath=${lwjglNatives(engine, lwjgl)}")
            add("-Dorg.lwjgl.freetype.libname=${File(lwjglNatives(engine, lwjgl), "libfreetype.so")}")
            add("-Dorg.lwjgl.system.allocator=system")
            add("-Djna.boot.library.path=${jnaDir(engine, r.version)}")
            add("-Djdk.lang.Process.launchMechanism=FORK")
            add("-Dglfwstub.initEgl=false")
            add("-Dfml.earlyprogresswindow=false")
            add("-Dloader.disable_forked_guis=true")
            add("-Dsodium.checks.issue2561=false") // Sodium refuses unknown LWJGL builds; the engine's is adapted
            add("-Dcpu.name=${engine.soc}")
            add("-Dminecraft.client.jar=${game.versionJar(r.instance.gameVersion)}")
            add("-javaagent:${File(engine.runtime, "agents/MioLibPatcher.jar")}")
            val declared = r.version.jvmArguments(host) ?: listOf("-Djava.library.path=\${natives_directory}", "-cp", "\${classpath}")
            declared.forEach { arg ->
                add(
                    when {
                        arg.startsWith("-Djava.library.path=") -> "-Djava.library.path=$libraryPath"
                        // The game unpacks natives of its own there: it has to be writable.
                        arg.contains("\${natives_directory}") -> arg.replace("\${natives_directory}", engine.cache.path)
                        else -> expand(arg, vars)
                    },
                )
            }
            if (java != 8) {
                add("--add-exports")
                val pkg = r.version.mainClass.substringBeforeLast('.')
                add("$pkg/$pkg=ALL-UNNAMED")
            }
        }

        val args = buildList {
            r.version.gameArguments(host).forEach { add(expand(it, vars)) }
            if (!r.version.hasFeatureRules) {
                // Before 1.13 the version file had no rules for these.
                add("--width"); add("${r.width}"); add("--height"); add("${r.height}")
                if (r.player is Player.Demo) add("--demo")
            }
        }
        if (r.player is Player.Demo) check("--demo" in args) { "Sin cuenta verificada solo se puede abrir la demo" }

        return LaunchPlan(
            java, lwjgl, renderer, jvm, "mio.Wrapper", listOf(r.version.mainClass) + args,
            environment(r, engine, renderer, java, lwjgl, egl, gl), libraryPath,
            options(r, renderer), firstOptions(r),
        )
    }

    private fun firstOptions(r: LaunchRequest): String {
        val country = r.country.ifEmpty { "ar" }
        // Up to 1.10 the game looked for es_AR; from 1.11 on, for es_ar.
        val old = r.instance.gameVersion.startsWith("1.") && VersionOrder.compare(r.instance.gameVersion, "1.11") < 0
        val lang = r.language.lowercase() + "_" + if (old) country.uppercase() else country.lowercase()
        return "lang:$lang\nrenderDistance:8\nsimulationDistance:6\nmaxFps:260\nenableVsync:false\nguiScale:3\n"
    }

    private fun classpath(r: LaunchRequest, engine: EnginePaths, game: GamePaths, lwjgl: String, legacy: Boolean, host: Host): List<String> {
        val dir = engine.lwjgl(lwjgl)
        val jars = dir.listFiles { f -> f.name.endsWith(".jar") }.orEmpty().map { it.name }.sorted()
        return buildList {
            add(File(dir, "lwjgl.jar").path)
            if (legacy) add(File(dir, "lwjgl-lwjglx.jar").path) // LWJGL 2 on top of 3, for versions before 1.13
            jars.filterNot { it == "lwjgl.jar" || it == "lwjgl-lwjglx.jar" }.forEach { add(File(dir, it).path) }
            r.version.classpath(host).forEach { add(safeChild(game.libraries, it.path).path) }
            add(File(engine.runtime, "agents/MioLaunchWrapper.jar").path)
            add(game.versionJar(r.instance.gameVersion).path)
        }
    }

    private fun variables(r: LaunchRequest, engine: EnginePaths, game: GamePaths, classpath: List<String>): Map<String, String> {
        val account = r.player as? Player.Account
        // Up to 1.7.2 the game read its assets by name instead of by hash.
        val virtual = File(game.assets, "virtual/${r.version.assetsId}")
        return mapOf(
            "auth_player_name" to (account?.name ?: "Player"),
            "auth_uuid" to (account?.uuid ?: "00000000000000000000000000000000"),
            "auth_access_token" to (account?.accessToken ?: "0"),
            "auth_session" to (account?.accessToken ?: "0"),
            "auth_xuid" to "0",
            "clientid" to "0",
            "user_type" to "msa",
            "user_properties" to "{}",
            "version_name" to r.version.id,
            "version_type" to r.version.type,
            "game_directory" to r.gameDir.path,
            "assets_root" to game.assets.path,
            "game_assets" to (if (virtual.isDirectory) virtual else game.assets).path,
            "assets_index_name" to r.version.assetsId,
            "resolution_width" to "${r.width}",
            "resolution_height" to "${r.height}",
            "launcher_name" to "absolute-lr",
            "launcher_version" to "1",
            "library_directory" to game.libraries.path,
            "classpath_separator" to ":",
            "classpath" to classpath.joinToString(":"),
            "quickPlaySingleplayer" to r.quickPlayWorld.orEmpty(),
        )
    }

    private val variable = Regex("""\$\{([A-Za-z_]+)\}""")

    private fun expand(arg: String, vars: Map<String, String>) =
        variable.replace(arg) { m -> vars[m.groupValues[1]] ?: error("Variable desconocida en la versión: ${m.value}") }

    private fun lwjglNatives(engine: EnginePaths, lwjgl: String) = File(engine.lwjgl(lwjgl), "natives/${engine.abi}")

    private fun jnaDir(engine: EnginePaths, version: VersionInfo): File =
        version.jnaVersion?.let { File(engine.runtime, "jna/$it") }?.takeIf { it.isDirectory } ?: engine.nativeLibs

    private fun javaLibDirs(engine: EnginePaths, java: Int): List<String> {
        val home = engine.java(java)
        if (java != 8) return listOf("$home/lib", "$home/lib/server")
        val arch = when (engine.abi) { "arm64-v8a" -> "aarch64"; "x86_64" -> "amd64"; "x86" -> "i386"; else -> "aarch32" }
        return listOf("$home/lib/$arch", "$home/lib/$arch/jli", "$home/lib/$arch/server")
    }

    private fun libraryPath(engine: EnginePaths, java: Int, lwjgl: String): String =
        (javaLibDirs(engine, java) + sharedLibDirs(engine, lwjgl)).joinToString(":")

    private fun sharedLibDirs(engine: EnginePaths, lwjgl: String): List<String> {
        val lib = if (engine.abi.contains("64")) "lib64" else "lib"
        return listOf("${engine.runtime}/jna", "/system/$lib", "/vendor/$lib", "/vendor/$lib/hw", "/system_ext/$lib", lwjglNatives(engine, lwjgl).path, engine.nativeLibs.path)
    }

    private fun usesFixedPipelineLayer(r: Renderer) = r == Renderer.MOBILEGLUES || r == Renderer.VULKAN

    private fun glLibrary(r: Renderer, engine: EnginePaths): String = when (r) {
        // MobileGlues has no fixed pipeline; this layer adds it for old versions and passes the rest through.
        Renderer.MOBILEGLUES, Renderer.VULKAN -> File(engine.nativeLibs, "libSimpleFPEWrapper.so").path
        Renderer.ZINK -> "libglxshim.so"
        Renderer.NG_GL4ES -> "libng_gl4es.so"
        Renderer.GL4ES -> "libgl4es_114.so"
    }

    private fun eglLibrary(r: Renderer): String = when (r) {
        Renderer.MOBILEGLUES, Renderer.VULKAN -> "libmobileglues.so"
        Renderer.ZINK -> "libEGL_mesa.so"
        Renderer.NG_GL4ES, Renderer.GL4ES -> "libEGL.so"
    }

    /** Environment of the native bridge. The names are upstream's (FCL and PojavLauncher). */
    private fun environment(r: LaunchRequest, engine: EnginePaths, renderer: Renderer, java: Int, lwjgl: String, egl: String, gl: String): Map<String, String> = buildMap {
        put("HOME", r.gameDir.path)
        put("JAVA_HOME", engine.java(java).path)
        put("TMPDIR", engine.cache.path)
        put("FCL_NATIVEDIR", engine.nativeLibs.path)
        put("POJAV_NATIVEDIR", engine.nativeLibs.path)
        // Without Java's folders: when its launcher finds libjvm in this variable it restarts itself with exec, and Android
        // does not let an app execute files from its data.
        put("LD_LIBRARY_PATH", sharedLibDirs(engine, lwjgl).joinToString(":"))
        put("FORCE_VSYNC", "false")
        put("ALSOFT_DRIVERS", "opensl")
        put("MOD_ANDROID_RUNTIME", File(engine.runtime, "mods").path)
        put("DRIVER_PATH", engine.nativeLibs.path)
        put("DRIVER_LIB", "libvulkan_freedreno.so")
        put("DRIVER_GPU", "adreno")
        if (r.instance.driver == VulkanDriver.SYSTEM) put("VULKAN_DRIVER_SYSTEM", "1")
        if (r.instance.loader == Loader.FABRIC) put("INST_FABRIC", "1")
        put("POJAVEXEC_EGL", egl)
        when (renderer) {
            Renderer.MOBILEGLUES, Renderer.VULKAN -> {
                put("POJAV_RENDERER", "opengles3_mobileglues")
                put("LIBGL_ES", "3")
                put("LIBGL_EGL", "libmobileglues.so")
                put("MG_DIR_PATH", File(engine.runtime, "mobileglues").path)
            }
            Renderer.ZINK -> {
                put("POJAV_RENDERER", "opengles3_desktopgl_zink_kopper")
                put("LIBGL_ES", "3")
                put("MESA_GLSL_CACHE_DIR", engine.cache.path)
                put("MESA_GL_VERSION_OVERRIDE", "4.6")
                put("MESA_GLSL_VERSION_OVERRIDE", "460")
                put("force_glsl_extensions_warn", "true")
                put("allow_higher_compat_version", "true")
                put("allow_glsl_extension_directive_midshader", "true")
            }
            Renderer.NG_GL4ES -> {
                put("POJAV_RENDERER", "opengles3")
                put("LIBGL_USE_MC_COLOR", "1")
                put("DLOPEN", "libspirv-cross-c-shared.so")
                put("LIBGL_GL", "31")
                put("LIBGL_ES", "3")
                put("LIBGL_NORMALIZE", "1")
                put("LIBGL_NOINTOVLHACK", "1")
                put("LIBGL_NOERROR", "1")
            }
            Renderer.GL4ES -> {
                put("POJAV_RENDERER", "opengles2")
                put("LIBGL_ES", "2")
                put("LIBGL_MIPMAP", "3")
                put("LIBGL_NORMALIZE", "1")
                put("LIBGL_NOINTOVLHACK", "1")
                put("LIBGL_NOERROR", "1")
            }
        }
        if (usesFixedPipelineLayer(renderer)) {
            put("SFPEW_LAYER", "1")
            put("SFPEW_EGL", egl)
            put("SDL_EGL_LIBRARY", gl)
            put("SDL_OPENGL_LIBRARY", gl)
        } else {
            // Only libraries that ship with the app need a full path; the system's are found by name.
            if (egl != "libEGL.so") put("SDL_EGL_LIBRARY", File(engine.nativeLibs, egl).path)
            put("SDL_OPENGL_LIBRARY", File(engine.nativeLibs, gl).path)
        }
    }

    private fun options(r: LaunchRequest, renderer: Renderer): Map<String, String> = buildMap {
        put("fullscreen", "false")
        put("overrideWidth", "${r.width}")
        put("overrideHeight", "${r.height}")
        put("touchscreen", "false") // the on-screen controls send mouse and keys
        if (hasVulkan(r.instance.gameVersion)) put("preferredGraphicsBackend", if (renderer == Renderer.VULKAN) "vulkan" else "opengl")
    }

    /** Java's desktop toolkit does not exist on Android; Caciocavallo stands in for it. Some mods and Forge need it. */
    private fun awtArguments(java: Int, engine: EnginePaths, w: Int, h: Int): List<String> = buildList {
        val dir = File(engine.runtime, if (java == 8) "caciocavallo" else "caciocavallo17")
        add("-Djava.awt.headless=false")
        add("-Dcacio.managed.screensize=${w}x$h")
        add("-Dcacio.font.fontmanager=sun.awt.X11FontManager")
        add("-Dcacio.font.fontscaler=sun.font.FreetypeFontScaler")
        add("-Dswing.defaultlaf=javax.swing.plaf.nimbus.NimbusLookAndFeel")
        val pkg = if (java == 8) "net.java.openjdk.cacio.ctc" else "com.github.caciocavallosilano.cacio.ctc"
        add("-Dawt.toolkit=$pkg.CTCToolkit")
        add("-Djava.awt.graphicsenv=$pkg.CTCGraphicsEnvironment")
        if (java != 8) {
            add("-javaagent:${File(dir, "cacio-agent.jar")}")
            for (p in listOf("java.awt", "java.awt.peer", "sun.awt.image", "sun.java2d", "java.awt.dnd.peer", "sun.awt", "sun.awt.event", "sun.awt.datatransfer", "sun.font"))
                add("--add-exports=java.desktop/$p=ALL-UNNAMED")
            add("--add-exports=java.base/sun.security.action=ALL-UNNAMED")
            for (p in listOf("java.base/java.util", "java.desktop/java.awt", "java.desktop/sun.font", "java.desktop/sun.java2d", "java.base/java.lang.reflect", "java.base/java.net"))
                add("--add-opens=$p=ALL-UNNAMED")
        }
        val jars = dir.listFiles { f -> f.name.endsWith(".jar") }.orEmpty().sorted()
        add("-Xbootclasspath/${if (java == 8) "p" else "a"}" + jars.joinToString("") { ":$it" })
    }
}

/** options.txt, keeping every line the app does not own. */
fun mergeOptions(current: String, forced: Map<String, String>): String {
    val left = LinkedHashMap(forced)
    val lines = current.lines().filter { it.isNotBlank() }.map { line ->
        val key = line.substringBefore(':')
        left.remove(key)?.let { "$key:$it" } ?: line
    }
    return (lines + left.map { (k, v) -> "$k:$v" }).joinToString("\n", postfix = "\n")
}
