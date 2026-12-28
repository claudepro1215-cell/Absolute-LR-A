#version 300 es
precision highp float;
// The picture is already on the screen, with its tone: what a grain adds is the difference that it makes there.
uniform vec4 uP[14];
in float vLight;
in vec3 vBehind;
out vec4 oColor;
vec3 tone(vec3 c) {
    c = c * (1.0 + c * 0.14) / (1.0 + c * 0.92);
    c = pow(c, vec3(1.0 / 1.9));
    return max(mix(vec3(dot(c, vec3(0.25, 0.60, 0.15))), c, 1.16), 0.0);
}
void main() {
    vec2 p = gl_PointCoord * 2.0 - 1.0;
    vec3 light = mix(vec3(0.72, 0.73, 0.76), vec3(0.42, 0.62, 1.35), uP[13].w) * vLight * max(1.0 - dot(p, p), 0.0);
    oColor = vec4(max(tone(vBehind + light) - tone(vBehind), 0.0) * (1.0 - uP[5].y), 1.0);
}
