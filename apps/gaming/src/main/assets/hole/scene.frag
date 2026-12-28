#version 300 es
precision highp float;
precision highp sampler2D;
// The living part, every frame: matter turning in the disk, stars drifting behind the lens. Only texture reads and a little
// arithmetic, because the bent paths of light are already known.
uniform sampler2D uHits;
uniform sampler2D uSky;
uniform sampler2D uCover;
uniform sampler2D uNoise;
uniform float uTime;     // s, never goes back
uniform float uSpin;     // turned phase of the disk: grows faster when there is energy
uniform float uEnergy;   // 0 calm … 1 starting a game
uniform float uShift;    // 0 … 1 redshift that answers to a drop of performance
uniform float uWave;     // radius of the light front, < 0 = none
uniform float uReveal;   // 0 … 1 opening
uniform float uOuter;
uniform float uElev;
uniform float uSkyGain;
out vec4 oColor;

const float INNER = 2.45;
const float TAU = 6.2831853;

float hash1(vec3 p) { p = fract(p * 0.1031); p += dot(p, p.zyx + 31.32); return fract((p.x + p.y) * p.z); }

vec3 unocta(vec2 e) {
    vec3 v = vec3(e, 1.0 - abs(e.x) - abs(e.y));
    if (v.z < 0.0) v.xy = (1.0 - abs(v.yx)) * vec2(v.x >= 0.0 ? 1.0 : -1.0, v.y >= 0.0 ? 1.0 : -1.0);
    return normalize(v);
}

vec3 stars(vec3 d, float cells, float keep, float px) {
    vec3 q = d * cells, c = floor(q);
    float h = hash1(c);
    if (h > keep) return vec3(0.0);
    vec3 at = c + 0.3 + 0.4 * vec3(hash1(c + 7.1), hash1(c + 13.7), hash1(c + 29.3));
    float dist = length(normalize(at) * cells - q);
    float mag = pow(hash1(c + 3.3), 6.0);
    float size = max(0.030 + 0.050 * mag, px * cells * 0.75);
    if (size > 0.24) return vec3(0.0);                     // the lens squeezes the sky here: less than a pixel each
    float glow = exp(-dist * dist / (size * size)) * min(1.0, pow((0.030 + 0.050 * mag) / size, 1.2));
    float beat = 0.84 + 0.16 * sin(uTime * (0.4 + 1.3 * h / keep) + h * 900.0);
    return mix(vec3(1.0, 0.46, 0.40), vec3(1.0, 0.93, 0.90), hash1(c + 17.0)) * glow * (0.10 + 1.9 * mag) * beat;
}

