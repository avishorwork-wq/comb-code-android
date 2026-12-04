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
static bool validUtf8(const std::vector<uint8_t>& v) {
    size_t i = 0, n = v.size();
    while (i < n) {
        uint8_t c = v[i]; int k = 0;
        if (c < 0x80) k = 0; else if ((c & 0xE0) == 0xC0 && c >= 0xC2) k = 1; else if ((c & 0xF0) == 0xE0) k = 2; else if ((c & 0xF8) == 0xF0 && c <= 0xF4) k = 3; else return false;
        if (i + k >= n + (k ? 0 : 1) && k) return false;
        for (int j = 1; j <= k; j++) { if (i + j >= n || (v[i + j] & 0xC0) != 0x80) return false; }
        i += k + 1;
    }
    return true;
}
extern "C" JNIEXPORT jintArray JNICALL Java_app_combcode_Native_encode(
        JNIEnv* e, jobject, jbyteArray payload, jint size, jint ecc, jint mode, jint scale) {
    try {
        jsize n = e->GetArrayLength(payload);
        std::vector<uint8_t> p(n);
        e->GetByteArrayRegion(payload, 0, n, reinterpret_cast<jbyte*>(p.data()));
        prism::Image img = prism::encode(p, size, ecc, mode, validUtf8(p) ? prism::TYPE_TEXT : prism::TYPE_BINARY, scale);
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
