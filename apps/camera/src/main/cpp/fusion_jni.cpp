// JNI bridge of LR Fusion 2 (dev.absolutelr.camera.process.FusionNative).
//
// Progress does not call back into Java: engine threads write a float into a small shared buffer that the
// app reads when it draws a frame, and read a cancel flag from it. Nothing here blocks the camera.
#include "fusion/fusion.h"
#include "fusion/pool.h"
#include "neural/lrnet.h"

#include <android/log.h>
#include <android/bitmap.h>
#include <jni.h>
#include <sys/resource.h>
#include <unistd.h>

#include <cerrno>
#include <cstring>
#include <new>

#define TAG "LrFusion"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

lrf::Burst* burst(jlong h) { return reinterpret_cast<lrf::Burst*>(h); }
lrf::LrNet* net(jlong h) { return reinterpret_cast<lrf::LrNet*>(h); }

struct Shared { std::atomic<float> progress; std::atomic<int32_t> cancel; };
static_assert(sizeof(Shared) == 8, "layout shared with Kotlin");

bool writeAll(int fd, const uint8_t* p, size_t n) {
    while (n > 0) {
        const ssize_t k = ::write(fd, p, std::min(n, (size_t) 4 << 20));
        if (k < 0 && errno == EINTR) continue;
        if (k <= 0) return false;
        p += k; n -= (size_t) k;
    }
    return true;
}

std::string text(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string o = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return o;
}

/** Runs f; running out of memory becomes an error code instead of a crash. */
template <class F>
jint guarded(const char* what, F f) {
    try {
        return f();
    } catch (const std::bad_alloc&) {
        LOGE("%s: sin memoria", what);
    } catch (const std::exception& e) {
        LOGE("%s: %s", what, e.what());
    }
    lrf::Pool::get().setLimit(0);
    return -50;
}

}  // namespace

#define FN(name) Java_dev_absolutelr_camera_process_FusionNative_##name

