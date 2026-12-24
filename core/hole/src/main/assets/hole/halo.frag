#version 300 es
precision highp float;
// The two glows in one texture, so that the full-size pass reads it once. The wide one is tiny: a tent filter hides its texels.
uniform mediump sampler2D uGlow;
uniform mediump sampler2D uWide;
in vec2 vUv;
out vec4 oColor;
void main() {
    vec2 h = 0.5 / vec2(textureSize(uWide, 0));
    vec3 w = texture(uWide, vUv + h).rgb + texture(uWide, vUv - h).rgb + texture(uWide, vUv + vec2(h.x, -h.y)).rgb + texture(uWide, vUv + vec2(-h.x, h.y)).rgb;
    oColor = vec4(texture(uGlow, vUv).rgb * 0.38 + w * 0.075, 1.0);
}
