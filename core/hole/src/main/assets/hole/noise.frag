#version 300 es
precision highp float;
// Runs once. Tileable noise for the disk and the nebula: R = streaks (fine along the radius, long along the orbit),
// G = clouds, B = filaments, A = grain.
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
void main() {
    float streak = fbm(vUv, vec2(3.0, 22.0), 3.0);
    float cloud = fbm(vUv, vec2(5.0, 5.0), 71.0);
    float ridge = 1.0 - abs(2.0 * fbm(vUv, vec2(4.0, 9.0), 131.0) - 1.0);
    oNoise = vec4(streak, cloud, ridge * ridge, hash(gl_FragCoord.xy + 9.0));
}
