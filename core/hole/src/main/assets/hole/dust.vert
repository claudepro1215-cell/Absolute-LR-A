#version 300 es
precision highp float;
// Dust that falls: each grain is born far away, spirals in faster and faster, and goes out before the horizon.
uniform vec4 uP[20];           // the same as in hole.frag
uniform vec4 uGrain;           // size, how many, where they write
uniform highp sampler2D uSmall;      // the picture without dust, small: what each grain passes over
uniform highp sampler2D uHalo;
out float vLight;
out vec3 vBehind;
const float HOUR = 3600.0;
// Now and then the dust gathers over the dark and writes L and R: the strokes, one after another, from (x, y) to (z, w).
const vec4 STROKE[8] = vec4[8](
    vec4(0.00, 1.0, 0.00, 0.0), vec4(0.00, 0.0, 0.52, 0.0), vec4(0.86, 0.0, 0.86, 1.0), vec4(0.86, 1.0, 1.18, 1.0),
    vec4(1.18, 1.0, 1.36, 0.76), vec4(1.36, 0.76, 1.18, 0.5), vec4(1.18, 0.5, 0.86, 0.5), vec4(1.06, 0.5, 1.40, 0.0));
vec2 letter(float at) {
    float left = at * 4.38;
    for (int i = 0; i < 8; i++) {
        float len = distance(STROKE[i].xy, STROKE[i].zw);
        if (left <= len || i == 7) return mix(STROKE[i].xy, STROKE[i].zw, min(left / len, 1.0));
        left -= len;
    }
    return vec2(0.0);
}
float h(float n) { return fract(sin(n * 91.3458) * 47453.5453); }
void main() {
    float id = float(gl_VertexID);
    float lives = floor(HOUR / (26.0 + 34.0 * h(id + 0.3)) + 0.5);   // whole lives in an hour: the clock starts again then
    float age = uP[3].w / HOUR * lives + h(id);
    float k = fract(age);
    float born = 9.0 + 12.0 * h(id + 5.0 + mod(floor(age), lives));
    float r = 2.75 + (born - 2.75) * pow(1.0 - k, 0.62);
    float a = h(id + 11.0) * 6.2831853 + 5.5 * (pow(1.0 - k, -0.45) - 1.0) + 0.6 * k;
    float lift = (h(id + 23.0) - 0.5) * 0.20 * r;
    vec3 p = vec3(cos(a) * r, lift, sin(a) * r);
    float ce = uP[1].w, se = uP[1].z;
    float depth = -se * p.y + ce * p.z;
    vec2 q = vec2(p.x, ce * p.y + se * p.z);
    q *= 46.0 / (46.0 + depth);
    q = vec2(uP[1].x * q.x - uP[1].y * q.y, uP[1].y * q.x + uP[1].x * q.y);
    bool hidden = depth > 0.0 && length(q) < 3.1;
    vec2 uv = (uP[0].xy + q * uP[0].z) * uP[7].xy;
    float size = uGrain.x * (0.7 + 1.3 * h(id + 31.0)) * (1.0 - depth * 0.016);
    // each grain leaves, and comes back, in its own moment
    float write = smoothstep(0.0, 1.0, clamp(uP[12].w * 1.5 - 0.5 * h(id + 57.0), 0.0, 1.0));
    if (write > 0.0) {
        vec2 at = letter((id + 0.5) / uGrain.y) - vec2(0.70, 0.5);
        uv = mix(uv, uGrain.zw + at * 0.072 * vec2(uP[7].x / uP[7].y, 1.0), write);
        size = mix(size, uGrain.x * 1.7, write);
    }
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
    gl_PointSize = max(size, 1.0);
    vec4 shade = uP[6];
    float s = shade.x * smoothstep(uP[5].z, uP[5].z - 0.42, uv.x) + shade.y * smoothstep(0.58, 1.0, uv.x) + shade.z * smoothstep(0.72, 1.0, uv.y) + shade.w * smoothstep(0.36, 0.0, uv.y);
    float gain = uP[5].x * (1.0 - clamp(s, 0.0, 0.94));
    vLight = hidden ? 0.0 : smoothstep(0.0, 0.12, k) * smoothstep(1.0, 0.93, k) * (0.16 + 0.5 * pow(h(id + 41.0), 3.0)) * (1.0 + uP[2].w) * min(size, 1.0) * gain;
    vLight = mix(vLight, 0.62 + 0.20 * sin(uP[3].w * 2.0 + id), write);
    vBehind = (textureLod(uSmall, uv, 0.0).rgb + textureLod(uHalo, uv, 0.0).rgb) * gain;
}
