#version 300 es
precision highp float;
precision highp int;
// The whole hole in one pass, at any size and with no picture in between. Where the light comes from is not worked out here: a photon
// around a hole that does not turn stays in a plane, so its path only depends on how far from the centre it is aimed (b) and on the
// angle that it has gone round. Lens.kt works out all of them once, in a small table, and here every pixel asks for its own.
//
// Built twice: as it is, straight to the screen; and with SMALL, only the light, for the glow.
uniform highp sampler2D uLens;     // b/r after going round a, a + π and a + 2π, and the angle at which the photon leaves
uniform mediump sampler2D uNoise;
uniform mediump sampler2D uPlate;
uniform mediump sampler2D uHalo;
uniform vec4 uP[20];
#define CENTER uP[0].xy
#define SCALE uP[0].z          // px per radius of the hole
#define UNDER uP[0].w          // 1 = the camera is over the disk, -1 = under it
#define TURN uP[1].xy          // cos and sin of the roll
#define SE uP[1].z             // height of the camera over the disk: sin and cos
#define CE uP[1].w
#define OUTER uP[2].x
#define REVEAL uP[2].y         // 0 … 1 opening
#define WAVE uP[2].z           // radius of the light front, < 0 = none
#define ENERGY uP[2].w
#define PHASE uP[3].xy         // how far each of the two copies of the matter has turned
#define BLEND uP[3].z
#define TIME uP[3].w
#define ROWS uP[4].xy          // which part of the noise each copy uses
#define DRIFT uP[4].zw         // cos and sin of the turn of the sky
#define GAIN uP[5].x
#define BLACK uP[5].y
#define REACH uP[5].z
#define SKY uP[5].w
#define SHADE uP[6]            // darkening at the left, right, top, bottom
#define PIXEL uP[7].xy         // 1 / size of the picture
#define COLD uP[8].rgb
#define MID uP[9].rgb
#define HOT uP[10].rgb
#define WHITE uP[11].rgb
#define RING uP[12].rgb
#define NEBULA uP[13].rgb
// three worlds: the one that lives there and up to two that visit. Two vectors each:
//   its place from the centre of the hole and its size, in radii of the hole, and how far behind the hole it is (negative = before it);
//   what it is (0 = nothing, 0.5 = rock, 1 = gas, 2 = gas with rings, 3 = a comet, 4 = a probe), how much it has turned, its light, how much it leans.
#define WORLD(i) uP[14 + 2 * (i)]
#define NATURE(i) uP[15 + 2 * (i)]
out vec4 oColor;

const float D = 46.0;          // distance of the camera
const float INNER = 2.45;
const float PI = 3.14159265;
const float TAU = 6.2831853;
const float CRITICAL = 2.5980762;   // aimed closer than this, a photon does not come back
const float EDGE = 2.602230;       // the same, as it is seen from D
// must be the same as in Lens.kt
const vec2 LENS_AT = vec2(-4.874463, 7.293763);
const float LENS_FINE = 50.0;
const float RIM = 19.0;            // how soon the line goes out
const float RIM_GAIN = 4.2;
const float RIM_WHITE = 0.55;

vec4 lens(vec2 at) {
    vec2 size = vec2(textureSize(uLens, 0));
    vec2 t = clamp(at, 0.0, 1.0) * (size - 1.0);
#ifdef FILTERS
    return textureLod(uLens, (t + 0.5) / size, 0.0);
#else
    ivec2 i = ivec2(min(t, size - 2.0));
    vec2 f = t - vec2(i);
    return mix(mix(texelFetch(uLens, i, 0), texelFetch(uLens, i + ivec2(1, 0), 0), f.x),
               mix(texelFetch(uLens, i + ivec2(0, 1), 0), texelFetch(uLens, i + ivec2(1, 1), 0), f.x), f.y);
#endif
}

float hash1(vec3 p) { p = fract(p * 0.1031); p += dot(p, p.zyx + 31.32); return fract((p.x + p.y) * p.z); }

