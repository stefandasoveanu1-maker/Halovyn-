package app.halovyn.visualizer

/**
 * Datele aduse de pe alt telefon prin restaurarea din backup (Google Play, mutarea pe telefon nou,
 * Smart Switch etc.). Setările (halovyn.xml) nu intră niciodată în backup, dar versiunile până la
 * codul 89 salvau și lista de redare, rapoartele de cădere/blocare și jurnalul de erori.
 * Pe telefonul nou acestea nu au sens: raportul altui telefon apărea la prima deschidere,
 * iar adresele MediaStore ale vechiului telefon arată aici spre alte piese (sau spre nimic).
 */
object RestoreGuard {
    class Plan(val keep: IntArray, val index: Int)

    private const val PHONE = "Telefon: "

    /**
     * Raportul a fost scris pe acest telefon? Rândul „Telefon: PRODUCĂTOR MODEL, …” (cădere)
     * sau „Telefon: PRODUCĂTOR MODEL (cod), …” (blocare) trebuie să se potrivească.
     * Fără rândul „Telefon:” nu putem ști, deci păstrăm raportul.
     */
    @JvmStatic fun sameDevice(report: String?, maker: String?, model: String?): Boolean {
        if (report == null || report.isEmpty()) {
            return true
        }
        var line: String? = null
        for (row in report.split('\n')) {
            if (row.startsWith(PHONE)) {
                line = row.substring(PHONE.length)
                break
            }
        }
        val found: String = line ?: return true
        val self: String = (maker ?: "") + " " + (model ?: "")
        if (!found.startsWith(self)) {
            return false
        }
        if (found.length == self.length) {
            return true
        }
        val next: Char = found[self.length]
        return next == ',' || next == ' '
    }

    /**
     * Lista salvată a venit din backup când: există lista, setările lipsesc (nu se salvează niciodată
     * în backup) și lipsește marcajul local (ținut în noBackupFilesDir, deci nici el nu se copiază).
     * O actualizare obișnuită are setările pe disc, deci lista ei rămâne neatinsă.
     */
    @JvmStatic fun fromBackup(marked: Boolean, queueSaved: Boolean, prefsSaved: Boolean): Boolean {
        return !marked && queueSaved && !prefsSaved
    }

    /**
     * Din lista adusă din backup păstrăm doar piesele care chiar există pe acest telefon
     * (fișiere locale cu aceeași cale, ex. după mutarea completă a datelor). Piesa aleasă rămâne
     * aceeași dacă a fost păstrată; altfel trecem la prima piesă păstrată sau la niciuna.
     */
    @JvmStatic fun keepLocal(keys: List<String>, index: Int, usable: (String) -> Boolean): Plan {
        val keep: ArrayList<Int> = ArrayList()
        var moved: Int = -1
        for (i in 0 until keys.size) {
            var ok: Boolean = false
            try {
                ok = usable(keys[i])
            } catch (ignored: RuntimeException) {
            }
            if (!ok) {
                continue
            }
            if (i == index) {
                moved = keep.size
            }
            keep.add(i)
        }
        if (moved < 0 && !keep.isEmpty()) {
            moved = 0
        }
        val out = IntArray(keep.size)
        for (i in 0 until keep.size) {
            out[i] = keep[i]
        }
        return Plan(out, moved)
    }
}
