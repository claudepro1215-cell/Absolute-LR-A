package dev.absolutelr.design.space

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.util.Half
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/** Where the hole is and what it shows. It is filled again in each frame, with no new objects. */
class HolePose {
    var x = 0f
    var y = 0f
    /** px per radius of the hole. The shadow measures 2.6 of these. */
    var unit = 1f
    /** Height of the camera over the disk: sine of the angle. 0 is from the side. */
    var rise = 0.17f
    var roll = 0f
    /** How far the matter has turned. */
    var turn = 0f
    /** 0..1: how much of the ring is lit. */
    var level = 1f
    /** 0..1: how much light the disk gives. */
    var energy = 0.3f
    /** 0..1: the light comes on, from the inside out. */
    var lit = 1f
    /** 0..1: everything falls into a line, from side to side. */
    var line = 0f
    /** px of a dp. */
    var density = 3f
}

/**
 * The black hole of LR Optimizer. The bend of the light is real: a photon around a hole that does not turn stays in a plane, so where it goes only
 * depends on how far from the centre it was aimed and on the angle it has gone round. That table is worked out once, in a few milliseconds, and each
 * pixel asks it where its light comes from. It is the idea of the live hole of LR Launcher (core/hole, Lens), in one small pass that is drawn with
 * the interface, in the same frame, and that costs nothing while nothing moves.
 */
class HoleArt private constructor(private val shader: RuntimeShader) {
    private val paint = Paint()

    /** Draws the band of [w] from [top] to [bottom]. */
    fun draw(c: Canvas, w: Float, top: Float, bottom: Float, p: HolePose) {
        val half = PERIOD / 2
        val a = p.turn.mod(PERIOD)
        val s = shader
        s.setFloatUniform("centre", p.x, p.y)
        s.setFloatUniform("unit", p.unit)
        s.setFloatUniform("rise", p.rise, sqrt(1 - p.rise * p.rise))
        s.setFloatUniform("roll", cos(p.roll), sin(p.roll))
        // the inside turns faster and would wind the matter up for ever: two copies start again by turns, each one while it is not seen
        s.setFloatUniform("phase", a - half, (a + half).mod(PERIOD) - half)
        s.setFloatUniform("blend", abs(2 * a / PERIOD - 1))
        s.setFloatUniform("energy", p.energy)
        s.setFloatUniform("level", p.level)
        s.setFloatUniform("lit", p.lit)
        s.setFloatUniform("line", p.line)
        s.setFloatUniform("width", w)
        s.setFloatUniform("px", p.density)
        paint.shader = s
        c.drawRect(0f, top, w, bottom, paint)
    }

