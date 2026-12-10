package app.halovyn.visualizer

import android.app.Application
import android.content.Context

class HalovynApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Înainte de orice scriere în halovyn.xml (sincronizarea limbii pe Android 13+, setările de pornire).
        RestoreMark.look(this)
        CrashCatch.install(this)
        if (!CrashCatch.isCrashProcess()) {
            // Primele secunde după pornire (inclusiv prima deschidere după instalare/actualizare).
            HangWatch.arm(this, 30)
            warmPrefs()
            warmNative()
            installProfile()
        }
    }

    /**
     * Scrie profilul de pornire (baseline-prof.txt, compilat în APK ca assets/dexopt/baseline.prof)
     * acolo unde îl caută ART, ca sistemul să compileze dinainte codul de pornire. Biblioteca
     * profileinstaller face asta de obicei din providerul androidx.startup, pe care manifestul îl scoate
     * (ca să nu ruleze nimic în plus pe firul principal la pornire). Fără acest apel, profilul nu ajungea
     * niciodată pe telefon la instalarea din APK, din alte magazine (de ex. AppGallery pe Huawei/Honor
     * fără Google) sau după o restaurare, iar pornirea la rece rula interpretat, încet pe telefoanele
     * pe 32 de biți. Google Play își trimite singur profilul; acolo apelul doar constată că e la zi.
     * Rulează pe un fir de fundal, cu prioritate mică, după ce trece prima deschidere (ca biblioteca:
     * 5–6 s după pornire). Dacă profilul pentru versiunea instalată e deja scris, se oprește imediat.
     */
    private fun installProfile() {
        val app: Context = this
        try {
            val write = Thread({
                try {
                    Thread.sleep(PROFILE_DELAY_MS)
                    androidx.profileinstaller.ProfileInstaller.writeProfile(app, { work -> work.run() }, ProfileNote)
                } catch (ignored: Throwable) {
                }
            }, "halovyn-profil")
            write.isDaemon = true
            write.priority = Thread.MIN_PRIORITY
            write.start()
        } catch (ignored: Throwable) {
        }
    }

    private companion object {
        const val PROFILE_DELAY_MS: Long = 5500L
    }

    /** Scrie în jurnal rezultatul (HalovynProfil), ca testul de pe emulator să vadă dacă profilul a ajuns pe telefon. */
    private object ProfileNote : androidx.profileinstaller.ProfileInstaller.DiagnosticsCallback {
        override fun onDiagnosticReceived(code: Int, data: Any?) {
        }

        override fun onResultReceived(code: Int, data: Any?) {
            try {
                android.util.Log.i("HalovynProfil", "rezultat=" + code)
            } catch (ignored: Throwable) {
            }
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
                    val prefs = app.getSharedPreferences("halovyn", Context.MODE_PRIVATE)
                    prefs.getBoolean("wizardDone", false)
                    // Setările portabile: readuse din backup pe un telefon nou, apoi ținute la zi în copie.
                    PrefCopy.start(app, prefs)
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
