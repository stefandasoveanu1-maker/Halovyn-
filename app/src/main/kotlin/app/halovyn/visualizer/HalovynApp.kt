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
}
