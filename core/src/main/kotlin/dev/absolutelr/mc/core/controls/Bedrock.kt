package dev.absolutelr.mc.core.controls

/**
 * Reads the touch layout from an options.txt that the player copied out of their own Minecraft Bedrock.
 *
 * Bedrock has no way to export its controls and Android does not let one app read another's folder, so the file has to be
 * chosen by hand. Its keys are plain "name:value" text, described by the community at minecraft.wiki; Mojang does not document
 * them and can change them. The file says where button number 1, 2 or 3 is, not what it does: [crosshair] and [classic] are this
 * app's reading of the default places, which is why the result opens in the editor before it is used.
 */
object Bedrock {
    data class Result(val layout: Layout, val taken: List<String>, val guessed: Boolean)

    private val crosshair = listOf(Act.SNEAK, Act.USE, Act.ATTACK, Act.SPRINT, Act.JUMP)
    private val classic = listOf(Act.SNEAK, Act.USE, Act.JUMP)

    fun looksLikeIt(text: String) = text.lineSequence().any { it.startsWith("gfx_moveStick") || it.startsWith("gfx_touch") || it.startsWith("ctrl_interactionModel") || it.startsWith("ctrl_sensitivity_touch") }

    fun read(text: String, screen: Screen): Result {
        val o = HashMap<String, String>()
        for (line in text.lineSequence()) { val i = line.indexOf(':'); if (i > 0) o[line.substring(0, i).trim()] = line.substring(i + 1).trim() }
        require(looksLikeIt(text)) { "Ese archivo no tiene controles táctiles de Bedrock. Buscá options.txt en la carpeta minecraftpe." }
        fun num(k: String) = o[k]?.toFloatOrNull()?.takeIf { it.isFinite() }
        fun on(k: String) = o[k] == "1" || o[k] == "true"
        val taken = ArrayList<String>()

        val model = num("ctrl_interactionModel")?.toInt() ?: 0
        val dpad = model == 2
        val aim = if (model == 1) Aim.CROSSHAIR else Aim.TAP
        taken += when (model) { 1 -> "Joystick y mira"; 2 -> "Flechas y tocar"; else -> "Joystick y tocar" }

        var l = Presets.of(if (dpad) Preset.CLASSIC else Preset.CUSTOM).copy(
            id = "", name = "Mi Bedrock", base = if (dpad) Preset.CLASSIC else Preset.CUSTOM, aim = aim,
            move = if (dpad) MoveStyle.DPAD else if (o["ctrl_staticJoystick"] == "0") MoveStyle.FREE_STICK else MoveStyle.STICK,
        )
        if ("ctrl_sprintonmovement" in o) { l = l.copy(sprintByPushing = on("ctrl_sprintonmovement")); taken += "Correr con el joystick" }
        num("ctrl_sensitivity_touch")?.let { l = l.copy(sensitivity = (it / 0.6f).coerceIn(0.2f, 4f)); taken += "Sensibilidad" }
        if ("gfx_showToggleCameraPerspectiveButton" in o) l = l.show(Act.PERSPECTIVE, on("gfx_showToggleCameraPerspectiveButton"))
        if ("gfx_showBlockSelectButton" in o) l = l.show(Act.PICK, on("gfx_showBlockSelectButton"))

        l = l.show(Act.DROP, false) // Bedrock has no such button: it would land on top of what is brought from there

        var guessed = false
        fun place(prefix: String, act: Act, base: Float) {
            val x = num(prefix + "X"); val y = num(prefix + "Y")
            if (x == null || y == null) return
            val item = l.item(act)!!.copy(size = (base * (num(prefix + "Scale") ?: 1f)).coerceIn(Layout.MIN_SIZE, Layout.MAX_SIZE), opacity = (num(prefix + "Opacity") ?: 1f).coerceIn(0.1f, 1f), visible = true)
            l = l.with(Placer.at(item, x.coerceIn(0f, 1f) * screen.width, y.coerceIn(0f, 1f) * screen.height, l, screen))
            taken += act.label
        }
        if (dpad) {
            place("gfx_touchDpad", Act.MOVE, 168f)
            classic.forEachIndexed { i, a -> if (num("gfx_classicButton${i + 1}X") != null) guessed = true; place("gfx_classicButton${i + 1}", a, 58f) }
        } else {
            place("gfx_moveStick", Act.MOVE, 136f)
            crosshair.forEachIndexed { i, a -> if (num("gfx_touchButton${i + 1}X") != null) guessed = true; place("gfx_touchButton${i + 1}", a, 58f) }
        }
        num("gfx_thumbstickopacity")?.let { v -> if (!dpad) l = l.with(l.item(Act.MOVE)!!.copy(opacity = v.coerceIn(0.1f, 1f))) }
        return Result(l.copy(opacity = 0.8f).checked(), taken.distinct(), guessed)
    }

    private fun Layout.show(a: Act, visible: Boolean) = with(item(a)!!.copy(visible = visible))
}
