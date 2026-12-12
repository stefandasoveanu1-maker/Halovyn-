package app.halovyn.visualizer

/**
 * Lista păstrată („Păstrează lista”, fără limită de piese) și playlisturile (până la 12 × 2000 de piese)
 * stau în fișiere JSON proprii, în files/lists/, nu în halovyn_lists.xml.
 *
 * Un fișier de setări se rescrie întreg la fiecare apply() (și la o simplă apăsare pe „Favorit”), iar
 * Android așteaptă aceste scrieri pe firul principal la onStop și la fiecare comandă către serviciu
 * (QueuedWork.waitToFinish). Cu câțiva MB de adrese, pe memoria eMMC lentă a telefoanelor pe 32 de biți,
 * cu 1–2 GB RAM și Android Go, ieșirea din aplicație și butoanele din notificare puteau sta pe loc sute de
 * milisecunde, iar SharedPreferences ținea tot fișierul în memorie. Fișierele proprii se scriu doar pe
 * firul saveWork (.tmp, fsync, redenumire, ca queue.json) și se citesc doar când e nevoie.
 */
object BigLists {
    /** Dosarul din files/ (exclus din backup, ca halovyn_lists.xml). */
    const val DIR = "lists"
    const val PLAYLISTS = "playlists.json"
    const val KEPT = "kept.json"

    /** Cheia playlisturilor în setări (versiunile vechi). */
    const val LISTS_KEY = "lists"
    /** Cheile listei păstrate în setări (versiunile vechi); se mută împreună, într-un singur fișier. */
    @JvmField val KEPT_KEYS: Array<String> = arrayOf("kept", "keptNames")

    const val NONE = 0
    const val COPY = 1
    const val DROP = 2

    /**
     * Ce face migrarea pentru o listă: nimic dacă nu mai e în setări; o copiază în fișier dacă fișierul
     * lipsește; o scoate din setări dacă fișierul există deja (copiat la o pornire anterioară sau scris
     * între timp, deci mai nou). Din setări se șterge doar după ce fișierul e pe disc (scris cu fsync și
     * redenumit), deci o migrare întreruptă sau o memorie plină nu pierd lista.
     */
    @JvmStatic fun step(fileOnDisk: Boolean, inPrefs: Boolean): Int {
        if (!inPrefs) {
            return NONE
        }
        return if (fileOnDisk) DROP else COPY
    }

    /** Sufixul fișierului stricat pus deoparte (playlists.json.bad), ca queue.json.bad. */
    const val BAD = ".bad"

    /**
     * JSON-ul playlisturilor nu se poate citi. Dacă vine din fișier, acesta se pune deoparte înainte de
     * orice scriere, ca o salvare să nu-l înlocuiască tăcut doar cu playlistul nou. Dacă vine din setările
     * vechi, acolo rămâne neatins până la migrare, deci se pornește de la o listă goală.
     */
    @JvmStatic fun setAside(fromFile: Boolean): Boolean {
        return fromFile
    }

    /** Citirea pe firul saveWork: fișierul (dacă există) are întâietate față de setările vechi. */
    @JvmStatic fun <T> pick(fromFile: T?, fromPrefs: () -> T?): T? {
        return fromFile ?: fromPrefs()
    }
}
