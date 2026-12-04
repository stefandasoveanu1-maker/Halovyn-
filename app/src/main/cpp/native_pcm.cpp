#include "native_pcm.h"

#include <jni.h>

extern "C" {

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativePcm_bytesNative(JNIEnv*, jclass, jint min, jint rate, jint channels, jboolean lean, jboolean wide) {
    return pcm_bytes(min, rate, channels, lean == JNI_TRUE, wide == JNI_TRUE);
}

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativePcm_framesNative(JNIEnv*, jclass, jint trackBytes, jint channels, jboolean lean) {
    return pcm_frames(trackBytes, channels, lean == JNI_TRUE);
}

JNIEXPORT jfloat JNICALL
Java_app_halovyn_visualizer_NativePcm_ofNative(JNIEnv*, jclass, jint choice) {
    return pcm_volume(choice);
}

JNIEXPORT jfloat JNICALL
Java_app_halovyn_visualizer_NativePcm_capNative(JNIEnv*, jclass, jfloat volume) {
    return pcm_cap(volume);
}

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativePcm_alsaFramesNative(JNIEnv*, jclass, jint periodFrames, jint periods) {
    return alsa_frames(periodFrames, periods);
}

JNIEXPORT jint JNICALL
Java_app_halovyn_visualizer_NativePcm_alsaMsNative(JNIEnv*, jclass, jint frames, jint rate) {
    return alsa_ms(frames, rate);
}

JNIEXPORT jboolean JNICALL
Java_app_halovyn_visualizer_NativePcm_alsaFitsNative(JNIEnv*, jclass, jint bufferFrames, jint periodFrames) {
    return alsa_fits(bufferFrames, periodFrames) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_app_halovyn_visualizer_NativePcm_writeNative(JNIEnv* env, jclass, jfloat volume, jfloat duck, jfloat sleep, jint balance, jboolean mono, jfloatArray out) {
    if (out == nullptr || env->GetArrayLength(out) < 2) return JNI_FALSE;
    jfloat* raw = env->GetFloatArrayElements(out, nullptr);
    if (raw == nullptr) return JNI_FALSE;
    pcm_gain(volume, duck, sleep, balance, mono == JNI_TRUE, raw);
    env->ReleaseFloatArrayElements(out, raw, 0);
    return JNI_TRUE;
}

}
