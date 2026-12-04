#include <jni.h>
#include <cmath>

extern "C"
JNIEXPORT void JNICALL
Java_app_halovyn_visualizer_NativeMix_gains(JNIEnv* env, jclass, jfloat t, jfloatArray out) {
    if (out == nullptr || env->GetArrayLength(out) < 2) return;
    if (t < 0.f) t = 0.f;
    if (t > 1.f) t = 1.f;
    double angle = static_cast<double>(t) * 1.5707963267948966;
    jfloat pair[2];
    pair[0] = static_cast<jfloat>(std::cos(angle));
    pair[1] = static_cast<jfloat>(std::sin(angle));
    env->SetFloatArrayRegion(out, 0, 2, pair);
}
