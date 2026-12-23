#version 300 es
precision highp float;
// Dust that falls: each grain is born far away, spirals in faster and faster, and goes out before the horizon.
uniform vec2 uRes;
uniform vec2 uCenter;
uniform float uScale;
uniform float uRoll;
uniform float uElev;
uniform float uTime;
uniform float uEnergy;
uniform float uSize;
out float vLight;
float h(float n) { return fract(sin(n * 91.3458) * 47453.5453); }
void main() {
    float id = float(gl_VertexID);
    float life = 26.0 + 34.0 * h(id + 0.3);
    float k = fract(uTime / life + h(id));
    float born = 9.0 + 12.0 * h(id + 5.0 + floor(uTime / life + h(id)));
    float r = 2.75 + (born - 2.75) * pow(1.0 - k, 0.62);
    float a = h(id + 11.0) * 6.2831853 + 5.5 * (pow(1.0 - k, -0.45) - 1.0) + 0.6 * k;
    float lift = (h(id + 23.0) - 0.5) * 0.20 * r;
    vec3 p = vec3(cos(a) * r, lift, sin(a) * r);
    float ce = cos(uElev), se = sin(uElev);
    float depth = -se * p.y + ce * p.z;
    vec2 q = vec2(p.x, ce * p.y + se * p.z);
    q *= 46.0 / (46.0 + depth);
    q = vec2(cos(uRoll) * q.x - sin(uRoll) * q.y, sin(uRoll) * q.x + cos(uRoll) * q.y);
    bool hidden = depth > 0.0 && length(q) < 3.1;
    vec2 at = uCenter + q * uScale;
    gl_Position = vec4(at / uRes * 2.0 - 1.0, 0.0, 1.0);
    float size = uSize * (0.7 + 1.3 * h(id + 31.0)) * (1.0 - depth * 0.016);
    gl_PointSize = max(size, 1.0);
    vLight = hidden ? 0.0 : smoothstep(0.0, 0.12, k) * smoothstep(1.0, 0.93, k) * (0.16 + 0.5 * pow(h(id + 41.0), 3.0)) * (1.0 + uEnergy) * min(size, 1.0);
}
