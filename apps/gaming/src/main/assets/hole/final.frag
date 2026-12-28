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
in vec2 vUv;
out vec4 oColor;
float hash(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }
vec3 soft(sampler2D t, vec2 uv) {   // the glow is tiny: a tent filter hides its texels
    vec2 h = 0.5 / vec2(textureSize(t, 0));
    return 0.25 * (texture(t, uv + h).rgb + texture(t, uv - h).rgb + texture(t, uv + vec2(h.x, -h.y)).rgb + texture(t, uv + vec2(-h.x, h.y)).rgb);
}
void main() {
    vec3 c = texture(uScene, vUv).rgb + (texture(uGlow, vUv).rgb * 0.26 + soft(uWide, vUv) * 0.16) * (1.0 - 0.985 * texture(uCover, vUv).z);   // nothing shines from inside the horizon: the core is the blackest thing on the screen
    c *= uGain;
    vec2 q = vUv;
    float s = uShade.x * smoothstep(uReach, uReach - 0.42, q.x) + uShade.y * smoothstep(0.58, 1.0, q.x) + uShade.z * smoothstep(0.72, 1.0, q.y) + uShade.w * smoothstep(0.36, 0.0, q.y);
    c *= 1.0 - clamp(s, 0.0, 0.94);
    c = c * (1.0 + c * 0.14) / (1.0 + c * 0.92);       // soft shoulder
    c = pow(c * 0.84, vec3(1.0 / 1.35));              // darker middle tones: what is left are the rings, over deep black
    c = max(mix(vec3(dot(c, vec3(0.25, 0.60, 0.15))), c, 1.16), 0.0);
    c = c * (1.0 - uBlack);
    c += (hash(gl_FragCoord.xy) - 0.5) / 255.0;        // no bands in the dark
    oColor = vec4(c, 1.0);
}
