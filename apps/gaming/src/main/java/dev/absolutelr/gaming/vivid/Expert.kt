package dev.absolutelr.gaming.vivid

import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * HyperOS keeps the sliders of «Esquema de colores › Ajustes avanzados» in one of its settings, as
 * `{"color_gamut":2,"color_r":255,"color_g":255,"color_b":255,"color_hue":0,"color_saturation":0,"color_value":0,"contrast_ratio":0,"gamma":220}`,
 * and paints the screen with them when its scheme is the advanced one. No Android here.
 */
object Expert {
    const val SATURATION = "color_saturation"
    const val CONTRAST = "contrast_ratio"
    private const val MOST = 50

    fun knows(text: String?): Boolean = parse(text)?.has(SATURATION) == true
    private fun parse(text: String?): JSONObject? = try { text?.takeIf { it.trimStart().startsWith("{") }?.let { JSONObject(it) } } catch (_: Exception) { null }

    /** The same sliders at the same places, however HyperOS writes them. */
    fun same(a: String?, b: String?): Boolean {
        val x = parse(a) ?: return false; val y = parse(b) ?: return false
        return x.length() == y.length() && x.keys().asSequence().all { y.has(it) && x.optInt(it) == y.optInt(it) }
    }

    /** The same sliders with more colour, and everything else as the person has it. [intensity]: 0–100. Brightness and temperature are not touched. */
    fun with(text: String, intensity: Int): String? {
        val o = parse(text) ?: return null
        if (!o.has(SATURATION)) return null
        val k = intensity.coerceIn(0, 100) / 100f
        val was = o.optInt(SATURATION).coerceIn(-MOST, MOST)
        o.put(SATURATION, (was + (MOST - was) * k).roundToInt())
        if (o.has(CONTRAST)) { val c = o.optInt(CONTRAST).coerceIn(-MOST, MOST); o.put(CONTRAST, (c + (MOST - c) * k * 0.25f).roundToInt()) }
        return o.toString()
    }
}