    companion object {
        const val SHADOW = 2.6f
        private const val PERIOD = 16f
        private const val WIDTH = 256
        private const val HEIGHT = 128
        private const val CRITICAL = 2.598076211353316

        /** A few milliseconds of sums: not from the main thread. Null if this phone cannot draw it. */
        fun make(): HoleArt? = try {
            val s = RuntimeShader(SOURCE.replace("LOW", "(${"%.6f".format(java.util.Locale.ROOT, spread(0.0))})").replace("HIGH", "(${"%.6f".format(java.util.Locale.ROOT, spread(FARTHEST))})"))
            s.setInputBuffer("lens", BitmapShader(paths(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
            s.setInputBuffer("noise", BitmapShader(matter(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
            s.setFloatUniform("lensSize", WIDTH.toFloat(), HEIGHT.toFloat())
            s.setFloatUniform("outer", 9f)
            HoleArt(s)
        } catch (e: Throwable) { Log.w("LrHole", "sin agujero en este teléfono", e); null }

        private const val FARTHEST = 32.0
        private fun spread(b: Double): Double { val d = b - CRITICAL; val s = ln(1 + abs(d) * 50.0); return if (d < 0) -s else s }
        private fun bend(u: Double) = -u + 1.5 * u * u

        /** Row by row: b/r after going round a and a + π, for a from 0 to π. The columns are packed where a hair of difference sends the light somewhere else. */
        internal fun table(): FloatArray {
            val out = FloatArray(WIDTH * HEIGHT * 2)
            val rows = HEIGHT - 1
            val h = PI / rows / 2
            val low = spread(0.0)
            val high = spread(FARTHEST)
            for (x in 0 until WIDTH) {
                val s = low + (high - low) * x / (WIDTH - 1)
                val d = (exp(abs(s)) - 1) / 50.0
                val b = maxOf(CRITICAL + if (s < 0) -d else d, 1e-3)
                // u = 1/r. Light bends as u'' = -u + 1.5u²
                var u = 1 / 46.0
                var v = sqrt(1 / (b * b) - u * u)
                var fell = false
                for (j in 0..2 * rows) {
                    val value = (b * if (fell) 1.5 else u).toFloat()
                    val row = j % rows
                    if (j < 2 * rows) out[(row * WIDTH + x) * 2 + j / rows] = value
                    if (row == 0 && j > 0) out[(rows * WIDTH + x) * 2 + j / rows - 1] = value
                    var part = 0
                    while (part++ < 2 && !fell) {
                        val k1 = v; val l1 = bend(u)
                        val k2 = v + h / 2 * l1; val l2 = bend(u + h / 2 * k1)
                        val k3 = v + h / 2 * l2; val l3 = bend(u + h / 2 * k2)
                        val k4 = v + h * l3; val l4 = bend(u + h * k3)
                        val next = u + h / 6 * (k1 + 2 * k2 + 2 * k3 + k4)
                        if (!(next <= 1.5)) fell = true
                        else if (next < -1) { u = -1.0; v = 0.0 }
                        else { u = next; v += h / 6 * (l1 + 2 * l2 + 2 * l3 + l4) }
                    }
                }
            }
            return out
        }

        private fun paths(): Bitmap {
            val t = table()
            val px = ShortArray(WIDTH * HEIGHT * 4)
            for (i in 0 until WIDTH * HEIGHT) { px[i * 4] = Half.toHalf(t[i * 2]); px[i * 4 + 1] = Half.toHalf(t[i * 2 + 1]); px[i * 4 + 3] = Half.toHalf(1f) }
            return Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.RGBA_F16).apply { copyPixelsFromBuffer(ShortBuffer.wrap(px)) }
        }

        /** Three clouds that repeat without a seam: the matter, its lanes and its grain. */
        private fun matter(): Bitmap {
            val n = 256
            val r = cloud(n, 4, 16, 4, 7)
            val g = cloud(n, 3, 6, 3, 11)
            val b = cloud(n, 8, 32, 3, 13)
            val px = ByteArray(n * n * 4)
            for (i in 0 until n * n) { px[i * 4] = (r[i] * 255).toInt().toByte(); px[i * 4 + 1] = (g[i] * 255).toInt().toByte(); px[i * 4 + 2] = (b[i] * 255).toInt().toByte(); px[i * 4 + 3] = -1 }
            return Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(ByteBuffer.wrap(px)) }
        }

        internal fun cloud(n: Int, across: Int, down: Int, layers: Int, seed: Int): FloatArray {
            val sum = FloatArray(n * n)
            var weight = 1f
            for (l in 0 until layers) {
                val fx = across shl l
                val fy = minOf(down shl l, n)
                val dice = java.util.Random((seed * 1000 + l).toLong())
                val grid = FloatArray(fx * fy) { dice.nextFloat() }
                for (y in 0 until n) {
                    val py = y * fy.toFloat() / n
                    val y0 = py.toInt(); val ty = (py - y0).let { it * it * (3 - 2 * it) }
                    val rowA = y0 % fy * fx; val rowB = (y0 + 1) % fy * fx
                    for (x in 0 until n) {
                        val qx = x * fx.toFloat() / n
                        val x0 = qx.toInt(); val tx = (qx - x0).let { it * it * (3 - 2 * it) }
                        val i = x0 % fx; val k = (x0 + 1) % fx
                        sum[y * n + x] += weight * ((grid[rowA + i] * (1 - tx) + grid[rowA + k] * tx) * (1 - ty) + (grid[rowB + i] * (1 - tx) + grid[rowB + k] * tx) * ty)
                    }
                }
                weight *= 0.55f
            }
            val lo = sum.min(); val span = (sum.max() - lo).coerceAtLeast(1e-6f)
            for (i in sum.indices) sum[i] = (sum[i] - lo) / span
            return sum
        }

        private const val SOURCE = """
uniform shader lens;
uniform shader noise;
uniform float2 lensSize;
uniform float2 centre;
uniform float unit;       // px per radius of the hole
uniform float2 rise;      // sin and cos of the height of the camera
uniform float2 roll;
uniform float2 phase;     // how far each of the two copies of the matter has turned
uniform float blend;
uniform float outer;
uniform float energy;
uniform float level;      // 0..1 of the ring that is lit
uniform float lit;        // 0..1 the light comes on
uniform float line;       // 0..1 all of it falls into a line
uniform float width;
uniform float px;         // px of a dp

const float INNER = 2.45;
const float CRITICAL = 2.5980762;
const float EDGE = 2.602230;
const float PI = 3.14159265;
const float TAU = 6.2831853;

float soft(float a, float b, float x) { float t = clamp((x - a) / (b - a), 0.0, 1.0); return t * t * (3.0 - 2.0 * t); }

half4 disk(float2 at, float r, float beam, float order) {
    float lr = log(r);
    float turned = atan(at.y, at.x) / TAU;
    float speed = 5.2 / (r * sqrt(r)) / TAU;
    float2 u = turned + speed * phase;
    half4 n = mix(noise.eval(float2(u.x, lr * 0.62) * 256.0), noise.eval(float2(u.y + 0.37, lr * 0.62 + 0.41) * 256.0), half(blend));
    half fine = mix(noise.eval(float2(u.x * 2.0, lr * 1.9) * 256.0).b, noise.eval(float2(u.y * 2.0, lr * 1.9 + 0.4) * 256.0).b, half(blend));
    float lanes = 0.62 + 0.38 * sin(lr * 21.0 + n.g * 5.0);
    float matter = 0.16 + 1.35 * pow(n.r, 1.7) * lanes + 0.5 * n.b * fine + 0.55 * soft(0.55, 0.9, fine) * n.r;
    // hot inside, cold outside; the first bit is the gap before the last orbit
    float heat = pow(INNER / r, 1.55) * soft(INNER * 0.96, INNER * 1.22, r) * 1.75;
    float g = clamp(beam, 0.35, 1.9);
    float t = clamp(heat * g * (0.8 + 0.35 * n.r) * (0.92 + 0.35 * energy), 0.0, 1.5);
    half3 c = mix(half3(0.004, 0.050, 0.085), half3(0.016, 0.40, 0.58), half(soft(0.02, 0.38, t)));
    c = mix(c, half3(0.12, 0.80, 0.86), half(soft(0.36, 0.88, t)));
    c = mix(c, half3(0.84, 1.0, 0.98), half(soft(0.86, 1.45, t)));
    float fade = soft(outer, outer * 0.42, r) * soft(INNER * 0.95, INNER * 1.05, r);
    float e = matter * fade * g * g * (0.55 + 0.75 * t) * (0.8 + 0.5 * energy);
    e *= soft(0.0, 0.3, lit * 1.3 - (r - INNER) / (outer - INNER)) * mix(1.0, 0.45, order);
    return half4(c * half(e), half(min(matter * fade * 1.1, 0.92)));
}

half4 main(float2 at) {
    float2 d = at - centre;
    float2 p = d / unit;
    p = float2(roll.x * p.x + roll.y * p.y, -roll.y * p.x + roll.x * p.y);
    float rho = max(length(p), 1e-3);
    half3 col = half3(0.0);
    half hide = 0.0;
    float gone = 0.0;
    float stay = 1.0 - soft(0.55, 0.95, line);
    if (stay > 0.0 && rho < outer * 1.35) {
        float2 q = p / rho;
        float b = rho;                                  // far camera
        float off = b - CRITICAL;
        // y goes down on the screen: the near side of the disk is below
        float a = atan(rise.x, q.y * rise.y) ;
        float s = sign(off) * log(1.0 + abs(off) * 50.0);
        float2 cell = float2((s - LOW) / (HIGH - LOW) * (lensSize.x - 1.0) + 0.5, a / PI * (lensSize.y - 1.0) + 0.5);
        half4 path = lens.eval(cell);
        float2 r = b / max(float2(path.rg), float2(b / 60.0));
        float2 side = normalize(float2(rise.x * q.x, -q.y) + float2(1e-5));
        half through = 1.0;
        float edgePx = (rho - EDGE) * unit;
        if (r.x < outer && r.x > INNER * 0.94) {
            float2 h = side * r.x;
            float v = sqrt(0.5 / r.x) ;
            float g = sqrt(max(1.0 - 1.5 / r.x, 0.02)) / (1.0 + v * rise.y * h.x / r.x * 0.9);
            half4 k = disk(h, r.x, g * 1.22, 0.0);
            col = k.rgb; through = 1.0 - k.a;
        }
        if (r.y < outer && r.y > INNER * 0.94) {
            float2 h = side * -r.y;
            float v = sqrt(0.5 / r.y);
            float g = sqrt(max(1.0 - 1.5 / r.y, 0.02)) / (1.0 + v * rise.y * h.x / r.y * 0.9);
            half4 k = disk(h, r.y, g * 1.22, 1.0);
            col += k.rgb * through; through *= 1.0 - k.a;
        }
        gone = clamp(0.5 - edgePx, 0.0, 1.0);
        // the ring where light goes round: a fine line that is lit as far as the battery goes
        float turn = fract(atan(p.x, -p.y) / TAU + 1.0);
        // px along the ring to the nearest end of what is lit: more than 0 inside of it
        float reach = min(turn, level - turn);
        if (reach < 0.0) reach = -min(level > turn ? 0.0 : turn - level, 1.0 - turn);
        reach = level >= 0.999 ? 1e4 : reach * TAU * rho * unit;
        float on = soft(-0.8, 0.8, reach);
        float around = exp(-max(-reach, 0.0) / (3.0 * px));
        float w = max(0.75 * px, 1.0);
        float x = max(edgePx - 0.2 * w, 0.0);
        float core = exp(-x * x / (w * w)) * soft(-1.2, 0.2, edgePx);
        float halo = exp(-max(edgePx, 0.0) / (5.0 * px)) * soft(-1.2, 0.2, edgePx);
        half3 ring = mix(half3(0.06, 0.34, 0.42), half3(0.94, 1.0, 1.0), half(on));
        col += (ring * half(core * (0.34 + 0.93 * on)) + half3(0.08, 0.66, 0.74) * half(halo * 0.42 * around)) * half(soft(0.05, 0.5, lit)) * mix(0.75, 1.0, through);
        hide = half(gone);
        col *= half(stay);
    }
    // the glow around it, wide and weak
    float far = length(d * float2(1.0, 1.55)) / (unit * 5.2);
    col += half3(0.006, 0.075, 0.105) * half(exp(-far * far * 1.1) * (1.0 - gone * 0.96) * lit * (0.55 + 0.6 * energy) * stay);
    // what is left when it falls: a thread of light from side to side, brighter where the hole was
    if (line > 0.0) {
        float x = abs(d.x) / (0.5 * width);
        float y = abs(d.y) / px;
        float show = soft(0.25, 0.9, line);
        float run = soft(1.0, 0.0, x / max(show, 0.05)) ;
        float thread = exp(-y * y * 2.2);
        float glow = exp(-y / 5.0) * 0.16;
        half3 c = mix(half3(0.04, 0.50, 0.60), half3(0.90, 1.0, 1.0), half(run * run * run));
        col += c * half((thread * 0.95 + glow * run) * run * show * lit);
    }
    col = col / (1.0 + col * 0.42);
    col = pow(max(col, half3(0.0)), half3(0.80));
    col = max(mix(half3(dot(col, half3(0.25, 0.60, 0.15))), col, 1.22), half3(0.0));
    float a = max(max(col.r, col.g), col.b);
    // light over what is behind; inside the shadow, nothing of what is behind is seen
    return half4(min(col, half3(1.0)), half(clamp(max(a, float(hide) * stay), 0.0, 1.0)));
}
"""
    }
}
