package app.halovyn.visualizer

/**
 * Setările care trec pe un telefon nou (restaurare Google, Smart Switch, Mi Mover, Clone Phone).
 *
 * halovyn.xml rămâne scos din backup, fiindcă ține și lucruri valabile doar pe telefonul acesta
 * (poziția și marcajele pieselor după adresă, ghidul de început, răspunsurile la permisiuni), iar
 * lipsa lui e semnul după care RestoreMark recunoaște o restaurare. Setările care țin de om (tema,
 * culorile, limba, egalizatorul, mișcarea, opțiunile) au o copie în [FILE], inclusă în backup.
 * Pe telefonul nou, la prima pornire, cele care lipsesc din halovyn.xml se readuc din copie.
 */
object PrefCarry {
    /** Fișierul de setări (shared_prefs/halovyn_setari.xml) care intră în backup. */
    const val FILE: String = "halovyn_setari"

    /** Cel mai lung text care se copiază; listele vechi (zeci de KB) nu au ce căuta în backup. */
    const val MAX_TEXT: Int = 256

    /**
     * Ora (ms) la care PrefCopy a readus setări din copie. Se scrie în halovyn.xml odată cu ele, ca
     * fereastra deja deschisă să știe că a afișat valorile implicite și să se refacă o singură dată.
     */
    const val RESTORED: String = "prefsRestored"

    // Legate de telefonul acesta: ghidul și răspunsurile la permisiuni se cer din nou, limba văzută
    // în Setările sistemului se citește din nou, iar lista veche, favoritele și contoarele țin de piese.
    // „Oprește după piesa asta” (haltOnce) e o comandă de moment, iar filtrul „doar favorite” (favOnly)
    // ar arăta pe telefonul nou o listă goală, fiindcă favoritele nu se mută. Istoricul căutărilor
    // din Coadă (searchHistory) rămâne doar pe telefonul acesta și nu pleacă în backup.
    private val SKIP: Set<String> = hashSetOf(
        "wizardDone", "wizardStep", "langSystem", "askedNotes", "captureNo",
        "queue", "names", "index", "favs", "heard", "plays", "exitSeen",
        "haltOnce", "favOnly", "searchHistory", RESTORED,
    )

    // Chei după adresa piesei (content://, file://), valabile doar pe telefonul acesta, și răspunsurile
    // date la permisiuni (PermitGate.key: „denied_” + permisiunea), care se cer din nou pe telefonul nou.
    private val SKIP_PREFIX: Array<String> = arrayOf("pos:", "mark:", "loopA:", "loopB:", "denied_")

    /** Cheia poate avea copie? (null = toate setările s-au șters, deci copia trebuie refăcută.) */
    @JvmStatic fun watch(key: String?): Boolean {
        if (key == null) {
            return true
        }
        if (key.isEmpty() || SKIP.contains(key)) {
            return false
        }
        for (prefix in SKIP_PREFIX) {
            if (key.startsWith(prefix)) {
                return false
            }
        }
        return true
    }

    /** Perechea cheie–valoare intră în copie? Doar valori simple, fără adrese de fișiere și fără liste. */
    @JvmStatic fun carry(key: String?, value: Any?): Boolean {
        if (key == null || !watch(key)) {
            return false
        }
        if (value is Boolean || value is Int || value is Long || value is Float) {
            return true
        }
        if (value is String) {
            return value.length <= MAX_TEXT && !looksLikePlace(value)
        }
        return false
    }

    private fun looksLikePlace(text: String): Boolean {
        return text.contains("://") || text.startsWith("/") || text.startsWith("content:") || text.startsWith("file:")
    }

    /** Ce trebuie scris în copie ca să fie la fel cu setările de acum: chei noi sau schimbate și chei de șters. */
    class Plan(val put: Map<String, Any>, val drop: List<String>) {
        fun isEmpty(): Boolean = put.isEmpty() && drop.isEmpty()
    }

    @JvmStatic fun mirror(source: Map<String, *>, copy: Map<String, *>): Plan {
        val put: LinkedHashMap<String, Any> = LinkedHashMap()
        for ((key, value) in source) {
            if (value != null && carry(key, value) && value != copy[key]) {
                put[key] = value
            }
        }
        val drop: ArrayList<String> = ArrayList()
        for (key in copy.keys) {
            val value: Any? = source[key]
            if (value == null || !carry(key, value)) {
                drop.add(key)
            }
        }
        return Plan(put, drop)
    }

    /**
     * Setările de readus pe telefonul nou: doar cele din copie care lipsesc acum. Ce a ales omul
     * între timp (de ex. limba din ghidul de început) rămâne neatins.
     */
    @JvmStatic fun bringBack(copy: Map<String, *>, current: Map<String, *>): Map<String, Any> {
        val out: LinkedHashMap<String, Any> = LinkedHashMap()
        for ((key, value) in copy) {
            if (value != null && carry(key, value) && !current.containsKey(key)) {
                out[key] = value
            }
        }
        return out
    }
}