vec3 stars(vec3 d, float cells, float keep, float px) {
    vec3 q = d * cells, c = floor(q);
    float h = hash1(c);
    if (h > keep) return vec3(0.0);
    vec3 at = c + 0.3 + 0.4 * vec3(hash1(c + 7.1), hash1(c + 13.7), hash1(c + 29.3));
    float dist = length(normalize(at) * cells - q);
    float mag = pow(hash1(c + 3.3), 6.0);
    float size = max(0.030 + 0.050 * mag, px * cells * 1.15);
    if (size > 0.24) return vec3(0.0);                     // the lens squeezes the sky here: less than a pixel each
    float glow = exp(-dist * dist / (size * size)) * min(1.0, pow((0.030 + 0.050 * mag) / size, 1.2));
    // whole turns in an hour: the clock starts again then, and nothing jumps
    float beat = 0.84 + 0.16 * sin(TIME * (floor((0.4 + 1.3 * h / keep) * 572.9578) * 0.0017453293) + h * 900.0);
    return mix(vec3(0.30, 0.42, 1.0), vec3(0.85, 0.92, 1.0), hash1(c + 17.0)) * glow * (0.10 + 1.9 * mag) * beat;
}

/** Light of the disk at a point of its plane. a = how much it hides what is behind. */
vec4 disk(vec2 at, float r, vec2 g, float order) {
    float lr = log(r);
    float turned = atan(at.y, at.x) / TAU;
    float speed = 5.2 / (r * sqrt(r)) / TAU;               // Kepler: the inside goes faster
    // The shear would wind the pattern up for ever: two copies that restart out of step hide the reset.
    vec2 u = turned + speed * PHASE;
    float lod = log2(max(g.x, order > 0.0 ? g.y : min(g.y, 0.35)) / r * 300.0), more = lod + 1.0;   // the threads are twice as fine
    lod = clamp(lod, 0.0, 5.0) + order * 0.7; more = clamp(more, 0.0, 6.0) + order * 0.7;
    // colours and matter fit in half the precision, which this phone works out two at a time
    mediump vec4 n = mix(textureLod(uNoise, vec2(u.x, lr * 0.62 + ROWS.x), lod), textureLod(uNoise, vec2(u.y + 0.37, lr * 0.62 + ROWS.y), lod), BLEND);
    mediump float fine = mix(textureLod(uNoise, vec2(u.x * 2.0, lr * 2.3), more).x, textureLod(uNoise, vec2(u.y * 2.0, lr * 2.3 + 0.4), more).x, BLEND);

    // broken strokes of dust, as long as they are wide in the plane of the disk: seen from its edge, short and thin. The inside is so hot that it is only light
    mediump float loose = smoothstep(2.9, 5.0, r) * (1.0 - 0.6 * order), dust = 0.0;
    if (loose > 0.0) {
        float grit = clamp(log2(max(min(g.x, g.y) * 815.0, max(g.x, g.y) * 590.0) / r) + 0.2, 0.0, 5.0);
        dust = mix(textureLod(uNoise, vec2(u.x * 5.0, lr * 1.15 + ROWS.x), grit).w, textureLod(uNoise, vec2(u.y * 5.0, lr * 1.15 + ROWS.y), grit).w, BLEND);
    }

    mediump float lanes = 0.62 + 0.38 * sin(lr * 24.0 + n.y * 6.0);
    // thin dark rings where nothing is left
    mediump float groove = mix(0.26, 1.0, smoothstep(0.30, 0.47, fine)) * (1.0 - 0.72 * smoothstep(0.86, 0.985, sin(lr * 31.0 + n.y * 7.0 + 1.3)));
    mediump float thread = smoothstep(0.56, 0.86, fine) * smoothstep(0.25, 0.8, n.x);
    mediump float matter = (0.10 + 1.9 * pow(n.x, 1.9) * lanes + 0.35 * n.z * fine + 1.2 * thread) * groove;
    matter *= mix(1.0, 0.08 + 3.6 * dust * dust * dust, loose);
    float front = (1.0 - order) * smoothstep(0.10, -0.30, at.y / r);         // the side that passes before the hole

    float low = log(INNER * 0.9), span = log(OUTER) - low;
    float squeeze = max(g.x, g.y) / r / span;              // how much of the disk, from edge to edge, fits in this pixel
    mediump vec4 plate = textureLod(uPlate, vec2(turned, (lr - low) / span), log2(max(squeeze * float(textureSize(uPlate, 0).y), 1.0)));

    mediump float t = clamp(plate.x * (0.72 + 0.4 * n.x) * (1.0 + 0.35 * ENERGY), 0.0, 1.6);
    mediump vec3 c = mix(COLD, MID, smoothstep(0.05, 0.38, t));
    c = mix(c, HOT, smoothstep(0.42, 0.92, t));
    c = mix(c, WHITE, smoothstep(0.88, 1.45, t));

    mediump float e = matter * plate.y * (1.0 + 0.8 * ENERGY);
    e *= (1.0 + 6.5 * smoothstep(0.40, 1.10, plate.x) + 4.2 * order) * mix(exp(-0.42 * max(r - 4.2, 0.0)), 1.0, front);           // what comes towards you burns the picture
    if (WAVE > 0.0) { float d = (r - WAVE) / 0.75; e += exp(-d * d) * (0.5 + n.x) * 1.5 * smoothstep(OUTER, OUTER * 0.6, r); }
    float open = smoothstep(0.0, 0.25, REVEAL * 1.25 - (r - INNER) / (OUTER - INNER));
    // the second picture of the disk hugs the shadow: where all of it fits in a few px it would only make the edge look thick
    open *= mix(1.0, 0.30, order * smoothstep(0.015, 0.08, squeeze));
    return vec4(c * e, min((matter + front * loose * 0.9) * plate.z * 1.25, 0.96)) * open;
}

