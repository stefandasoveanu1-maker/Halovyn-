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
