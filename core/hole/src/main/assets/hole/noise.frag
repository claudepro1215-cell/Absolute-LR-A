#version 300 es
precision highp float;
// Runs once. Tileable noise for the disk and the nebula: R = streaks (fine along the radius, long along the orbit),
// G = clouds, B = filaments, A = broken strokes, as of dust combed along the orbit.
in vec2 vUv;
out vec4 oNoise;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
float value(vec2 p, vec2 period, float seed) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float a = hash(mod(i, period) + seed), b = hash(mod(i + vec2(1, 0), period) + seed);
    float c = hash(mod(i + vec2(0, 1), period) + seed), d = hash(mod(i + vec2(1, 1), period) + seed);
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}
float fbm(vec2 uv, vec2 cells, float seed) {
    float s = 0.0, w = 0.5;
    for (int i = 0; i < 5; i++) { s += w * value(uv * cells, cells, seed + float(i) * 17.0); cells *= 2.0; w *= 0.5; }
    return s / 0.97;
}
// Strokes lying along x. Each row starts wherever it wants: on a grid they would read as a woven cloth.
float line(float x, float cells, float seed) {
    float i = floor(x), f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(hash(vec2(mod(i, cells), seed)), hash(vec2(mod(i + 1.0, cells), seed)), f);
}
float strokes(vec2 uv, float cells, float rows, float seed) {
    float y = uv.y * rows, j = floor(y), f = fract(y);
    f = f * f * (3.0 - 2.0 * f);
    float a = mod(j, rows) + seed, b = mod(j + 1.0, rows) + seed;
    return mix(line((uv.x + hash(vec2(a, 5.0))) * cells, cells, a), line((uv.x + hash(vec2(b, 5.0))) * cells, cells, b), f);
}
void main() {
    float streak = fbm(vUv, vec2(3.0, 22.0), 3.0);
    float cloud = fbm(vUv, vec2(5.0, 5.0), 71.0);
    float ridge = 1.0 - abs(2.0 * fbm(vUv, vec2(4.0, 9.0), 131.0) - 1.0);
    vec2 lean = vec2(vUv.x, vUv.y + vUv.x);
    float broken = strokes(lean, 19.0, 47.0, 211.0) * 0.26 + strokes(lean, 43.0, 109.0, 307.0) * 0.40 + strokes(lean, 101.0, 229.0, 547.0) * 0.34;
    float gathered = value(vUv * vec2(9.0, 7.0), vec2(9.0, 7.0), 251.0);
    oNoise = vec4(streak, cloud, ridge * ridge, smoothstep(0.24, 0.82, broken + 0.24 * (gathered - 0.5)));
}
