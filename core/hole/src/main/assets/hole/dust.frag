#version 300 es
precision mediump float;
in float vLight;
out vec4 oColor;
void main() {
    vec2 p = gl_PointCoord * 2.0 - 1.0;
    oColor = vec4(vec3(0.42, 0.62, 1.35) * vLight * max(1.0 - dot(p, p), 0.0), 1.0);
}
