#version 300 es
precision highp float;
precision highp int;
// Light around a Schwarzschild black hole, in units of its radius. Every pixel shoots a photon backwards and integrates its
// path. The camera and the hole stay still almost always, so the result (where each photon crosses the disk, where it
// ends up in the sky) is kept in textures and this pass does not run again until the composition moves.
uniform vec2 uRes;      // px
uniform vec2 uCenter;   // hole, px from the bottom left
uniform float uScale;   // px per Schwarzschild radius
uniform float uElev;    // height of the camera over the disk, rad
uniform float uRoll;    // rad
uniform float uOuter;   // outer edge of the disk
uniform int uSteps;
uniform int uSamples;   // 1 while moving, up to 8 when still

layout(location = 0) out vec4 oHits;    // xz of the first and second crossing of the disk
layout(location = 1) out vec2 oSky;     // where the photon ends, octahedral
layout(location = 2) out vec4 oCover;   // coverage of crossing 1 and 2, captured, photon ring

const float D = 46.0;     // distance of the camera
const float INNER = 2.45;

vec2 octa(vec3 v) {
    v /= abs(v.x) + abs(v.y) + abs(v.z);
    vec2 s = vec2(v.x >= 0.0 ? 1.0 : -1.0, v.y >= 0.0 ? 1.0 : -1.0);
    return v.z >= 0.0 ? v.xy : (1.0 - abs(v.yx)) * s;
}

void main() {
    float ce = cos(uElev), se = sin(uElev);
    vec3 eye = D * vec3(0.0, se, -ce);
    vec3 fwd = vec3(0.0, -se, ce);
    vec3 up = vec3(0.0, ce, se);
    float cr = cos(uRoll), sr = sin(uRoll);

    vec2 h1 = vec2(0.0), h2 = vec2(0.0), sky = vec2(0.0);
    float c1 = 0.0, c2 = 0.0, gone = 0.0, ring = 0.0, out_ = 0.0;

    for (int s = 0; s < uSamples; s++) {
        vec2 jitter = uSamples == 1 ? vec2(0.0) : fract(vec2(0.7548777, 0.5698403) * float(s + 1)) - 0.5;
        vec2 p = (gl_FragCoord.xy + jitter - uCenter) / uScale;
        p = vec2(cr * p.x + sr * p.y, -sr * p.x + cr * p.y);
        vec3 vel = normalize(fwd * D + vec3(p.x, 0.0, 0.0) + up * p.y);

        // straight line until gravity matters
        float reach = max(uOuter + 1.5, 9.0);
        float b = dot(eye, vel), q = dot(eye, eye) - reach * reach, disc = b * b - q;
        vec3 pos = disc > 0.0 ? eye + vel * (-b - sqrt(disc)) : eye + vel * (-b - 0.5);
        vec3 h = cross(pos, vel);
        float h2k = -1.5 * dot(h, h);

        int crossing = 0;
        float nearest = 1e3;
        bool fell = false;
        for (int i = 0; i < uSteps; i++) {
            float r2 = dot(pos, pos), r = sqrt(r2);
            nearest = min(nearest, r);
            if (r < 1.02) { fell = true; break; }
            if (r > reach + 1.0 && dot(pos, vel) > 0.0) break;
            float dt = clamp((r - 0.92) * 0.14, 0.018, 0.75);
            vec3 acc = pos * (h2k / (r2 * r2 * r));
            vec3 half_ = vel + acc * (0.5 * dt);
            vec3 next = pos + half_ * dt;
            if (pos.y * next.y < 0.0) {
                // where the parabola of this step cuts the plane, not the straight line: avoids steps in the streaks
                float t = dt * pos.y / (pos.y - next.y);
                t -= (pos.y + t * (vel.y + 0.5 * acc.y * t)) / (vel.y + acc.y * t);
                vec2 at = pos.xz + t * (vel.xz + 0.5 * acc.xz * t);
                float d = length(at);
                // by order of crossing, also when it misses the disk: neighbours always average the same image
                if (d > INNER * 0.9 && d < uOuter) {
                    if (crossing == 0) { h1 += at; c1 += 1.0; }
                    else if (crossing == 1) { h2 += at; c2 += 1.0; }
                    else ring += 0.6;
                }
                crossing++;
            }
            float n2 = dot(next, next);
            vel = half_ + next * (h2k / (n2 * n2 * sqrt(n2))) * (0.5 * dt);
            pos = next;
        }
        if (fell) gone += 1.0;
        else { sky += octa(normalize(vec3(vel.x, dot(vel, up), dot(vel, fwd)))); out_ += 1.0; }
        // photons that graze the photon sphere (1.5) pile up into a thin line of light
        if (!fell) ring += exp(-max(nearest - 1.5, 0.0) * 13.0);
    }
    float n = float(uSamples);
    oHits = vec4(c1 > 0.0 ? h1 / c1 : vec2(0.0), c2 > 0.0 ? h2 / c2 : vec2(0.0));
    oSky = out_ > 0.0 ? sky / out_ : vec2(0.0);
    oCover = vec4(c1, c2, gone, min(ring, n)) / n;
}
