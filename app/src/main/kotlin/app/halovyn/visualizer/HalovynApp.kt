package app.halovyn.visualizer

import android.app.Application
import android.content.Context

class HalovynApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashCatch.install(this)
        if (!CrashCatch.isCrashProcess()) {
            // Primele secunde după pornire (inclusiv prima deschidere după instalare/actualizare).
            HangWatch.arm(this, 30)
            warmPrefs()
            warmNative()
        }
    }

    /**
     * Citește setările de pe disc în fundal, cât timp sistemul încă pregătește ecranul.
     * Când MainActivity și PlaybackService le cer, sunt deja în memorie și firul principal
     * nu mai așteaptă după disc (important pe telefoanele lente cu memorie eMMC).
     */
    private fun warmPrefs() {
        val app: Context = this
        try {
            val warm = Thread({
                try {
                    app.getSharedPreferences("halovyn", Context.MODE_PRIVATE).getBoolean("wizardDone", false)
                } catch (ignored: Throwable) {
                }
            }, "halovyn-setari")
            warm.isDaemon = true
            warm.start()
        } catch (ignored: Throwable) {
        }
    }

    /**
     * Încarcă bibliotecile native (libhalovyn.so, libhalovyn_pcm.so) în fundal. Altfel prima încărcare
     * (dlopen + relocări) se făcea pe firul principal, la primul tic al serviciului de redare sau la
     * prima piesă, chiar în secundele primei deschideri — vizibil pe telefoanele lente pe 32 de biți.
     * Dacă firul principal le cere între timp, doar așteaptă să se termine aceeași încărcare.
     */
    private fun warmNative() {
        try {
            val warm = Thread({
                try {
                    NativeCore.ready()
                } catch (ignored: Throwable) {
                }
                try {
                    NativePcm.ready()
                } catch (ignored: Throwable) {
                }
            }, "halovyn-nativ")
            warm.isDaemon = true
            warm.priority = Thread.NORM_PRIORITY - 1
            warm.start()
        } catch (ignored: Throwable) {
        }
    }
}