/** Light of the disk at a point of its plane. a = how much it hides what is behind. */
vec4 disk(vec2 at, float order) {
    float r = length(at);
    float x = (r - INNER) / (uOuter - INNER);
    if (x > 1.0 || r < INNER * 0.9) return vec4(0.0);
    float phi = atan(at.y, at.x);
    float lr = log(r);
    float turn = 5.2 * pow(r, -1.5);                       // Kepler: the inside goes faster
    // The shear would wind the pattern up for ever: two copies that restart out of step hide the reset.
    float cycle = uSpin / 26.0;
    float f0 = fract(cycle), f1 = fract(cycle + 0.5);
    float w = abs(2.0 * f0 - 1.0);
    vec2 g = vec2(length(dFdx(at)), length(dFdy(at)));
    float lod = clamp(log2(max(g.x, min(g.y, 0.35)) / r * 150.0) , 0.0, 5.0) + order * 0.7;
    float u0 = (phi + turn * (f0 - 0.5) * 26.0) / TAU, u1 = (phi + turn * (f1 - 0.5) * 26.0) / TAU;
    vec4 a = textureLod(uNoise, vec2(u0, lr * 0.62 + 0.13 * floor(cycle)), lod);
    vec4 b = textureLod(uNoise, vec2(u1 + 0.37, lr * 0.62 + 0.13 * floor(cycle + 0.5) + 0.31), lod);
    vec4 n = mix(a, b, w);
    float fine = mix(textureLod(uNoise, vec2(u0 * 2.0, lr * 2.3), lod + 1.0).x, textureLod(uNoise, vec2(u1 * 2.0, lr * 2.3 + 0.4), lod + 1.0).x, w);

    float body = smoothstep(0.0, 0.045, x) * pow(1.0 - x, 1.55);
    float lanes = 0.55 + 0.45 * sin(lr * 24.0 + n.y * 6.0);
    float thread = smoothstep(0.52, 0.86, fine) * smoothstep(0.25, 0.8, n.x);
    float matter = body * (0.07 + 1.75 * pow(n.x, 2.3) * lanes + 0.55 * n.z * fine + 1.5 * thread);
    float heat = pow(INNER / r, 1.35);

    // Doppler: the side that comes towards you is brighter and hotter, the one that leaves, dimmer.
    float v = sqrt(0.5 / max(r - 1.0, 0.6));
    float los = v * (at.x / r) * -cos(uElev);
    float dop = sqrt(max(1.0 - 1.5 / r, 0.05)) / (1.0 - los);
    float beam = pow(dop, 2.3);

    float t = clamp(heat * (0.72 + 0.4 * n.x) * dop * (1.0 + 0.35 * uEnergy), 0.0, 1.6);
    vec3 cold = vec3(0.085, 0.001, 0.002), mid = vec3(0.62, 0.006, 0.013), hot = vec3(1.95, 0.085, 0.060), white = vec3(2.70, 1.15, 0.78);   // embers, and only the very edge gets to white
    vec3 c = mix(cold, mid, smoothstep(0.05, 0.38, t));
    c = mix(c, hot, smoothstep(0.42, 0.92, t));
    c = mix(c, white, smoothstep(0.96, 1.55, t));

    // a drop of performance: the light loses energy, falls out of what can be seen, and the outer disk goes out for a moment
    c = mix(c, vec3(0.26, 0.085, 0.030) * (0.35 + t), uShift * smoothstep(0.02, 0.55, x) * 0.90);

    float e = matter * beam * (1.55 + 1.5 * heat) * (1.0 + 0.8 * uEnergy);
    if (uWave > 0.0) { float d = (r - uWave) / 0.75; e += exp(-d * d) * (0.5 + n.x) * 1.5 * smoothstep(uOuter, uOuter * 0.6, r); }
    float open = smoothstep(0.0, 0.25, uReveal * 1.25 - x);
    return vec4(c * e, clamp(matter * 1.15, 0.0, 0.94)) * open;
}

void main() {
    ivec2 px = ivec2(gl_FragCoord.xy);
    vec4 hits = texelFetch(uHits, px, 0);
    vec4 cover = texelFetch(uCover, px, 0);
    vec2 e = texelFetch(uSky, px, 0).xy;

    vec3 col = vec3(0.0);
    float through = 1.0;
    vec4 d1 = disk(hits.xy, 0.0) * cover.x;
    vec4 d2 = disk(hits.zw, 1.0) * cover.y;
    col += d1.rgb;
    through *= 1.0 - d1.a;
    col += d2.rgb * through;
    through *= 1.0 - d2.a;

    float open = 1.0 - cover.z;
    if (open * through > 0.002) {
        vec3 dir = unocta(e);
        float a = uTime * 0.0035;
        dir = vec3(cos(a) * dir.x + sin(a) * dir.z, dir.y, -sin(a) * dir.x + cos(a) * dir.z);
        vec2 de = vec2(length(dFdx(e)), length(dFdy(e)));
        float w = clamp(max(de.x, de.y), 0.0004, 0.006);
        vec3 s = stars(dir, 30.0, 0.13, w) + stars(dir.zxy, 71.0, 0.05, w) * 0.55;
        // nebula: a trace of red, almost nothing: the ground is black
        vec2 nv = dir.xy * 0.62 + vec2(0.17, 0.41);
        float cloud = textureLod(uNoise, nv, 1.0).y, veil = textureLod(uNoise, nv * 2.3 + 0.2, 1.0).z;
        float neb = smoothstep(0.50, 1.0, cloud) * (0.25 + 0.75 * veil);
        s += neb * vec3(0.0085, 0.0005, 0.0009) + vec3(0.0004, 0.0001, 0.0001);
        col += s * open * through * uSkyGain * smoothstep(0.0, 0.5, uReveal);
    }
    float ringOn = smoothstep(0.05, 0.45, uReveal);
    col += cover.w * mix(vec3(1.95, 0.20, 0.15), vec3(0.62, 0.22, 0.10), uShift * 0.7) * (0.85 + 0.5 * uEnergy) * ringOn * mix(1.0, through, 0.65);
    oColor = vec4(col, 1.0);
}