/**
 * One world, as seen at [e] from its centre, in radii of it. Its day is the side that looks at the bright part of the disk: before the hole that is
 * a thread of light on a black ball, and behind it, a full moon. rgb = its light, a = how much it hides.
 */
vec4 world(vec2 e, vec4 place, vec4 nature, float px) {
    float d = length(e), kind = nature.x;
    vec2 turn = vec2(cos(nature.w), sin(nature.w));
    vec2 own = vec2(turn.x * e.x + turn.y * e.y, turn.x * e.y - turn.y * e.x);
    if (kind > 2.5) {
        if (kind < 3.5) {                                       // a comet: the tail runs away along its own x
            float x = max(own.x, 0.0), wide = 0.55 + x * 0.16;
            float hair = 0.45 + 1.1 * textureLod(uNoise, vec2(own.x * 0.035 - nature.y, own.y / wide * 0.16), 1.0).x;
            float tail = exp(-x * 0.22) * exp(-own.y * own.y / (wide * wide)) * smoothstep(-0.6, 0.4, own.x) * hair * hair;
            float core = exp(-d * d * 2.2) * 5.0 + exp(-d * 1.5) * 0.55;
            return vec4(mix(HOT, WHITE, 0.6) * (core + tail * 0.75) * nature.z, 0.0);
        }
        // a probe: two panels, a body and a light that winks
        vec2 a = abs(own);
        float wing = clamp((0.13 - a.y) / px + 0.5, 0.0, 1.0) * clamp((1.0 - a.x) / px + 0.5, 0.0, 1.0) * step(0.26, a.x);
        float hull = clamp((0.20 - max(a.x, a.y * 0.72)) / px + 0.5, 0.0, 1.0);
        float wink = pow(max(sin(nature.y * TAU), 0.0), 40.0);
        vec3 c = HOT * (wing * (0.10 + 0.16 * step(0.5, fract(own.x * 5.0))) + hull * 0.42) + WHITE * wink * (exp(-d * d * 26.0) * 4.0 + exp(-d * 3.4) * 0.5);
        return vec4(c * nature.z, max(wing, hull) * 0.96);
    }
    vec3 sun = normalize(vec3(-TURN * 3.0 - place.xy, place.w + 0.6));
    float ball = clamp((1.0 - d) / px + 0.5, 0.0, 1.0);
    vec3 n = vec3(e, sqrt(max(1.0 - d * d, 0.0)));
    vec4 seen = vec4(0.0);
    if (ball > 0.0) {
        float day = dot(n, sun);
        float lon = atan(own.x, max(n.z, 1e-3)) / TAU + nature.y;
        vec4 skin = textureLod(uNoise, vec2(lon, asin(clamp(own.y, -1.0, 1.0)) * (kind < 1.5 ? 0.42 : 0.30) + place.z), 1.6);
        // gas in belts, or rock with its seas
        float ground = kind > 0.75 ? 0.30 + 0.85 * skin.x + 0.25 * (skin.z - 0.4) : 0.25 + 0.95 * skin.y * skin.y;
        float air = pow(1.0 - n.z, 3.0);
        vec3 c = mix(MID, HOT, 0.75) * ground * smoothstep(-0.05, 0.95, day) * (0.42 + 0.80 * n.z) + mix(HOT, WHITE, 0.4) * air * smoothstep(-0.25, 0.55, day) * 1.4;
        seen = vec4(c * nature.z * ball, ball);
    }
    if (kind > 1.5) {                                           // its rings
        vec3 up = vec3(-turn.y * 0.955, turn.x * 0.955, 0.297);
        vec3 at = vec3(e, -dot(up.xy, e) / up.z);
        float far = length(at), along = dot(at, sun);
        float dark = along < 0.0 && length(at - sun * along) < 1.0 ? 0.06 : 1.0;
        float band = smoothstep(1.28, 1.36, far) * smoothstep(2.25, 2.12, far) * (1.0 - 0.85 * smoothstep(0.05, 0.0, abs(far - 1.86)));
        band *= 0.35 + 0.75 * textureLod(uNoise, vec2(0.31, far * 0.55), 1.0).x;
        if (band > 0.0 && (at.z > 0.0 || d > 1.0)) {
            float k = band * 0.85;
            seen = vec4(seen.rgb * (1.0 - k) + mix(MID, HOT, 0.8) * band * dark * nature.z * (0.35 + 0.65 * abs(dot(up, sun))), seen.a + k - seen.a * k);
        }
    }
    return seen;
}

