// JNI bridge for the RAW engine (dev.absolutelr.camera.engine.RawNative).
#include <android/bitmap.h>
#include <android/log.h>
#include <jni.h>

#include "lr_raw.h"

#define LOG_TAG "LrRaw"

namespace {
lr::RawBurst* burst(jlong h) { return reinterpret_cast<lr::RawBurst*>(h); }
}

extern "C" {

JNIEXPORT jlong JNICALL
Java_dev_absolutelr_camera_engine_RawNative_create(JNIEnv*, jclass, jint srcW, jint srcH, jint cropX, jint cropY,
                                                   jint w, jint h, jint maxFrames) {
    if (w < 64 || h < 64 || maxFrames < 1) return 0;
    return reinterpret_cast<jlong>(new lr::RawBurst(srcW, srcH, cropX, cropY, w, h, maxFrames));
}

JNIEXPORT jint JNICALL
Java_dev_absolutelr_camera_engine_RawNative_add(JNIEnv* env, jclass, jlong h, jobject buffer, jint rowStride) {
    auto* b = burst(h);
    if (!b) return -10;
    auto* data = static_cast<const uint16_t*>(env->GetDirectBufferAddress(buffer));
    const jlong cap = env->GetDirectBufferCapacity(buffer);
    if (!data || cap <= 0) return -11;
    return b->add(data, rowStride, (size_t) cap);
}

/**
 * meta:   black[4], white, wb[4], ccm[9], noiseS, noiseO            (20 floats)
 * ints:   cfa, lscW, lscH, rotation, look, cropW, cropH             (7)
 * params: exposureGain, hdr, sharpen, denoise, mergeStrength,
 *         saturation, contrast, temperature, tint, keyTarget, evComp  (11)
 * stats:  frames, meanWeight, noise, shortGain, longGain, clipped%,
 *         msAlign, msMerge, msDemosaic, msFinish, aeGain, sceneKey    (12, out)
 */
JNIEXPORT jint JNICALL
Java_dev_absolutelr_camera_engine_RawNative_process(JNIEnv* env, jclass, jlong h, jobject bitmap, jfloatArray metaArr,
                                                    jfloatArray lscArr, jintArray intsArr, jfloatArray paramsArr,
                                                    jfloatArray statsArr) {
    auto* b = burst(h);
    if (!b || !bitmap) return -10;
    if (env->GetArrayLength(metaArr) < 20 || env->GetArrayLength(intsArr) < 7 || env->GetArrayLength(paramsArr) < 11) return -12;
    float meta[20], params[11];
    jint ints[7];
    env->GetFloatArrayRegion(metaArr, 0, 20, meta);
    env->GetIntArrayRegion(intsArr, 0, 7, ints);
    env->GetFloatArrayRegion(paramsArr, 0, 11, params);

    lr::RawMeta m;
    for (int i = 0; i < 4; ++i) m.black[i] = meta[i];
    m.white = meta[4];
    for (int i = 0; i < 4; ++i) m.wb[i] = meta[5 + i];
    for (int i = 0; i < 9; ++i) m.ccm[i] = meta[9 + i];
    m.noiseS = meta[18];
    m.noiseO = meta[19];
    m.cfa = ints[0];
    m.lscW = ints[1];
    m.lscH = ints[2];
    if (lscArr && m.lscW > 0 && m.lscH > 0) {
        const jsize n = env->GetArrayLength(lscArr);
        if (n >= m.lscW * m.lscH * 4) {
            m.lsc.resize((size_t) m.lscW * m.lscH * 4);
            env->GetFloatArrayRegion(lscArr, 0, (jsize) m.lsc.size(), m.lsc.data());
        } else {
            m.lscW = m.lscH = 0;
        }
    } else {
        m.lscW = m.lscH = 0;
    }

    lr::ProcessParams p;
    p.rotation = ints[3];
    p.look.look = ints[4];
    p.cropW = ints[5];
    p.cropH = ints[6];
    p.exposureGain = params[0];
    p.hdrStrength = params[1];
    p.sharpen = params[2];
    p.denoise = params[3];
    p.mergeStrength = params[4];
    p.look.saturation = params[5];
    p.look.contrast = params[6];
    p.look.temperature = params[7];
    p.look.tint = params[8];
    p.keyTarget = params[9];
    p.evComp = params[10];

    int ow, oh;
    b->outputSize(p, &ow, &oh);
    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) return -13;
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) return -14;
    if ((int) info.width != ow || (int) info.height != oh) return -15;
    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) return -16;
    lr::Stats st;
    const int r = b->process(m, p, static_cast<uint8_t*>(pixels), (int) info.stride, &st);
    AndroidBitmap_unlockPixels(env, bitmap);
    if (statsArr && env->GetArrayLength(statsArr) >= 12) {
        const float s[12] = {(float) st.frames, st.meanMergeWeight, st.noiseSigma, st.shortGain, st.longGain, st.clippedPct,
                             (float) st.msAlign, (float) st.msMerge, (float) st.msDemosaic, (float) st.msFinish, st.aeGain, st.sceneKey};
        env->SetFloatArrayRegion(statsArr, 0, 12, s);
    }
    __android_log_print(ANDROID_LOG_INFO, LOG_TAG, "frames %d w %.2f align %d merge %d demosaic %d finish %d ms",
                        st.frames, st.meanMergeWeight, st.msAlign, st.msMerge, st.msDemosaic, st.msFinish);
    return r;
}

JNIEXPORT void JNICALL
Java_dev_absolutelr_camera_engine_RawNative_destroy(JNIEnv*, jclass, jlong h) {
    delete burst(h);
}

}  // extern "C"
