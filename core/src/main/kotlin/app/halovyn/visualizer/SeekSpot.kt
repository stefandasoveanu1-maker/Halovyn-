package app.halovyn.visualizer

/**
 * Poziția cerută la un salt în piesă (bara de derulare, ±10 s, butoanele căștilor), limitată la
 * piesă. Motoarele AAC/M4A și DSD o arată imediat, chiar dacă piesa e în pauză: înainte poziția
 * rămânea veche până la „Redă”, iar câteva apăsări pe +10 s în pauză săreau doar o dată.
 */
object SeekSpot {
    @JvmStatic fun at(ms: Int, duration: Int): Int {
        var spot = Math.max(0, ms)
        if (duration > 0 && spot > duration) {
            spot = duration
        }
        return spot
    }
}
