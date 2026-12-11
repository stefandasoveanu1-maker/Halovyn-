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

/**
 * Locul pe bara de derulare (0–1000) pentru poziția din piesă. Calculul se face în Long: în Int,
 * pos * 1000 depășea limita după ~35 min 47 s, iar la albumele DSD/FLAC într-un singur fișier,
 * mixuri și cărți audio bara sărea la început și TalkBack anunța procentul greșit.
 */
object SeekBarPos {
    @JvmStatic fun of(pos: Int, duration: Int): Int {
        if (duration <= 0) {
            return 0
        }
        val bar = pos.toLong() * 1000L / duration.toLong()
        return Math.max(0L, Math.min(1000L, bar)).toInt()
    }
}

/**
 * Cât degetul trage bara de derulare, căutarea în piesă se trimite cel mult o dată la [GAP_MS].
 * Înainte, fiecare pixel tras cerea o căutare nouă (zeci pe secundă): decodorul se golea mereu,
 * sunetul sacada pe telefoanele lente pe 32 de biți, iar la piesele din Google Drive fiecare
 * căutare deschidea o cerere nouă prin rețea. Tastele, TalkBack și atingerea scurtă trimit imediat;
 * locul final se trimite la ridicarea degetului.
 */
object SeekDrag {
    const val GAP_MS = 250L

    @JvmStatic fun sendNow(dragging: Boolean, now: Long, lastSent: Long): Boolean {
        if (!dragging || lastSent < 0L) {
            return true
        }
        // Ceasul s-a dat înapoi (nu ar trebui la uptimeMillis, dar nu rămânem blocați).
        return now < lastSent || now - lastSent >= GAP_MS
    }
}