float hash(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }

void main() {
    vec2 p = (gl_FragCoord.xy - CENTER) / SCALE, here = p;
    p = vec2(TURN.x * p.x + TURN.y * p.y, (-TURN.y * p.x + TURN.x * p.y) * UNDER);
    float rho = max(length(p), 1e-3);
    vec2 q = p / rho;
    float b = rho * D / sqrt(D * D + rho * rho);
    float off = b - CRITICAL;
    vec4 path = lens(vec2((sign(off) * log(1.0 + abs(off) * LENS_FINE) - LENS_AT.x) / (LENS_AT.y - LENS_AT.x), atan(SE, -q.y * CE) / PI));

    // the two times that the photon goes through the plane of the disk, on opposite sides of the hole
    vec2 r = b / max(path.xy, b / 60.0);
    vec2 side = normalize(vec2(SE * q.x, q.y));
    vec2 at1 = side * r.x, at2 = side * -r.y;
    vec2 g1 = vec2(length(dFdx(at1)), length(dFdy(at1))), g2 = vec2(length(dFdx(at2)), length(dFdy(at2)));
    vec3 dir = vec3(q * sin(path.w), cos(path.w));
    float w = clamp(max(length(dFdx(dir)), length(dFdy(dir))), 0.0004, 0.006);

    // the edge of the shadow is a circle: how many px outside of it this one is, and so how much of the px is inside
    float px = (rho - EDGE) * SCALE;
    float gone = clamp(0.5 - px, 0.0, 1.0);

    vec3 col = vec3(0.0);
    float through = 1.0;
    if (r.x < OUTER && r.x > INNER * 0.9) { vec4 d = disk(at1, r.x, g1, 0.0); col = d.rgb; through = 1.0 - d.a; }
    if (r.y < OUTER && r.y > INNER * 0.9) { vec4 d = disk(at2, r.y, g2, 1.0); col += d.rgb * through; through *= 1.0 - d.a; }

    float open = 1.0 - gone;
    if (open * through * SKY > 0.002) {
        dir = vec3(DRIFT.x * dir.x + DRIFT.y * dir.z, dir.y, -DRIFT.y * dir.x + DRIFT.x * dir.z);
        vec3 s = stars(dir, 30.0, 0.13, w) + stars(dir.zxy, 71.0, 0.05, w) * 0.55;
        vec2 nv = dir.xy * 0.62 + vec2(0.17, 0.41);
        float cloud = textureLod(uNoise, nv, 1.0).y, veil = textureLod(uNoise, nv * 2.3 + 0.2, 1.0).z;
        s += (smoothstep(0.50, 1.0, cloud) * (0.25 + 0.75 * veil) + 0.055) * NEBULA;
        col += s * open * through * SKY * smoothstep(0.0, 0.5, REVEAL);
    }
    // worlds behind the hole: its weight bends their light, so near the edge they stretch into arcs and are seen twice
    for (int i = 1; i < 3; i++) {
        vec4 at = WORLD(i);
        if (NATURE(i).x > 0.0 && at.w > 0.0) {
            vec2 e = (here * ((rho * (1.0 + at.w / D) - (atan(rho, D) - path.w) * at.w) / rho) - at.xy) / at.z;
            vec4 c = world(e, at, NATURE(i), max(1.0 / (SCALE * at.z), 0.004));
            col += c.rgb * open * through; through *= 1.0 - c.a * open;
        }
    }
    // Photons that graze the orbit where light goes round pile up into a line, bright at the very edge and gone a few px later. What is
    // added is its exact average over the px, and not its value at one point: as thin as it is, and with no steps.
    if (px > -0.5 && px < 60.0) {
        float k = RIM / sqrt(SCALE);
        vec2 n = k * sqrt(max(px + vec2(-0.5, 0.5), 0.0));
        vec2 f = (n + 1.0) * exp(-n);
        float line = (f.x - f.y) * 2.0 / (k * k);
        col += line * mix(RING, WHITE, RIM_WHITE * line) * RIM_GAIN * (0.85 + 0.5 * ENERGY) * smoothstep(0.05, 0.45, REVEAL) * mix(1.0, through, 0.65);
    }
    // and the ones that pass before everything
    for (int i = 0; i < 3; i++) {
        vec4 at = WORLD(i);
        if (NATURE(i).x > 0.0 && at.w <= 0.0) {
            vec2 e = (here - at.xy) / at.z;
            if (dot(e, e) < (NATURE(i).x == 3.0 ? 900.0 : 6.0)) { vec4 c = world(e, at, NATURE(i), 1.0 / (SCALE * at.z)); col = col * (1.0 - c.a) + c.rgb; }
        }
    }
#ifdef SMALL
    oColor = vec4(col, 1.0);
#else
    vec2 uv = gl_FragCoord.xy * PIXEL;
    col += texture(uHalo, uv).rgb * (1.0 - 0.86 * gone);   // nothing shines from inside the horizon
    float s = SHADE.x * smoothstep(REACH, REACH - 0.42, uv.x) + SHADE.y * smoothstep(0.58, 1.0, uv.x) + SHADE.z * smoothstep(0.72, 1.0, uv.y) + SHADE.w * smoothstep(0.36, 0.0, uv.y);
    col *= GAIN * (1.0 - clamp(s, 0.0, 0.94));
    col = col * (1.0 + col * 0.14) / (1.0 + col * 0.92);   // soft shoulder
    col = pow(col, vec3(1.0 / 1.9));
    col = max(mix(vec3(dot(col, vec3(0.25, 0.60, 0.15))), col, 1.16), 0.0) * (1.0 - BLACK);
    oColor = vec4(col + (hash(gl_FragCoord.xy) - 0.5) / 255.0, 1.0);   // no bands in the dark
#endif
}
