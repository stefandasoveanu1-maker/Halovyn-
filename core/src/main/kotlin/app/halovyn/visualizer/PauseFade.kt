package app.halovyn.visualizer

/**
 * Stingerea lină la pauză și aprinderea lină la reluare, cerute de om (butonul Redare/Pauză din
 * aplicație, notificare, widget, placa rapidă, căști, ecranul de blocare). Durata se ține în
 * milisecunde în setarea [KEY]; 0 (implicit) înseamnă pauză pe loc, ca înainte. O valoare
 * necunoscută (setare stricată sau venită dintr-o versiune viitoare, prin backup) se citește ca 0.
 *
 * Nivelul merge liniar în timp între 0 și 1, iar câștigul urmează un sfert de sinusoidă, ca sunetul
 * să scadă și să crească uniform pentru ureche (fără „gaura” de la final a unei scăderi liniare).
 * O stingere întreruptă (a doua apăsare) se întoarce din nivelul la care a ajuns, fără salt.
 */
object PauseFade {
    const val KEY: String = "pauseFade"
    const val OFF: Int = 0

    /** Duratele care se pot alege, în milisecunde. */
    @JvmField val CHOICES: IntArray = intArrayOf(OFF, 1000, 2000)

    /** Pasul de actualizare a volumului: destul de des ca să nu se audă trepte, destul de rar pentru telefoanele lente. */
    const val STEP_MS: Long = 30L

    @JvmStatic fun valid(ms: Int): Int {
        for (c in CHOICES) {
            if (c == ms) {
                return ms
            }
        }
        return OFF
    }

    /** Nivelul după [elapsedMs] de la pornirea din [from], tăiat la [0, 1]; [rising] = aprindere. */
    @JvmStatic fun level(from: Float, elapsedMs: Long, totalMs: Int, rising: Boolean): Float {
        val start: Float = if (from.isNaN()) (if (rising) 0f else 1f) else Math.max(0f, Math.min(1f, from))
        if (totalMs <= 0) {
            return if (rising) 1f else 0f
        }
        val step: Float = Math.max(0L, elapsedMs).toFloat() / totalMs.toFloat()
        val next: Float = if (rising) start + step else start - step
        return Math.max(0f, Math.min(1f, next))
    }

    /** Câștigul pentru un nivel: 0 → 0, 1 → 1, crescător, pe un sfert de sinusoidă. */
    @JvmStatic fun gain(level: Float): Float {
        if (level.isNaN() || level <= 0f) {
            return 0f
        }
        if (level >= 1f) {
            return 1f
        }
        return Math.sin(level.toDouble() * Math.PI / 2.0).toFloat()
    }

    /** Nivelul din care pornește o întoarcere, pentru câștigul auzit acum (inversul lui [gain]). */
    @JvmStatic fun levelOf(gain: Float): Float {
        if (gain.isNaN() || gain <= 0f) {
            return 0f
        }
        if (gain >= 1f) {
            return 1f
        }
        return (Math.asin(gain.toDouble()) * 2.0 / Math.PI).toFloat()
    }

    /**
     * Stingerea încape înaintea sfârșitului piesei (cu o rezervă de 500 ms, la viteza de redare dată)?
     * Altfel piesa s-ar termina în timpul stingerii și ar porni următoarea, deși omul a cerut pauză:
     * atunci pauza se face pe loc. O durată necunoscută (0, flux fără durată) nu oprește stingerea.
     */
    @JvmStatic fun fits(durationMs: Int, positionMs: Int, fadeMs: Int, speed: Float): Boolean {
        if (durationMs <= 0) {
            return true
        }
        val pace: Float = if (speed.isNaN() || speed <= 0f) 1f else speed
        val left: Long = durationMs.toLong() - Math.max(0, positionMs).toLong()
        return left.toDouble() > (Math.max(0, fadeMs).toDouble() + 500.0) * pace.toDouble()
    }

    @JvmStatic fun done(level: Float, rising: Boolean): Boolean {
        return if (rising) level >= 1f else level <= 0f
    }
}
