package app.halovyn.visualizer

import android.os.Handler
import android.os.Looper
import android.os.Message

/**
 * Handler pe firul principal care nu lasă o excepție dintr-o sarcină postată să închidă aplicația.
 *
 * Folosit de serviciul de redare, de trecerea lină între piese și de interfață: o eroare apărută
 * pe un singur telefon (decodor hardware ciudat, player eliberat între timp, listă schimbată între
 * atingere și execuție) se notează în jurnal, iar muzica și ecranul merg mai departe, pe toate
 * versiunile de Android și la toți producătorii.
 */
class SafeHandler(private val tag: String) : Handler(Looper.getMainLooper()) {
    override fun dispatchMessage(msg: Message) {
        SafeRun.run(Runnable { super.dispatchMessage(msg) }, { error ->
            android.util.Log.w("Halovyn", "Sarcină oprită în " + tag, error)
        })
    }
}
