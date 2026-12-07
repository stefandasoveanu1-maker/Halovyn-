package app.halovyn.visualizer

/**
 * Reguli pentru deschiderea sursei unei piese, fără Android, ca să poată fi testate.
 *
 * Unele furnizoare de fișiere (arhive, unele aplicații de cloud și managere de fișiere de la
 * producători) dau piesa ca o bucată dintr-un fișier mai mare (AssetFileDescriptor cu început
 * diferit de 0). openFileDescriptor refuză atunci sursa, iar înainte playerul încerca din nou
 * pe firul principal, unde Google Drive, cardul SD sau un stick USB pot ține ecranul pe loc
 * secunde întregi („Aplicația nu răspunde”).
 */
object SourceSpan {
    /** Lungimea folosită de MediaPlayer când nu știe cât ține sursa (aceeași ca în Android). */
    const val WHOLE: Long = 0x7ffffffffffffffL

    /**
     * Cât din sursă dăm playerului: lungimea cunoscută sau „până la capăt”.
     * Valorile negative (UNKNOWN_LENGTH = -1) și 0 înseamnă necunoscut.
     */
    @JvmStatic fun length(declared: Long): Long {
        return if (declared > 0L) declared else WHOLE
    }

    /** Începutul sursei în fișier; valorile negative ale unor ROM-uri devin 0. */
    @JvmStatic fun offset(start: Long): Long {
        return if (start > 0L) start else 0L
    }

    /**
     * Dacă firul principal mai are voie să deschidă singur adresa piesei, atunci când deschiderea
     * din fundal nu a reușit. Pentru content:// (MediaStore, Google Drive, card SD, USB) nu:
     * acolo deschiderea poate dura oricât, iar dacă nu a mers în fundal nu merge nici acum.
     * Fișierele DSD rămân ca înainte, fiindcă motorul lor își deschide singur sursa.
     */
    @JvmStatic fun mainMayOpen(scheme: String?, dsd: Boolean): Boolean {
        if (dsd) {
            return true
        }
        return scheme == null || !scheme.equals("content", ignoreCase = true)
    }
}
