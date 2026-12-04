#include <jni.h>
#include <string>
#include <vector>
#include "prism.hpp"

extern "C" JNIEXPORT jstring JNICALL Java_app_combcode_Native_version(JNIEnv* e, jobject) {
    return e->NewStringUTF("combcore 0.2");
}

// Returns int[]: [width, height, argb...] or null on error (message via Native.lastError).
static std::string g_err;
extern "C" JNIEXPORT jstring JNICALL Java_app_combcode_Native_lastError(JNIEnv* e, jobject) {
    return e->NewStringUTF(g_err.c_str());
}
extern "C" JNIEXPORT jint JNICALL Java_app_combcode_Native_capacity(JNIEnv*, jobject, jint size, jint ecc, jint mode) {
    try { return prism::capacityPayload(size, ecc, mode); } catch (...) { return 0; }
}
extern "C" JNIEXPORT jintArray JNICALL Java_app_combcode_Native_encode(
        JNIEnv* e, jobject, jbyteArray payload, jint size, jint ecc, jint mode, jint scale) {
    try {
        jsize n = e->GetArrayLength(payload);
        std::vector<uint8_t> p(n);
        e->GetByteArrayRegion(payload, 0, n, reinterpret_cast<jbyte*>(p.data()));
        prism::Image img = prism::encode(p, size, ecc, mode, prism::TYPE_TEXT, scale);
        size_t px = (size_t)img.width * img.height;
        std::vector<jint> out(2 + px);
        out[0] = img.width; out[1] = img.height;
        for (size_t i = 0; i < px; i++) {
            const uint8_t* s = &img.rgba[i * 4];
            out[2 + i] = (jint)(((uint32_t)s[3] << 24) | ((uint32_t)s[0] << 16) | ((uint32_t)s[1] << 8) | s[2]);
        }
        jintArray r = e->NewIntArray((jsize)out.size());
        e->SetIntArrayRegion(r, 0, (jsize)out.size(), out.data());
        return r;
    } catch (const std::exception& ex) { g_err = ex.what(); return nullptr; }
}
