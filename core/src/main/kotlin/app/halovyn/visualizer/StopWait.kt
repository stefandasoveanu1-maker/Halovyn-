package app.halovyn.visualizer

import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock

/**
 * Dreptul de a folosi decodorul, AudioTrack-ul și bufferele comune ale unui player (AAC, DSD).
 *
 * Un singur fir îl ține odată, de la începutul decodării până după eliberarea resurselor. Înainte,
 * firul piesei noi aștepta doar firul de imediat dinainte. La atingeri rapide pe „Următoarea” cu
 * fișiere pe Google Drive, card SD sau stick USB, un fir mai vechi, încă blocat în deschiderea
 * fișierului, se trezea și folosea sau elibera decodorul firului nou. Urmarea era o cădere nativă,
 * o piesă bună sărită sau un decodor hardware pierdut, pe toate versiunile de Android.
 */
class DecodeTurn {
    private val lock = ReentrantLock()

    /**
     * Rulează pe firul de redare, nu pe cel principal. true: firul a primit dreptul și trebuie să-l
     * dea înapoi cu [leave] după ce eliberează resursele. false: redarea a fost oprită între timp
     * sau firul care decodează nu s-a oprit în [limitMs].
     */
    fun claim(stop: AtomicBoolean, limitMs: Long = StopWait.LIMIT_MS): Boolean {
        var waited = 0L
        while (!stop.get()) {
            try {
                if (lock.tryLock(StopWait.STEP_MS, TimeUnit.MILLISECONDS)) {
                    if (stop.get()) {
                        lock.unlock()
                        return false
                    }
                    return true
                }
            } catch (ignored: InterruptedException) {
                return false
            }
            waited += StopWait.STEP_MS
            if (waited >= limitMs) {
                return false
            }
        }
        return false
    }

    fun leave() {
        if (lock.isHeldByCurrentThread) {
            lock.unlock()
        }
    }

    /**
     * Folosit de stop() pe firul principal, fără nicio așteptare: rulează [work] doar dacă niciun fir
     * nu folosește acum resursele. Altfel firul care le ține le eliberează singur când iese.
     */
    fun ifIdle(work: Runnable): Boolean {
        if (!lock.tryLock()) {
            return false
        }
        try {
            work.run()
        } finally {
            lock.unlock()
        }
        return true
    }
}

object StopWait {
    const val LIMIT_MS: Long = 3000L
    const val STEP_MS: Long = 50L
}
