package app.halovyn.visualizer

import java.util.concurrent.atomic.AtomicBoolean

// Așteaptă (pe firul de redare, nu pe cel principal) ca firul piesei anterioare să se termine
// înainte ca firul nou să folosească decodorul, AudioTrack-ul și bufferele comune.
object StopWait {
    const val LIMIT_MS: Long = 3000L
    private const val STEP_MS: Long = 50L

    // Folosit de stop() pe firul principal, fără nicio așteptare: true doar când nu mai există un fir
    // de redare viu, deci resursele pot fi eliberate pe loc. Un fir încă viu le eliberează singur când
    // iese, iar firul piesei următoare îl așteaptă în fundal prin after(). Înainte stop() aștepta firul
    // cu join() până la 400-500 ms, ceea ce oprea interfața la Pauză sau la schimbarea piesei.
    @JvmStatic fun releaseNow(running: Thread?): Boolean {
        return running == null || !running.isAlive()
    }

    // true: firul vechi s-a oprit și resursele pot fi folosite.
    // false: redarea nouă a fost și ea oprită între timp sau firul vechi nu s-a oprit la timp.
    @JvmStatic fun after(previous: Thread?, stop: AtomicBoolean): Boolean {
        return after(previous, stop, LIMIT_MS)
    }

    @JvmStatic fun after(previous: Thread?, stop: AtomicBoolean, limitMs: Long): Boolean {
        if (previous == null || previous === Thread.currentThread()) {
            return !stop.get()
        }
        var waited: Long = 0L
        while (previous.isAlive()) {
            if (stop.get() || waited >= limitMs) {
                return false
            }
            try {
                previous.join(STEP_MS)
            } catch (ignored: InterruptedException) {
                return false
            }
            waited += STEP_MS
        }
        return !stop.get()
    }
}
