# Manifestul și layout-ul sunt păstrate de aapt. Fără { *; }, R8 poate optimiza metodele.
-allowaccessmodification

# Kotlin intră doar odată cu androidx.core. Nu ținem stdlib-ul.
# Regulile din bibliotecă rămân. Avertismentele pentru codul nefolosit nu opresc build-ul.
-dontwarn kotlin.**
-dontwarn kotlinx.**

-keepclasseswithmembernames class app.halovyn.visualizer.NativeMix {
    native <methods>;
}

-keepclasseswithmembernames class app.halovyn.visualizer.NativeCore {
    native <methods>;
}

-keepclasseswithmembernames class app.halovyn.visualizer.NativePcm {
    native <methods>;
}

-keepclasseswithmembernames class app.halovyn.visualizer.NativeDsd {
    native <methods>;
}

# Versiunea de lansare nu scrie jurnale de depanare (cerință pentru producție în Google Play):
# R8 scoate apelurile Log.v și Log.d. Avertismentele și erorile (Log.w, Log.e) rămân.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
