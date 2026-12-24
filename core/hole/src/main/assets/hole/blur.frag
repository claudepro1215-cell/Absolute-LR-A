#version 300 es
precision mediump float;
// Quarter-size glow. First pass (uKnee > 0) keeps only the brightest light.
uniform mediump sampler2D uTex;
uniform highp vec2 uStep;
uniform float uKnee;
in highp vec2 vUv;
out vec4 oColor;
vec3 pick(highp vec2 uv) { vec3 c = texture(uTex, uv).rgb; return uKnee > 0.0 ? c * smoothstep(0.0, uKnee, max(c.r, max(c.g, c.b))) : c; }
void main() {
    vec3 s = pick(vUv) * 0.1964;
    s += (pick(vUv + uStep * 1.411) + pick(vUv - uStep * 1.411)) * 0.2969;
    s += (pick(vUv + uStep * 3.294) + pick(vUv - uStep * 3.294)) * 0.0945;
    s += (pick(vUv + uStep * 5.176) + pick(vUv - uStep * 5.176)) * 0.0104;
    oColor = vec4(s, 1.0);
}
