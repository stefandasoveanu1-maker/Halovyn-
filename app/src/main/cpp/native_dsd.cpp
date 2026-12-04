#include "native_dsd.h"

#include <jni.h>

static const uint8_t* bytes_of(JNIEnv* env, jbyteArray group, jint groupSize, jint* limit, jbyte** raw) {
    *raw = nullptr;
    *limit = groupSize;
    if (group == nullptr) return nullptr;
    jsize len = env->GetArrayLength(group);
    if (*limit > len) *limit = static_cast<jint>(len);
    *raw = env->GetByteArrayElements(group, nullptr);
    return *raw == nullptr ? nullptr : reinterpret_cast<const uint8_t*>(*raw);
}

extern "C" {

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativeDsd_bitOnesNative(JNIEnv*, jclass, jint value) {
    return bit_ones(value);
}

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativeDsd_bitSpanNative(JNIEnv* env, jclass, jbyteArray data, jint base, jint count) {
    if (data == nullptr || count <= 0) return 0;
    jsize len = env->GetArrayLength(data);
    if (base < 0 || static_cast<jlong>(base) + count > len) {
        env->ThrowNew(env->FindClass("java/lang/IndexOutOfBoundsException"), "span");
        return 0;
    }
    jbyte* raw = env->GetByteArrayElements(data, nullptr);
    if (raw == nullptr) return 0;
    int ones = bit_span(reinterpret_cast<const uint8_t*>(raw), base, count);
    env->ReleaseByteArrayElements(data, raw, JNI_ABORT);
    return ones;
}

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativeDsd_trackNative(JNIEnv*, jclass, jint min, jint rate, jint channels) {
    return dsd_track(min, rate, channels);
}

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativeDsd_bytesNative(JNIEnv*, jclass, jint trackBytes, jint chunkBytes) {
    return dsd_bytes(trackBytes, chunkBytes);
}

JNIEXPORT jboolean JNICALL
Java_app_halovyn_visualizer_NativeDsd_fastNative(JNIEnv*, jclass, jlong bitPos, jint step) {
    return dsd_fast(bitPos, step) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativeDsd_sumNative(JNIEnv* env, jclass, jbyteArray group, jint groupSize, jboolean interleaved, jint channels, jint channel, jint block, jlong bitPos, jint step, jlong blockBits) {
    jint limit = 0;
    jbyte* raw = nullptr;
    const uint8_t* data = bytes_of(env, group, groupSize, &limit, &raw);
    if (group != nullptr && raw == nullptr) return -1;
    int ones = dsd_ones(data, limit, interleaved == JNI_TRUE, channels, channel, block, bitPos, step, blockBits);
    if (raw != nullptr) env->ReleaseByteArrayElements(group, raw, JNI_ABORT);
    return ones;
}

JNIEXPORT jboolean JNICALL
Java_app_halovyn_visualizer_NativeDsd_bothNative(JNIEnv* env, jclass, jbyteArray group, jint groupSize, jboolean interleaved, jint block, jlong bitPos, jint step, jlong blockBits, jintArray into) {
    if (into == nullptr || env->GetArrayLength(into) < 2) return JNI_FALSE;
    jint limit = 0;
    jbyte* raw = nullptr;
    const uint8_t* data = bytes_of(env, group, groupSize, &limit, &raw);
    if (group != nullptr && raw == nullptr) return JNI_FALSE;
    int pair[2];
    bool ok = dsd_both(data, limit, interleaved == JNI_TRUE, block, bitPos, step, blockBits, pair);
    if (raw != nullptr) env->ReleaseByteArrayElements(group, raw, JNI_ABORT);
    if (!ok) return JNI_FALSE;
    jint out[2] = { pair[0], pair[1] };
    env->SetIntArrayRegion(into, 0, 2, out);
    return JNI_TRUE;
}

}
