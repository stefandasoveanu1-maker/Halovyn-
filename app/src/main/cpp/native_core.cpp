#include "native_rules.h"

#include <jni.h>
#include <cstddef>

static_assert(sizeof(PulseOut) == 32, "pulse");
static_assert(offsetof(PulseOut, carry) == 8, "carry");
static_assert(offsetof(PulseOut, anchor) == 16, "anchor");
static_assert(offsetof(PulseOut, flags) == 24, "flags");
static_assert(offsetof(PulseOut, gain) == 28, "gain");

extern "C" {

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativeCore_afterNative(JNIEnv*, jclass, jint index, jint count, jint repeat) {
    return queue_after(index, count, repeat);
}

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativeCore_skipNative(JNIEnv*, jclass, jint index, jint count, jint direction) {
    return queue_skip(index, count, direction);
}

JNIEXPORT jboolean JNICALL
Java_app_halovyn_visualizer_NativeCore_mixStartNative(JNIEnv*, jclass, jint left, jint window) {
    return mix_start(left, window) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativeCore_mixNextNative(JNIEnv*, jclass, jint index, jint count, jint repeat) {
    return mix_next(index, count, repeat);
}

JNIEXPORT jlong JNICALL
Java_app_halovyn_visualizer_NativeCore_untilNative(JNIEnv*, jclass, jlong now, jint minutes) {
    return sleep_until(now, minutes);
}

JNIEXPORT jboolean JNICALL
Java_app_halovyn_visualizer_NativeCore_dueNative(JNIEnv*, jclass, jlong until, jlong now) {
    return sleep_due(until, now) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_app_halovyn_visualizer_NativeCore_fadingNative(JNIEnv*, jclass, jlong until, jlong now, jboolean quiet) {
    return sleep_fading(until, now, quiet == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jfloat JNICALL
Java_app_halovyn_visualizer_NativeCore_gainNative(JNIEnv*, jclass, jlong until, jlong now, jboolean quiet) {
    return sleep_gain(until, now, quiet == JNI_TRUE);
}

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativeCore_minutesLeftNative(JNIEnv*, jclass, jlong until, jlong now) {
    return sleep_minutes(until, now);
}

JNIEXPORT void JNICALL
Java_app_halovyn_visualizer_NativeCore_heardNative(JNIEnv* env, jclass, jint heard, jlong carry, jlong anchor, jlong now, jboolean playing, jlongArray out) {
    if (out == nullptr || env->GetArrayLength(out) < 3) return;
    HeardMark mark = heard_advance(heard, carry, anchor, now, playing == JNI_TRUE);
    jlong packed[3] = { mark.heard, mark.carry, mark.anchor };
    env->SetLongArrayRegion(out, 0, 3, packed);
}

JNIEXPORT jboolean JNICALL
Java_app_halovyn_visualizer_NativeCore_pulseNative(JNIEnv* env, jclass, jobject buf, jint heard, jlong carry, jlong anchor, jlong now, jboolean playing, jlong until, jboolean quiet) {
    if (buf == nullptr || env->GetDirectBufferCapacity(buf) < static_cast<jlong>(sizeof(PulseOut))) return JNI_FALSE;
    void* raw = env->GetDirectBufferAddress(buf);
    if (raw == nullptr) return JNI_FALSE;
    PulseOut out = pulse_out(heard, carry, anchor, now, playing == JNI_TRUE, until, quiet == JNI_TRUE);
    std::memcpy(raw, &out, sizeof(out));
    return JNI_TRUE;
}

}
