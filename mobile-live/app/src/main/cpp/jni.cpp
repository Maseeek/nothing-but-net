// JNI bridge. Frames are read in place from the camera's direct buffers and results are written to
// a direct buffer owned by Kotlin, so nothing is copied or allocated per frame.
#include <jni.h>
#include <time.h>

#include <algorithm>
#include <cstdint>

#include "nbn/engine.h"

namespace {

nbn::Engine* engine(jlong handle) { return reinterpret_cast<nbn::Engine*>(handle); }

// Must match ShotEngine.kt.
struct Result {
    int32_t event, phase, ballVisible, sceneChanged;
    float ballX, ballY, ballR;
    int32_t hasArc;
    float ax, bx, ay, by, cy;
    float entry, release, confidence;
    int32_t makes, misses;
    float stepMicros;
};
static_assert(sizeof(Result) == 76);

int64_t nowNs() {
    timespec t{};
    clock_gettime(CLOCK_MONOTONIC, &t);
    return t.tv_sec * 1'000'000'000LL + t.tv_nsec;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_com_nothingbutnet_live_engine_ShotEngine_nativeCreate(
    JNIEnv*, jclass, jfloat lx, jfloat ly, jfloat rx, jfloat ry, jfloat ballToRim, jboolean hasNet,
    jfloat releaseDropM) {
    nbn::Config c;
    c.rimLeft = {lx, ly};
    c.rimRight = {rx, ry};
    c.ballToRim = ballToRim;
    c.hasNet = hasNet;
    c.releaseDropM = releaseDropM;
    return reinterpret_cast<jlong>(new nbn::Engine(c));
}

JNIEXPORT void JNICALL Java_com_nothingbutnet_live_engine_ShotEngine_nativeDestroy(JNIEnv*, jclass,
                                                                                   jlong handle) {
    delete engine(handle);
}

JNIEXPORT void JNICALL Java_com_nothingbutnet_live_engine_ShotEngine_nativeSetRim(
    JNIEnv*, jclass, jlong handle, jfloat lx, jfloat ly, jfloat rx, jfloat ry) {
    engine(handle)->setRim({lx, ly}, {rx, ry});
}

JNIEXPORT jboolean JNICALL Java_com_nothingbutnet_live_engine_ShotEngine_nativeStep(
    JNIEnv* env, jclass, jlong handle, jobject luma, jint offset, jint width, jint height,
    jint rowStride, jint pixelStride, jint rotation, jlong tNs, jobject out) {
    auto* base = static_cast<const uint8_t*>(env->GetDirectBufferAddress(luma));
    auto* result = static_cast<Result*>(env->GetDirectBufferAddress(out));
    const jlong capacity = env->GetDirectBufferCapacity(luma);
    const jlong last = offset + static_cast<jlong>(height - 1) * rowStride +
                       static_cast<jlong>(width - 1) * pixelStride;
    if (!base || !result || width <= 0 || height <= 0 || offset < 0 || last >= capacity) return false;

    nbn::FrameView f;
    f.y = base + offset;
    f.width = width;
    f.height = height;
    f.rowStride = rowStride;
    f.pixelStride = pixelStride;
    f.rotation = rotation;
    f.tNs = tNs;
    const int64_t start = nowNs();
    const nbn::Output& o = engine(handle)->step(f);
    const int64_t end = nowNs();

    result->event = static_cast<int32_t>(o.event);
    result->phase = static_cast<int32_t>(o.phase);
    result->ballVisible = o.ballVisible;
    result->sceneChanged = o.sceneChanged;
    result->ballX = o.ball.x;
    result->ballY = o.ball.y;
    result->ballR = o.ballRadius;
    result->hasArc = o.hasArc;
    result->ax = o.ax;
    result->bx = o.bx;
    result->ay = o.ay;
    result->by = o.by;
    result->cy = o.cy;
    result->entry = o.shot.entryDeg;
    result->release = o.shot.releaseDeg;
    result->confidence = o.shot.confidence;
    result->makes = o.makes;
    result->misses = o.misses;
    result->stepMicros = static_cast<float>(end - start) / 1000.f;
    return true;
}

// Downscaled YUV to RGBA, upright, for showing a clip behind the overlay. `out` is width*height*4.
JNIEXPORT void JNICALL Java_com_nothingbutnet_live_engine_ShotEngine_nativeToRgba(
    JNIEnv* env, jclass, jobject yBuf, jint yOffset, jint yRow, jint yPixel, jobject uBuf,
    jobject vBuf, jint uvOffset, jint uvRow, jint uvPixel, jint srcW, jint srcH, jint rotation,
    jobject outBuf, jint outW, jint outH) {
    auto* y = static_cast<const uint8_t*>(env->GetDirectBufferAddress(yBuf));
    auto* u = static_cast<const uint8_t*>(env->GetDirectBufferAddress(uBuf));
    auto* v = static_cast<const uint8_t*>(env->GetDirectBufferAddress(vBuf));
    auto* out = static_cast<uint8_t*>(env->GetDirectBufferAddress(outBuf));
    if (!y || !u || !v || !out) return;
    if (env->GetDirectBufferCapacity(outBuf) < static_cast<jlong>(outW) * outH * 4) return;
    const jlong yCap = env->GetDirectBufferCapacity(yBuf);
    const jlong uCap = env->GetDirectBufferCapacity(uBuf), vCap = env->GetDirectBufferCapacity(vBuf);
    const int uprightW = rotation % 180 == 0 ? srcW : srcH, uprightH = rotation % 180 == 0 ? srcH : srcW;
    for (int oy = 0; oy < outH; oy++) {
        const int uy = oy * uprightH / outH;
        for (int ox = 0; ox < outW; ox++) {
            const int ux = ox * uprightW / outW;
            int bx = ux, by = uy;
            if (rotation == 90) bx = uy, by = srcH - 1 - ux;
            else if (rotation == 180) bx = srcW - 1 - ux, by = srcH - 1 - uy;
            else if (rotation == 270) bx = srcW - 1 - uy, by = ux;
            const jlong yi = yOffset + static_cast<jlong>(by) * yRow + static_cast<jlong>(bx) * yPixel;
            const jlong ci = uvOffset + static_cast<jlong>(by / 2) * uvRow + static_cast<jlong>(bx / 2) * uvPixel;
            if (yi >= yCap || ci >= uCap || ci >= vCap) continue;
            const int c = 298 * (y[yi] - 16), d = u[ci] - 128, e = v[ci] - 128;
            uint8_t* px = out + (static_cast<size_t>(oy) * outW + ox) * 4;
            px[0] = static_cast<uint8_t>(std::clamp((c + 459 * e + 128) >> 8, 0, 255));
            px[1] = static_cast<uint8_t>(std::clamp((c - 55 * d - 136 * e + 128) >> 8, 0, 255));
            px[2] = static_cast<uint8_t>(std::clamp((c + 541 * d + 128) >> 8, 0, 255));
            px[3] = 255;
        }
    }
}

}  // extern "C"
