package app.halovyn.visualizer

import android.app.Application

class HalovynApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashCatch.install(this)
        if (!CrashCatch.isCrashProcess()) {
            // Primele secunde după pornire (inclusiv prima deschidere după instalare/actualizare).
            HangWatch.arm(this, 30)
        }
    }
}
