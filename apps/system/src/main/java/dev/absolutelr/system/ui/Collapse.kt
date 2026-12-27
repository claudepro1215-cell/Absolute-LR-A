package dev.absolutelr.system.ui

import android.graphics.RuntimeShader
import android.util.Log
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

/**
 * The way out of the hole: its own light winds up, falls into the centre and ends in a point. And the way in, which is the same one
 * backwards: a point of light that unwinds until it is the whole hole. It is done over the picture that is already there, the live one or
 * the still one, in the same frame as the panel: nothing has to be drawn again by the engine, which rests while the panel moves. It
 * only exists while the panel moves.
 */
internal class Collapse {
    // a fault here would close the app, and the service with it: without the shader it just gets smaller
    private val shader = try { RuntimeShader(SOURCE) } catch (e: Throwable) { Log.w("LrPanel", "no collapse here", e); null }

    val works get() = shader != null

    /** [cx], [cy] and [shadow]: where the hole is and how big, as in its pose. */
    fun at(fall: Float, size: Size, cx: Float, cy: Float, shadow: Float): RenderEffect? {
        val s = shader ?: return null
        s.setFloatUniform("size", size.width, size.height)
        s.setFloatUniform("centre", cx * size.width, cy * size.height)
        s.setFloatUniform("shadow", shadow * size.height)
        s.setFloatUniform("fall", fall)
        return android.graphics.RenderEffect.createRuntimeShaderEffect(s, "hole").asComposeRenderEffect()
    }

    private companion object {
        const val SOURCE = """
uniform shader hole;
uniform float2 size;
uniform float2 centre;
uniform float shadow;
uniform float fall;

float soft(float a, float b, float x) { float t = clamp((x - a) / (b - a), 0.0, 1.0); return t * t * (3.0 - 2.0 * t); }

half4 main(float2 p) {
    float2 d = p - centre;
    float r = length(d);
    // everything goes in: what is seen here was further out, and what is near the edge goes before
    float small = max(1.0 - pow(clamp(fall / 0.93, 0.0, 1.0), 1.7), 0.004);
    float far = r / small;
    // and it turns more the closer it is, like water going down
    float turn = 3.4 * pow(fall, 1.4) * shadow * small / (0.35 * shadow * small + r) + 1.5 * fall * fall;
    float c = cos(turn), s = sin(turn);
    float2 at = r > 0.001 ? float2(c * d.x - s * d.y, s * d.x + c * d.y) / r * far : float2(0.0);
    // half of it is beyond the screen, and nobody drew it: its reflection takes its place
    float2 q = centre + at;
    q.x = q.x > size.x ? 2.0 * size.x - q.x : q.x;
    // the edges of the picture come into sight as it gets smaller: they cannot be a straight line
    float wide = max(0.30 * soft(0.0, 0.22, fall), 0.0005);
    float edge = soft(0.0, wide, q.x / size.x) * soft(0.0, wide * 0.6, q.y / size.y) * soft(0.0, wide * 0.6, 1.0 - q.y / size.y);
    half4 h = hole.eval(clamp(q, float2(0.0), size)) * half(edge);
    // squeezed light is brighter, until it goes past the horizon
    h *= half((1.0 + 1.2 * fall) * (1.0 - soft(0.86, 0.98, fall)));
    // the last thing that is seen: a point of light on the edge of the screen
    float beat = soft(0.60, 0.88, fall) * (1.0 - soft(0.90, 1.0, fall));
    float a = r / (shadow * 0.13);
    float spark = beat * (0.9 * exp(-a * a) + 0.35 * exp(-a * 0.8));
    half4 l = half4(half3(0.55, 0.72, 1.0) * half(spark), half(spark));
    return clamp(h + l * (1.0 - h.a), half4(0.0), half4(1.0));
}
"""
    }
}
