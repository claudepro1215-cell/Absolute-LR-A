#version 300 es
precision highp float;
// Runs only when the disk changes shape. What a point of the disk is worth before the matter passes through it, over (turn, log of the
// radius): its temperature with the Doppler shift, its brightness, and its thickness. It has mipmaps, so a part of the disk that the lens squeezes into less than a
// pixel is worth its average, and not whatever point the pixel falls on.
uniform vec4 uP[14];
in vec2 vUv;
out vec4 oPlate;
const float INNER = 2.45;
const float DOPPLER = 0.42;   // of the real one: seen from this near and this tilted, all of it would leave half of the disk in the dark
void main() {
    float outer = uP[2].x;
    float r = exp(mix(log(INNER * 0.9), log(outer), vUv.y));
    float x = (r - INNER) / (outer - INNER);
    float body = smoothstep(0.0, 0.05, x) * pow(max(1.0 - x, 0.0), 1.55);
    float heat = 1.34 * pow(INNER / r, 1.12);
    // Doppler: the side that comes towards you is brighter and bluer, the one that leaves, dimmer.
    float v = sqrt(0.5 / max(r - 1.0, 0.6));
    float los = v * cos(vUv.x * 6.2831853) * -uP[1].w * DOPPLER;
    float dop = sqrt(max(1.0 - 1.5 / r, 0.05)) / (1.0 - los);
    oPlate = vec4(heat * dop, body * pow(dop, 2.3) * (0.70 + 3.7 * heat * heat * heat), body, 1.0);
}
