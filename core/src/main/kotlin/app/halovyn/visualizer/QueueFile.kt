package app.halovyn.visualizer

/**
 * Ce facem cu queue.json la pornire. Un fișier care există, dar nu poate fi citit acum (memorie
 * puțină, eroare de citire, mărime peste limită) NU e totuna cu „nu e nicio listă”: dacă l-am trata
 * așa, lista goală din memorie s-ar scrie peste el și lista de redare s-ar pierde.
 */
object QueueFile {
    // Peste această mărime nici nu citim, nici nu scriem lista (citirea ar cere zeci de MB de memorie
    // pe telefoanele cu 1-2 GB RAM). Ce scriem trebuie să poată fi mereu citit înapoi.
    const val MAX_BYTES: Long = 8000000L

    const val MISSING: Int = 0
    const val READ: Int = 1
    // Fișierul există, dar acum nu se poate citi: nu scriem peste el, mai încercăm mai târziu.
    const val KEEP: Int = 2
    // Fișier peste limită (scris de versiunile vechi, fără limită): nu se va putea citi niciodată,
    // deci îl punem deoparte (queue.json.bad) ca lista nouă să se poată salva din nou.
    const val TOO_BIG: Int = 3
    // Câte citiri eșuate (memorie puțină, eroare de citire) reîncercăm într-un proces.
    const val MAX_RETRIES: Int = 3

    /** Ce facem după mărimea fișierului, înainte de citire ([exists] = există ca fișier). */
    @JvmStatic fun before(exists: Boolean, length: Long): Int {
        if (!exists || length <= 0L) {
            return MISSING
        }
        if (length > MAX_BYTES) {
            return TOO_BIG
        }
        return READ
    }

    /** Se poate scrie o listă de [bytes] octeți, ca la pornirea următoare să poată fi citită? */
    @JvmStatic fun fits(bytes: Int): Boolean {
        return bytes > 0 && bytes.toLong() <= MAX_BYTES
    }
}
