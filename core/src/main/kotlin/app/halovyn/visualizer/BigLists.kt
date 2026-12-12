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

    /**
     * Adresele de piese (orice text cu „://”) găsite în JSON-ul unei liste, chiar dacă fișierul e stricat
     * (tăiat la o oprire bruscă, card de memorie deteriorat). Le folosește eliberarea permisiunilor vechi
     * (makeRoomForGrants): înainte, o listă care nu se putea citi oprea eliberarea de tot, iar pe Android
     * 7.0–10 (limita de 128) sistemul ștergea singur permisiunile cele mai vechi, chiar ale pieselor din
     * listă. Se citesc doar textele dintre ghilimele încheiate; ultimul text, tăiat, se lasă deoparte.
     * Fără expresii regulate (pe fișiere de câțiva MB ar putea umple stiva firului).
     */
    @JvmStatic fun salvage(raw: String?, into: MutableCollection<String>) {
        if (raw == null) {
            return
        }
        val size: Int = raw.length
        val text = StringBuilder()
        var i = 0
        while (i < size) {
            if (raw[i] != '"') {
                i++
                continue
            }
            text.setLength(0)
            var j: Int = i + 1
            var closed = false
            while (j < size) {
                val c: Char = raw[j]
                if (c == '"') {
                    closed = true
                    break
                }
                if (c == '\\' && j + 1 < size) {
                    val e: Char = raw[j + 1]
                    if (e == 'u' && j + 5 < size) {
                        val code: Int = hex(raw, j + 2)
                        if (code >= 0) {
                            text.append(code.toChar())
                            j += 6
                            continue
                        }
                    }
                    text.append(when (e) {
                        'n' -> '\n'
                        't' -> '\t'
                        'r' -> '\r'
                        'b' -> '\b'
                        'f' -> '\u000C'
                        else -> e
                    })
                    j += 2
                    continue
                }
                text.append(c)
                j++
            }
            if (!closed) {
                return
            }
            if (text.indexOf("://") > 0) {
                into.add(text.toString())
            }
            i = j + 1
        }
    }

    private fun hex(raw: String, from: Int): Int {
        var value = 0
        for (k in from until from + 4) {
            val digit: Int = Character.digit(raw[k], 16)
            if (digit < 0) {
                return -1
            }
            value = value * 16 + digit
        }
        return value
    }

    /** Citirea pe firul saveWork: fișierul (dacă există) are întâietate față de setările vechi. */
    @JvmStatic fun <T> pick(fromFile: T?, fromPrefs: () -> T?): T? {
        return fromFile ?: fromPrefs()
    }
}
