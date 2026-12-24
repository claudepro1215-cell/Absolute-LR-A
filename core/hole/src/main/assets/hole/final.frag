#version 300 es
precision highp float;
// Scene + glow, tone, and the shade that keeps the data readable where the interface asks for it.
uniform sampler2D uScene;
uniform sampler2D uGlow;
uniform sampler2D uWide;
uniform sampler2D uCover;
uniform float uGain;
uniform vec4 uShade;    // darkening at the left, right, top, bottom
uniform float uReach;   // how far the left shade goes, as a fraction of the width
uniform float uBlack;   // 0 … 1 swallowed by the horizon
uniform float uGlass;   // over 0 = only the light, over transparency, and how much of it: how bright a point is, is how much it covers
uniform vec3 uZoom;     // point that stays still, and how much closer everything looks around it
in vec2 vUv;
out vec4 oColor;
float hash(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }
vec3 soft(sampler2D t, vec2 uv) {   // the glow is tiny: a tent filter hides its texels
    vec2 h = 0.5 / vec2(textureSize(t, 0));
    return 0.25 * (texture(t, uv + h).rgb + texture(t, uv - h).rgb + texture(t, uv + vec2(h.x, -h.y)).rgb + texture(t, uv + vec2(-h.x, h.y)).rgb);
}
void main() {
    // getting closer by enlarging the finished picture: the paths of light do not have to be computed again
    vec2 at = uZoom.xy + (vUv - uZoom.xy) / uZoom.z;
    vec3 c = texture(uScene, at).rgb + (texture(uGlow, at).rgb * 0.38 + soft(uWide, at) * 0.30) * (1.0 - 0.80 * texture(uCover, at).z);   // nothing shines from inside the horizon
    c *= uGain;
    vec2 q = vUv;
    float s = uShade.x * smoothstep(uReach, uReach - 0.42, q.x) + uShade.y * smoothstep(0.58, 1.0, q.x) + uShade.z * smoothstep(0.72, 1.0, q.y) + uShade.w * smoothstep(0.36, 0.0, q.y);
    c *= 1.0 - clamp(s, 0.0, 0.94);
    c = c * (1.0 + c * 0.14) / (1.0 + c * 0.92);       // soft shoulder
    c = pow(c, vec3(1.0 / 1.9));
    c = max(mix(vec3(dot(c, vec3(0.25, 0.60, 0.15))), c, 1.16), 0.0);
    c = c * (1.0 - uBlack);
    c += (hash(gl_FragCoord.xy) - 0.5) / 255.0;        // no bands in the dark
    if (uGlass > 0.0) {
        c = clamp(c, 0.0, 1.0);
        float a = clamp(dot(c, vec3(0.20, 0.50, 1.15)) - 0.0314, 0.0, 1.0);
        oColor = vec4(min(c * vec3(0.74, 0.86, 1.10), 1.0) * a, a) * uGlass;
    } else oColor = vec4(c, 1.0);
}
