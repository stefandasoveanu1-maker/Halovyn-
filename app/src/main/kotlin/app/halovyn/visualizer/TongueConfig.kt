package app.halovyn.visualizer

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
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
        val config = Configuration()
        config.setLocale(locale)
        if (night) {
            config.uiMode = Configuration.UI_MODE_NIGHT_YES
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
