package app.halovyn.visualizer

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.os.Build
import android.util.Log
import java.util.Locale

/**
 * Suprascrierea de configurație pentru limba aleasă în aplicație (și fundalul mereu întunecat).
 *
 * Android aplică suprascrierea dată la createConfigurationContext peste fiecare configurație
 * nouă a sistemului (ResourcesManager: rebaseActivityOverrideConfig / applyConfigurationToResources).
 * Înainte copiam toată configurația de la deschidere, deci câștigau mereu valorile vechi:
 * orientarea, lățimea ecranului, densitatea („Mărimea afișării”, pliabile, ecran extern),
 * mărimea fontului și limitele ferestrei (ferestre multiple, tablete). Configuration() pornește
 * cu toate câmpurile nedefinite, iar updateFrom copiază doar câmpurile definite, așa că aici
 * fixăm numai limba și modul întunecat; restul urmează telefonul, pe toate versiunile de la API 24.
 */
object TongueConfig {
    @JvmStatic fun of(locale: Locale, night: Boolean): Configuration {
        return of(locale, night, 0f)
    }

    /**
     * La fel, pentru o fereastră nou creată, cu mărimea fontului raportată acum de sistem (system).
     * Pe Android 7.0–7.1 (API 24–25), resursele create cu limba aleasă nu primesc noul fontScale nici
     * într-o fereastră nouă (testul de pe emulator: resurse 1.0, sistem 1.3), așa că acolo îl punem
     * explicit; fereastra se reface la fiecare schimbare a fontului (MainActivity.staleScale), deci
     * ia mereu valoarea curentă. De la Android 8.0, fontul nu se fixează și urmează singur telefonul.
     */
    @JvmStatic fun of(locale: Locale, night: Boolean, system: Float): Configuration {
        val config = Configuration()
        config.setLocale(locale)
        if (night) {
            config.uiMode = Configuration.UI_MODE_NIGHT_YES
        }
        if (Build.VERSION.SDK_INT < 26 && system > 0f) {
            config.fontScale = system
        }
        return config
    }

    /** Doar în APK-ul de depanare: testul de pe emulator compară resursele cu configurația sistemului. */
    @JvmStatic fun probe(context: Context, system: Configuration) {
        try {
            if ((context.getApplicationInfo().flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0) {
                return
            }
            val shown: Configuration = context.getResources().getConfiguration()
            Log.i(TAG, "resurse font=" + shown.fontScale + " lățime=" + shown.screenWidthDp + " dpi=" + shown.densityDpi +
                " | sistem font=" + system.fontScale + " lățime=" + system.screenWidthDp + " dpi=" + system.densityDpi)
        } catch (ignored: RuntimeException) {
        }
    }

    const val TAG: String = "HalovynConfig"
}
