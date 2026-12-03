#include <jni.h>
extern "C" JNIEXPORT jstring JNICALL Java_app_combcode_Native_version(JNIEnv* e, jobject) { return e->NewStringUTF("combcore 0.1"); }
