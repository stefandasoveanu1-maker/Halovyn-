#include <jni.h>
#include <cstdint>

static int queue_after(int index, int count, int repeat) {
    if (count <= 0 || index < 0 || index >= count) return -1;
    if (count > 1 && repeat == 2) repeat = 0;
    if (repeat == 2) return index;
    int next = index + 1;
    if (next < count) return next;
    if (repeat == 1) return 0;
    return -1;
}

static int queue_skip(int index, int count, int direction) {
    if (count <= 0) return -1;
    if (count == 1) return 0;
    if (index < 0 || index >= count) index = 0;
    int next = index + (direction < 0 ? -1 : 1);
    if (next < 0) return count - 1;
    if (next >= count) return 0;
    return next;
}

static bool mix_start(int left, int window) {
    if (window < 500 || left < 250) return false;
    return left <= window;
}

static int mix_next(int index, int count, int repeat) {
    if (count <= 0 || index < 0 || index >= count) return -1;
    if (repeat == 2) return index;
    if (count == 1) return repeat == 0 ? -1 : 0;
    int next = index + 1;
    if (next < count) return next;
    if (repeat == 1) return 0;
    return -1;
}

static int64_t sleep_until(int64_t now, int minutes) {
    if (minutes <= 0) return 0;
    int64_t start = now < 0 ? 0 : now;
    return start + static_cast<int64_t>(minutes) * 60000LL;
}

static bool sleep_due(int64_t until, int64_t now) {
    return until > 0 && now >= until;
}

static bool sleep_fading(int64_t until, int64_t now, bool quiet) {
    return quiet && until > 0 && until - now < 20000;
}

static float sleep_gain(int64_t until, int64_t now, bool quiet) {
    if (!sleep_fading(until, now, quiet)) return 1.0f;
    float gain = static_cast<float>(until - now) / 20000.0f;
    return gain < 0.15f ? 0.15f : gain;
}

static int sleep_minutes(int64_t until, int64_t now) {
    if (until <= 0) return 0;
    int64_t left = until - now;
    if (left <= 0) return 0;
    return static_cast<int>((left + 59999LL) / 60000LL);
}

static void heard_add(int& heard, int64_t& carry, int64_t delta) {
    if (delta <= 0) return;
    carry += delta;
    int gained = static_cast<int>(carry / 1000LL);
    if (gained > 0) {
        carry -= static_cast<int64_t>(gained) * 1000LL;
        heard += gained;
    }
}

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
    int heardNow = heard;
    int64_t carryNow = carry;
    int64_t anchorNow = 0;
    bool on = playing == JNI_TRUE;
    if (!on) {
        if (anchor != 0) heard_add(heardNow, carryNow, now - anchor);
    } else if (anchor == 0) {
        anchorNow = now;
    } else {
        heard_add(heardNow, carryNow, now - anchor);
        anchorNow = now;
    }
    jlong packed[3] = { heardNow, carryNow, anchorNow };
    env->SetLongArrayRegion(out, 0, 3, packed);
}

}
