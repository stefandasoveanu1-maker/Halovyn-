package app.halovyn.visualizer

/**
 * Cât așteaptă firul de redare (AAC/M4A, DSD), la sfârșitul natural al piesei, ca sunetul deja scris
 * în AudioTrack să se audă până la capăt.
 *
 * Înainte, imediat după ultima scriere, pista era golită (flush) și eliberată. Ultimele 0,2–0,5 s
 * ale fiecărei piese (cât ține bufferul pistei) se pierdeau: finalurile tăiate brusc, iar la albumele
 * fără pauză între piese (live, mixuri) se auzea o săritură. Așteptarea e limitată, ca un telefon
 * care raportează un buffer uriaș sau o pistă blocată să nu întârzie piesa următoare.
 */
object TailWait {
    /** Rezervă pentru drumul prin mixerul sistemului și placa de sunet după buffer. */
    const val MARGIN_MS = 60
    /** Cel mai lung timp de așteptare, oricât de mare ar fi bufferul raportat. */
    const val MAX_MS = 1500
    /** Folosit când pista nu-și spune mărimea și nici nu o știm din calcul. */
    const val FALLBACK_MS = 300
    /** Pasul cu care firul verifică oprirea, pauza sau o piesă nouă cât așteaptă. */
    const val STEP_MS = 20L

    /**
     * Milisecundele de așteptat pentru [bufferFrames] cadre la [rate] Hz.
     * [knownFrames] e mărimea calculată de aplicație, folosită dacă sistemul nu răspunde (≤ 0).
     */
    @JvmStatic fun ms(bufferFrames: Int, knownFrames: Int, rate: Int): Int {
        if (rate <= 0) {
            return FALLBACK_MS
        }
        val frames = if (bufferFrames > 0) bufferFrames else knownFrames
        if (frames <= 0) {
            return FALLBACK_MS
        }
        val wait = frames.toLong() * 1000L / rate.toLong() + MARGIN_MS
        return Math.min(MAX_MS.toLong(), wait).toInt()
    }

    /** Cadrele dintr-un buffer de [bytes] octeți PCM pe 16 biți cu [channels] canale. */
    @JvmStatic fun frames(bytes: Int, channels: Int): Int {
        if (bytes <= 0) {
            return 0
        }
        return bytes / (Math.max(1, channels) * 2)
    }
}