extern "C" {

JNIEXPORT jlong JNICALL FN(create)(JNIEnv*, jclass, jint sw, jint sh, jint cx, jint cy, jint w, jint h) {
    if (w < 128 || h < 128 || cx < 0 || cy < 0 || cx + w > sw || cy + h > sh) return 0;
    return reinterpret_cast<jlong>(new (std::nothrow) lrf::Burst(sw, sh, cx, cy, w, h));
}

/** bits: 16 (RAW_SENSOR) or 10 (RAW10). Returns the frame count or a negative error. */
JNIEXPORT jint JNICALL FN(add)(JNIEnv* env, jclass, jlong h, jobject buffer, jint rowStride, jint bits, jfloat ev, jfloat ns, jfloat no, jboolean ref) {
    lrf::Burst* b = burst(h);
    const void* p = buffer ? env->GetDirectBufferAddress(buffer) : nullptr;
    const jlong cap = buffer ? env->GetDirectBufferCapacity(buffer) : 0;
    if (!b || !p || cap <= 0) return -11;
    lrf::FrameMeta m;
    m.ev = ev; m.noiseS = ns; m.noiseO = no; m.refCandidate = ref;
    return guarded("add", [&] {
        return bits == 10 ? b->add10((const uint8_t*) p, rowStride, (size_t) cap, m) : b->add16((const uint16_t*) p, rowStride, (size_t) cap, m);
    });
}

JNIEXPORT jint JNICALL FN(count)(JNIEnv*, jclass, jlong h) { return burst(h) ? burst(h)->count() : 0; }
JNIEXPORT jlong JNICALL FN(bytes)(JNIEnv*, jclass, jlong h) { return burst(h) ? (jlong) burst(h)->bytes() : 0; }
JNIEXPORT void JNICALL FN(destroy)(JNIEnv*, jclass, jlong h) { delete burst(h); }

/** width, height of the burst (after the crop of the zoom). */
JNIEXPORT void JNICALL FN(size)(JNIEnv* env, jclass, jlong h, jintArray out) {
    const lrf::Burst* b = burst(h);
    const jint v[2] = {b ? b->w : 0, b ? b->h : 0};
    env->SetIntArrayRegion(out, 0, 2, v);
}

JNIEXPORT jboolean JNICALL FN(save)(JNIEnv*, jclass, jlong h, jint fd) {
    const lrf::Burst* b = burst(h);
    return b && guarded("save", [&] { return b->save(fd) ? 1 : 0; }) == 1;
}
/** Writes a rectangle of every frame, in the same format as save. */
JNIEXPORT jboolean JNICALL FN(saveWindow)(JNIEnv*, jclass, jlong h, jint x, jint y, jint w, jint hh, jint fd) {
    const lrf::Burst* b = burst(h);
    return b && guarded("window", [&] { const auto c = b->window(x, y, w, hh); return c && c->save(fd) ? 1 : 0; }) == 1;
}
JNIEXPORT jlong JNICALL FN(load)(JNIEnv*, jclass, jint fd) {
    lrf::Burst* out = nullptr;
    guarded("load", [&] { out = lrf::Burst::load(fd).release(); return 0; });
    return reinterpret_cast<jlong>(out);
}
/** Keeps the first n frames (retry with less memory). */
JNIEXPORT void JNICALL FN(trim)(JNIEnv*, jclass, jlong h, jint n) {
    lrf::Burst* b = burst(h);
    if (b && n > 0 && b->count() > n) b->frames.resize((size_t) n);
}

/** sensor[18]: black[4], white, wb[4], ccm[9]. Order of params and stats: see FusionNative.kt. */
JNIEXPORT jint JNICALL FN(develop)(JNIEnv* env, jclass, jlong h, jfloatArray sensorArr, jint cfa, jfloatArray lscArr, jint lscW, jint lscH,
                                   jfloatArray paramArr, jintArray facesArr, jbyteArray exifArr, jstring xmp, jint fd, jobject shared,
                                   jobject listener, jlong neural, jfloatArray statsArr, jobject phoneBitmap) {
    lrf::Burst* b = burst(h);
    if (!b || env->GetArrayLength(sensorArr) < 18 || env->GetArrayLength(paramArr) < 25) return -12;
    return guarded("develop", [&]() -> jint {
        float s[18], p[25];
        env->GetFloatArrayRegion(sensorArr, 0, 18, s);
        env->GetFloatArrayRegion(paramArr, 0, 25, p);
        lrf::SensorMeta sm;
        sm.cfa = cfa;
        std::memcpy(sm.black, s, sizeof sm.black);
        sm.white = s[4];
        std::memcpy(sm.wb, s + 5, sizeof sm.wb);
        std::memcpy(sm.ccm, s + 9, sizeof sm.ccm);
        if (lscArr && lscW > 1 && lscH > 1 && env->GetArrayLength(lscArr) >= lscW * lscH * 4) {
            sm.lscW = lscW; sm.lscH = lscH; sm.lsc.resize((size_t) lscW * lscH * 4);
            env->GetFloatArrayRegion(lscArr, 0, lscW * lscH * 4, sm.lsc.data());
        }
        lrf::Params q;
        q.scale = (int) p[0]; q.rotation = (int) p[1]; q.cropW = (int) p[2]; q.cropH = (int) p[3]; q.mirror = p[4] > 0.5f;
        q.exposureGain = p[5]; q.keyTarget = p[6]; q.previewKey = p[7]; q.evComp = p[8]; q.hdr = p[9];
        q.denoise = p[10]; q.sharpen = p[11]; q.clarity = p[12]; q.ghost = p[13]; q.look = (int) p[14];
        q.saturation = p[15]; q.contrast = p[16]; q.temperature = p[17]; q.tint = p[18]; q.regions = p[19] > 0.5f;
        q.jpegQuality = (int) p[20]; q.chroma444 = p[21] > 0.5f; q.ultraHdr = p[22] > 0.5f; q.threads = (int) p[23]; q.faceLight = p[24];
        std::vector<int> faces;
        if (facesArr) { faces.resize((size_t) env->GetArrayLength(facesArr)); env->GetIntArrayRegion(facesArr, 0, (jsize) faces.size(), faces.data()); }
        lrf::FileMeta fm;
        if (exifArr) { fm.exif.resize((size_t) env->GetArrayLength(exifArr)); env->GetByteArrayRegion(exifArr, 0, (jsize) fm.exif.size(), (jbyte*) fm.exif.data()); }
        fm.xmp = text(env, xmp);
        Shared* sh = shared && env->GetDirectBufferCapacity(shared) >= (jlong) sizeof(Shared) ? (Shared*) env->GetDirectBufferAddress(shared) : nullptr;
        const lrf::Progress progress = [sh](float v) {
            if (!sh) return true;
            sh->progress.store(v);
            return sh->cancel.load() == 0;
        };
        jmethodID onPreview = nullptr;
        if (listener) onPreview = env->GetMethodID(env->GetObjectClass(listener), "onPreview", "(II[B)V");
        const auto preview = [&](const lrf::Preview& v) {  // always on this thread
            if (!onPreview) return;
            jbyteArray a = env->NewByteArray((jsize) v.rgba.size());
            if (!a) { env->ExceptionClear(); return; }
            env->SetByteArrayRegion(a, 0, (jsize) v.rgba.size(), (const jbyte*) v.rgba.data());
            env->CallVoidMethod(listener, onPreview, v.w, v.h, a);
            if (env->ExceptionCheck()) env->ExceptionClear();
            env->DeleteLocalRef(a);
        };
        lrf::PhonePicture phone;
        AndroidBitmapInfo pi{};
        void* phonePx = nullptr;
        // RGBA of 8 bits in the colour space of our photo; anything else is a mistake of the caller
        if (phoneBitmap && AndroidBitmap_getInfo(env, phoneBitmap, &pi) == 0 && pi.format == ANDROID_BITMAP_FORMAT_RGBA_8888) AndroidBitmap_lockPixels(env, phoneBitmap, &phonePx);
        struct Unlock { JNIEnv* e; jobject b; void* p; ~Unlock() { if (p) AndroidBitmap_unlockPixels(e, b); } } unlock{env, phoneBitmap, phonePx};
        phone.px = (const uint8_t*) phonePx; phone.w = (int) pi.width; phone.h = (int) pi.height; phone.stride = pi.stride;
        const bool hasPhone = phonePx != nullptr;
        lrf::BlendStats bl;
        lrf::Stats st;
        const int r = lrf::develop(*b, sm, q, faces, fm, [fd](const uint8_t* d, size_t n) { return writeAll(fd, d, n); }, progress, preview, net(neural), &st, hasPhone ? &phone : nullptr, &bl);
        constexpr jsize kStats = 39;  // EngineStats.SIZE
        const float o[kStats] = {(float) st.frames, (float) st.used, (float) st.reference, st.mergeWeight, st.ghostPct, st.noiseRaw, st.noiseMerged, st.aeGain,
                             st.sceneKey, st.finalKey, st.clippedPct, st.highlightStops, st.skyPct, st.foliagePct, st.skinPct, st.detailPct, st.motionPx,
                             st.hdrBoostStops, (float) st.msAlign, (float) st.msGuide, (float) st.msAnalyse, (float) st.msTiles, (float) st.msNeural,
                             (float) st.msTotal, (float) st.outW, (float) st.outH, (float) ((double) st.peakBytes / 1048576.0), (float) st.look, st.neural ? 1.f : 0.f, st.noiseCheck, 100.f * st.flicker, (float) st.defects, st.black, st.soft, st.faceStops, bl.used ? 1.f : 0.f, bl.match, 100.f * bl.share, bl.shiftPx};
        if (statsArr) env->SetFloatArrayRegion(statsArr, 0, std::min<jsize>(env->GetArrayLength(statsArr), kStats), o);
        return r;
    });
}

/** Evidence that the burst holds detail beyond the resolution of one frame, 0..1. */
JNIEXPORT jfloat JNICALL FN(superEvidence)(JNIEnv* env, jclass, jlong h, jfloatArray sensorArr, jint cfa) {
    const lrf::Burst* b = burst(h);
    if (!b || env->GetArrayLength(sensorArr) < 18) return 0;
    float s[18];
    env->GetFloatArrayRegion(sensorArr, 0, 18, s);
    lrf::SensorMeta sm;
    sm.cfa = cfa; std::memcpy(sm.black, s, sizeof sm.black); sm.white = s[4]; std::memcpy(sm.wb, s + 5, sizeof sm.wb); std::memcpy(sm.ccm, s + 9, sizeof sm.ccm);
    float e = 0;
    guarded("evidence", [&] { e = lrf::superEvidence(*b, sm); return 0; });
    return e;
}

/** Threads for the next jobs (0 = all): fewer while the viewfinder is on screen or the phone is hot. Applies immediately. */
JNIEXPORT void JNICALL FN(setThreads)(JNIEnv*, jclass, jint n) { lrf::Pool::get().setLimit(n); }
JNIEXPORT jint JNICALL FN(cores)(JNIEnv*, jclass) { return lrf::Pool::get().size(); }

/** Fraction (0..1) of saturated green samples of a RAW frame, on a sparse grid. Fast enough for every shot. */
JNIEXPORT jfloat JNICALL FN(clippedFraction)(JNIEnv* env, jclass, jobject buffer, jint rowStride, jint bits, jint w, jint h, jint cfa, jint white) {
    const uint8_t* p = (const uint8_t*) env->GetDirectBufferAddress(buffer);
    const jlong cap = env->GetDirectBufferCapacity(buffer);
    if (!p || w < 64 || h < 64) return 0;
    const int gx = cfa == 0 || cfa == 3 ? 1 : 0;  // a green column on even rows
    const int top = (int) (white * 0.97f);
    long long hit = 0, all = 0;
    for (int y = 16; y < h - 16; y += 24) {
        if ((jlong) (y + 1) * rowStride > cap) break;
        const uint8_t* r = p + (size_t) y * rowStride;
        for (int x = 16; x < w - 16; x += 24) {
            const int c = x + gx;
            const int v = bits == 10 ? (r[c / 4 * 5 + c % 4] << 2) | ((r[c / 4 * 5 + 4] >> (2 * (c % 4))) & 3) : ((const uint16_t*) r)[c];
            hit += v >= top; ++all;
        }
    }
    return all ? (float) hit / (float) all : 0.f;
}

// ------------------------------------------------------------------ LRNet

JNIEXPORT jlong JNICALL FN(netCreate)(JNIEnv* env, jclass, jstring param, jbyteArray weights, jint backend, jint threads) {
    auto* n = new (std::nothrow) lrf::LrNet();
    if (!n) return 0;
    std::vector<unsigned char> w((size_t) env->GetArrayLength(weights));
    env->GetByteArrayRegion(weights, 0, (jsize) w.size(), (jbyte*) w.data());
    const bool ok = n->load(text(env, param), w.data(), w.size(), backend == 1 ? lrf::LrNet::kGpu : lrf::LrNet::kCpu, threads);
    if (!ok) { delete n; return 0; }
    return reinterpret_cast<jlong>(n);
}
JNIEXPORT void JNICALL FN(netDestroy)(JNIEnv*, jclass, jlong h) { delete net(h); }
JNIEXPORT jstring JNICALL FN(netDevice)(JNIEnv* env, jclass, jlong h) { return env->NewStringUTF(net(h) ? net(h)->device().c_str() : ""); }
/** {ok, ms per megapixel, worst difference against the reference}. */
JNIEXPORT jfloatArray JNICALL FN(netProbe)(JNIEnv* env, jclass, jlong h, jlong reference) {
    float v[3] = {0, 0, 0};
    if (net(h)) guarded("netProbe", [&] { const auto p = net(h)->probe(net(reference)); v[0] = p.ok ? 1.f : 0.f; v[1] = p.msPerMegapixel; v[2] = p.worstError; return 0; });
    jfloatArray a = env->NewFloatArray(3);
    if (a) env->SetFloatArrayRegion(a, 0, 3, v);
    return a;
}

// ------------------------------------------------------------------ measurements

/** CPU time used by this process so far, in ms (user + system). */
JNIEXPORT jlong JNICALL FN(cpuMs)(JNIEnv*, jclass) {
    rusage u{};
    getrusage(RUSAGE_SELF, &u);
    return (jlong) (u.ru_utime.tv_sec + u.ru_stime.tv_sec) * 1000 + (u.ru_utime.tv_usec + u.ru_stime.tv_usec) / 1000;
}

/** A synthetic burst (texture, edges, noise and hand shake) to time the engine without the camera. */
JNIEXPORT jlong JNICALL FN(synthetic)(JNIEnv*, jclass, jint w, jint h, jint frames) {
    lrf::Burst* out = nullptr;
    guarded("synthetic", [&] {
        auto b = std::make_unique<lrf::Burst>(w, h, 0, 0, w, h);
        std::vector<uint16_t> px((size_t) w * h);
        for (int i = 0; i < frames; ++i) {
            lrf::Pool::get().ranges(h, 32, [&](int y0, int y1) {
                uint32_t r = 2463534242u + (uint32_t) (i * 7919 + y0);
                for (int y = y0; y < y1; ++y)
                    for (int x = 0; x < w; ++x) {
                        const int X = x + 3 * i, Y = y - 2 * i;
                        const int t = ((X >> 5) ^ (Y >> 5)) & 1 ? 300 : 140;
                        const int f = (((X * 7 + Y * 3) >> 3) & 31) * 4;
                        r ^= r << 13; r ^= r >> 17; r ^= r << 5;
                        px[(size_t) y * w + x] = (uint16_t) (64 + t + f + (int) (r % 23) - 11);
                    }
            });
            lrf::FrameMeta m;
            m.refCandidate = i == 0;
            b->add16(px.data(), w * 2, px.size() * 2, m);
        }
        out = b.release();
        return 0;
    });
    return reinterpret_cast<jlong>(out);
}

}  // extern "C"
