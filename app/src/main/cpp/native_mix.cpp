#include "native_rules.h"

#include <jni.h>

extern "C"
JNIEXPORT jlong JNICALL
Java_app_halovyn_visualizer_NativeMix_gainsPacked(JNIEnv*, jclass, jfloat t) {
    return static_cast<jlong>(fade_packed(t));
}
