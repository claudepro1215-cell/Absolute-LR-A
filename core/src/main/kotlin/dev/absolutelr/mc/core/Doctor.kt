package dev.absolutelr.mc.core

data class Diagnosis(val title: String, val advice: String, val evidence: String)

/**
 * Reads the game's log and names the cause of a failure when the log proves it. The line it relies on is always shown;
 * when nothing matches it says so instead of guessing.
 */
object Doctor {
    private class Rule(pattern: String, val title: String, val advice: String) { val regex = Regex(pattern) }

    // Specific causes first: a crash usually drags generic errors behind it.
    private val rules = listOf(
        Rule("""OutOfMemoryError: (Java heap space|GC overhead)""", "Se llenó la memoria de Java", "Subí la memoria de la instancia, o usá menos mods o menos distancia de renderizado."),
        Rule("""OutOfMemoryError: (Metaspace|Direct buffer|unable to create)|VK_ERROR_OUT_OF_(HOST|DEVICE)_MEMORY|GL_OUT_OF_MEMORY""", "Se acabó la memoria del teléfono, no la de Java", "Bajá la memoria de Java o la resolución: compiten por la misma RAM."),
        Rule("""Incompatible mods? found|ModResolutionException|requires .* of mod|depends on .* which is missing""", "Hay mods que no son compatibles entre sí", "Mirá la línea de abajo: nombra el mod y lo que le falta."),
        Rule("""UnsupportedClassVersionError""", "Un mod necesita un Java más nuevo", "Buscá la versión del mod para este Minecraft."),
        Rule("""LoadQGLCProgram|libllvm-(glnext|qgl)|QGLCompile""", "Se cayó el compilador de shaders de Qualcomm", "Probá el mismo pack con el driver Turnip en los ajustes de la instancia."),
        Rule("""VK_ERROR_DEVICE_LOST|GL_CONTEXT_LOST|device lost""", "La GPU dejó de responder", "El pack o la resolución son demasiado para la GPU. Bajá la resolución o probá otro driver."),
        Rule("""ShaderCompileException|Failed to (compile|create|link).{0,30}(shader|program)|shader.{0,20}(compilation|compile) (failed|error)|couldn't compile""", "Un shader no compiló", "Probá otra versión del pack u otro renderizador. El nombre del programa está abajo."),
        Rule("""VK_ERROR_NATIVE_WINDOW_IN_USE""", "Vulkan no pudo tomar la ventana", "Otra parte del juego ya la usaba con OpenGL. Desactivá la ventana temprana del cargador de mods."),
        Rule("""(No|Failed to (find|create|locate)).{0,40}Vulkan|VK_ERROR_(INCOMPATIBLE_DRIVER|INITIALIZATION_FAILED|EXTENSION_NOT_PRESENT|FEATURE_NOT_PRESENT)|Vulkan.{0,30}(not supported|unsupported)""", "El driver no alcanza para Vulkan", "Cambiá de driver o usá un renderizador OpenGL."),
        Rule("""Failed to create backend Vulkan""", "El juego no pudo usar Vulkan y pasó a OpenGL", "Al driver le falta algo que esta versión pide. Probá Turnip o elegí OpenGL directamente."),
        Rule("""GLFW error|Failed to create (the )?(window|EGL|GL)|eglCreateContext|No OpenGL context|GLXBadFBConfig|EGL_BAD_""", "No se pudo crear la ventana de OpenGL", "El renderizador elegido no sirve para esta versión. Probá otro."),
        Rule("""UnsatisfiedLinkError|dlopen failed""", "Falta una biblioteca nativa", "Un mod trae código para computadora que no existe en Android."),
        Rule("""native abort: signal|SIGSEGV|SIGABRT""", "Se cerró código nativo", "Exportá el diagnóstico: el registro dice en qué biblioteca pasó."),
        Rule("""Exception in thread "main"|Minecraft has crashed|---- Minecraft Crash Report""", "Minecraft se cerró con un error", "El informe completo está en el diagnóstico."),
    )

    fun examine(log: Sequence<String>): List<Diagnosis> {
        val found = arrayOfNulls<String>(rules.size)
        for (line in log) for ((i, rule) in rules.withIndex()) {
            if (found[i] == null && rule.regex.containsMatchIn(line)) found[i] = line.trim().take(300)
        }
        return rules.indices.mapNotNull { i -> found[i]?.let { Diagnosis(rules[i].title, rules[i].advice, it) } }
    }
}

/** Follows what Iris says about the pack. The game goes on without shaders when one fails, so reaching the world proves nothing. */
class ShaderWatch {
    var pack: String? = null; private set
    var problem: String? = null; private set
    private var expectsReason = false

    /** True when [problem] changed. */
    fun feed(line: String): Boolean {
        val before = problem
        val text = line.substringAfter("]: ", line).trim()
        when {
            expectsReason && text.isNotEmpty() && !text.startsWith("at ") -> {
                expectsReason = false
                if (!line.startsWith("[")) problem = text.replace(Regex("""^[\w.$]+(Exception|Error): """), "").take(300)
            }
            "Using shaderpack: " in text -> { pack = text.substringAfter("Using shaderpack: "); problem = null }
            "Failed to create shader rendering pipeline" in text -> { problem = text; expectsReason = true }
            "Falling back to normal rendering without shaders because" in text && "no shaderpack is set" !in text -> problem = text
        }
        return problem != before
    }
}

/** Points of a start that the game itself announces in its log. */
object Milestones {
    private val marks = listOf(
        "bootstrap" to Regex("""Setting user: """),
        "window" to Regex("""Backend library: |LWJGL Version|Using (Vulkan|OpenGL)"""),
        "graphicsReady" to Regex("""Using graphics device: |OpenGL Vendor|Using optional rendering extensions"""),
        "resourcesLoaded" to Regex("""Sound engine started|SoundEngine started|Created: \d+x\d+.*gui.png-atlas"""),
        "worldJoined" to Regex("""Loaded \d+ advancements|joined the game"""),
    )

    private val graphics = Regex("""Using graphics backend (.+)""")

    /** "OpenGL, using drivers: 4.0.0 MobileGlues …": printed since 26.2, where the game itself chooses. */
    fun graphicsOf(line: String): String? = graphics.find(line)?.groupValues?.get(1)?.replace(", using drivers:", ",")?.take(160)

    fun of(line: String): String? = marks.firstOrNull { it.second.containsMatchIn(line) }?.first
}
