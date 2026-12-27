// The hole of the lock screen drawn on a computer, with the same shaders as the phone (core/wall): to look at it, and to film the loop
// that is used as a video wallpaper.   gcc -O3 -march=native film.c -o film -lEGL -lGLESv2 -lm
// film ASSETS W H SECONDS FPS FROM TO key=value...   writes raw RGB frames to the standard output
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES3/gl31.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#define LW 512
#define LH 256
#define P 14
static const double CRIT = 2.598076211353316, CAM = 46.0, FAR = 32.0, FINE = 50.0;
static double spread(double b) { double d = b - CRIT, s = log(1 + fabs(d) * FINE); return d < 0 ? -s : s; }
static double bend(double u) { return -u + 1.5 * u * u; }
static float *lens(void) {   // Lens.kt
    float *o = calloc(LW * LH * 4, 4); double lo = spread(0), hi = spread(FAR), h = M_PI / (LH - 1) / 2, last = 0; int R = LH - 1;
    for (int x = LW - 1; x >= 0; x--) {
        double s = lo + (hi - lo) * x / (LW - 1), d = (exp(fabs(s)) - 1) / FINE, b = fmax(CRIT + (s < 0 ? -d : d), 1e-3);
        double u = 1 / CAM, v = sqrt(1 / (b * b) - u * u), left = -1; int fell = 0;
        for (int j = 0; j <= 3 * R; j++) {
            float val = b * (fell ? 1.5 : u); int t = j / R, r = j % R;
            if (t < 3) o[(r * LW + x) * 4 + t] = val;
            if (r == 0 && t > 0) o[(R * LW + x) * 4 + t - 1] = val;
            for (int p = 0; p < 2 && !fell; p++) {
                double k1 = v, l1 = bend(u), k2 = v + h / 2 * l1, l2 = bend(u + h / 2 * k1), k3 = v + h / 2 * l2, l3 = bend(u + h / 2 * k2), k4 = v + h * l3, l4 = bend(u + h * k3);
                double n = u + h / 6 * (k1 + 2 * k2 + 2 * k3 + k4);
                if (left < 0 && n <= 0 && u > 0) left = (j * 2 + p) * h + h * u / (u - n);
                if (!(n <= 1.5)) { fell = 1; break; }
                if (n < -1) { u = -1; v = 0; } else { u = n; v += h / 6 * (l1 + 2 * l2 + 2 * l3 + l4); }
            }
        }
        if (left > 0 && b > CRIT) last = M_PI - left;
        for (int y = 0; y < LH; y++) o[(y * LW + x) * 4 + 3] = last;
    }
    return o;
}
static const char *dir; static double loop = 0;
static char *slurp(const char *n) { char p[512]; snprintf(p, 512, "%s/%s", dir, n); FILE *f = fopen(p, "rb"); if (!f) { perror(p); exit(1); } fseek(f, 0, 2); long s = ftell(f); rewind(f); char *b = calloc(s + 1, 1); if (fread(b, 1, s, f)) {} fclose(f); return b; }
static GLuint shader(GLenum k, const char *src, const char *how) {
    const char *nl = strchr(src, '\n') + 1; char v[64]; snprintf(v, 64, "%.*s", (int)(nl - src), src); char l[80] = "";
    if (loop > 0) snprintf(l, 80, "#define LOOP %.6f\n", loop);
    const char *a[4] = {v, l, how, nl}; GLuint s = glCreateShader(k); glShaderSource(s, 4, a, 0); glCompileShader(s); GLint ok; glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
    if (!ok) { char b[4096]; glGetShaderInfoLog(s, 4096, 0, b); fprintf(stderr, "%s\n", b); exit(1); } return s;
}
enum { LENS, NOISE, PLATE, HALO, SMALL, FREE, WIDE };
static GLuint prog(const char *v, const char *f, const char *how) {
    GLuint p = glCreateProgram(); glAttachShader(p, shader(GL_VERTEX_SHADER, slurp(v), "")); glAttachShader(p, shader(GL_FRAGMENT_SHADER, slurp(f), how)); glLinkProgram(p); GLint ok; glGetProgramiv(p, GL_LINK_STATUS, &ok); if (!ok) { char b[999]; glGetProgramInfoLog(p, 999, 0, b); fprintf(stderr, "link %s\n", b); exit(1); }
    glUseProgram(p); const char *n[] = {"uLens", "uNoise", "uPlate", "uHalo", "uSmall", "uTex", "uGlow", "uWide"}; int u[] = {LENS, NOISE, PLATE, HALO, SMALL, FREE, FREE, WIDE};
    for (int i = 0; i < 8; i++) { int at = glGetUniformLocation(p, n[i]); if (at >= 0) glUniform1i(at, u[i]); } return p;
}
typedef struct { GLuint f, t; int w, h; } T;
static GLuint tex(int unit, int w, int h, GLenum fmt, GLenum fil, int rx, int ry, int lv) {
    GLuint t; glGenTextures(1, &t); glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(GL_TEXTURE_2D, t); glTexStorage2D(GL_TEXTURE_2D, lv, fmt, w, h);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, lv > 1 ? GL_LINEAR_MIPMAP_LINEAR : fil); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, fil);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, rx ? GL_REPEAT : GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, ry ? GL_REPEAT : GL_CLAMP_TO_EDGE); return t;
}
static T target(GLuint t, int w, int h) { T r = {0, t, w, h}; glGenFramebuffers(1, &r.f); glBindFramebuffer(GL_FRAMEBUFFER, r.f); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, t, 0); if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) { fprintf(stderr, "fbo\n"); exit(1); } return r; }
static void cover(T t) { glBindFramebuffer(GL_FRAMEBUFFER, t.f); glViewport(0, 0, t.w, t.h); glDrawArrays(GL_TRIANGLES, 0, 3); }
static GLuint B; static void blur(T a, T b, float x, float y, float knee) { glUniform1f(glGetUniformLocation(B, "uKnee"), knee); glUniform2f(glGetUniformLocation(B, "uStep"), x / b.w, y / b.h); glActiveTexture(GL_TEXTURE0 + FREE); glBindTexture(GL_TEXTURE_2D, a.t); cover(b); }
static int ac; static char **av;
static void get(const char *k, float *o, int n) { size_t l = strlen(k); for (int i = 8; i < ac; i++) if (!strncmp(av[i], k, l) && av[i][l] == '=') { char *s = av[i] + l + 1; for (int j = 0; j < n; j++) { o[j] = strtof(s, &s); if (*s == ',') s++; } } }
#define F1(n, d) float n = d; get(#n, &n, 1);
#define F3(n, ...) float n[3] = {__VA_ARGS__}; get(#n, n, 3);
int main(int c, char **v) {
    ac = c; av = v; dir = v[1]; int W = atoi(v[2]), H = atoi(v[3]); double secs = atof(v[4]), fps = atof(v[5]); int from = atoi(v[6]), to = atoi(v[7]);
    F1(cx, .5) F1(cy, .512) F1(shadow, .0898) F1(elev, .12) F1(roll, .39) F1(outer, 9) F1(gain, 1) F1(sky, 1) F1(dust, 90) F1(top, 0) F1(bottom, 0) F1(t0, 40)
    F3(cold, .1, .08, .07) F3(mid, .3, .29, .31) F3(hot, .62, .68, .85) F3(white, 1.35, 1.42, 1.55) F3(ring, .5, .58, .8) F3(nebula, .004, .009, .024) F1(looped, 1)
    if (looped > 0) loop = secs;
    EGLDisplay d = eglGetPlatformDisplay(EGL_PLATFORM_SURFACELESS_MESA, EGL_DEFAULT_DISPLAY, 0); eglInitialize(d, 0, 0); eglBindAPI(EGL_OPENGL_ES_API);
    EGLint ca[] = {EGL_RENDERABLE_TYPE, 0x40, EGL_SURFACE_TYPE, 0, EGL_NONE}, xa[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE}; EGLConfig cf; EGLint n; eglChooseConfig(d, ca, &cf, 1, &n); EGLContext x = eglCreateContext(d, cf, 0, xa); if (!eglMakeCurrent(d, 0, 0, x)) { fprintf(stderr, "egl\n"); return 1; }
    GLuint noise = prog("quad.vert", "noise.frag", ""), whole = prog("quad.vert", "hole.frag", "#define FILTERS\n"), little = prog("quad.vert", "hole.frag", "#define FILTERS\n#define SMALL\n"), plate = prog("quad.vert", "plate.frag", ""), join = prog("quad.vert", "halo.frag", ""), dst = prog("dust.vert", "dust.frag", ""); B = prog("quad.vert", "blur.frag", "");
    GLuint va; glGenVertexArrays(1, &va); glBindVertexArray(va); glDisable(GL_DITHER); glBlendFunc(GL_ONE, GL_ONE);
    tex(LENS, LW, LH, GL_RGBA32F, GL_LINEAR, 0, 0, 1); glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, LW, LH, GL_RGBA, GL_FLOAT, lens());
    T g = target(tex(NOISE, 512, 256, GL_RGBA8, GL_LINEAR, 1, 1, 9), 512, 256); glUseProgram(noise); cover(g); glActiveTexture(GL_TEXTURE0 + NOISE); glGenerateMipmap(GL_TEXTURE_2D);
    T pl = target(tex(PLATE, 128, 256, GL_RGBA16F, GL_LINEAR, 1, 0, 9), 128, 256);
    int gh = 340 < H / 4 ? 340 : H / 4, gw = gh * W / H;
    #define MK(u, a, b) target(tex(u, a, b, GL_RGBA16F, GL_LINEAR, 0, 0, 1), a, b)
    T sm = MK(SMALL, gw, gh), ga = MK(FREE, gw, gh), gb = MK(FREE, gw, gh), wa = MK(FREE, gw / 4, gh / 4), wb = MK(WIDE, gw / 4, gh / 4), ha = MK(HALO, gw, gh);
    T out = target(tex(7, W, H, GL_RGBA8, GL_NEAREST, 0, 0, 1), W, H);
    unsigned char *px = malloc(W * H * 4), *rgb = malloc(W * H * 3);
    for (int i = from; i < to; i++) {
        double t = i / fps, wind = looped > 0 ? secs : 26, cyc = t / wind + .25 + (looped > 0 ? 0 : t0), a = cyc - floor(cyc), b = cyc + .5 - floor(cyc + .5), m = fabs(2 * a - 1); m = m * m * (3 - 2 * m);
        double time = looped > 0 ? t : t + t0, drift = looped > 0 ? .14 : time * .0035;
        float f[P * 4] = {cx * W, (1 - cy) * H, shadow * H / 2.598f, 0, cosf(roll), sinf(roll), sinf(elev), cosf(elev), outer, 1, -1, 0, (a - .5) * wind, (b - .5) * wind, m, time,
            looped > 0 ? .13 : fmod(.13 * floor(cyc), 1), looped > 0 ? .57 : fmod(.13 * floor(cyc + .5) + .31, 1), cos(drift), sin(drift), gain, 0, .6, sky, 0, 0, top, bottom, 1.f / W, 1.f / H, 0, 0,
            cold[0], cold[1], cold[2], 0, mid[0], mid[1], mid[2], 0, hot[0], hot[1], hot[2], 0, white[0], white[1], white[2], 0, ring[0], ring[1], ring[2], 0, nebula[0], nebula[1], nebula[2], 0}, e[P * 4];
        #define UP(p, q) glUseProgram(p); glUniform4fv(glGetUniformLocation(p, "uP"), P, q);
        if (i == from) { UP(plate, f) cover(pl); glActiveTexture(GL_TEXTURE0 + PLATE); glGenerateMipmap(GL_TEXTURE_2D); }
        memcpy(e, f, sizeof f); float k = (float)sm.h / H; e[0] *= (float)sm.w / W; e[1] *= k; e[2] *= k; e[28] = 1.f / sm.w; e[29] = 1.f / sm.h;
        UP(little, e) cover(sm); glUseProgram(B); blur(sm, ga, 1, 0, .9); blur(ga, gb, 0, 1, 0); blur(gb, wa, 1, 0, 0); blur(wa, wb, 0, 1, 0); blur(wb, wa, 1.35, 0, 0); blur(wa, wb, 0, 1.35, 0);
        glBindTexture(GL_TEXTURE_2D, gb.t); glUseProgram(join); cover(ha); UP(whole, f) cover(out);
        if (dust > 0) { UP(dst, f) glUniform4f(glGetUniformLocation(dst, "uGrain"), (W < H ? W : H) / 330.f, 0, 0, 0); glEnable(GL_BLEND); glDrawArrays(GL_POINTS, 0, dust); glDisable(GL_BLEND); }
        glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, px); GLenum er = glGetError(); if (er) { fprintf(stderr, "gl 0x%x\n", er); return 1; }
        for (int y = 0; y < H; y++) { unsigned char *s = px + (H - 1 - y) * W * 4, *q = rgb + y * W * 3; for (int z = 0; z < W; z++) { q[z * 3] = s[z * 4]; q[z * 3 + 1] = s[z * 4 + 1]; q[z * 3 + 2] = s[z * 4 + 2]; } }
        fwrite(rgb, 1, W * H * 3, stdout);
    }
    return 0;
}
