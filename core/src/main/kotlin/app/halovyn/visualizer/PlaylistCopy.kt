package app.halovyn.visualizer

/**
 * Hotărârea pentru duplicarea unui playlist salvat (o copie cu alt nume), fără Android, ca să poată fi
 * testată pe JVM. Numele copiei trece aceleași reguli ca la salvare (FormCheck.LIST), originalul trebuie
 * să existe, copia nu poate scrie peste alt playlist (nici peste original) și nu se trece de limita de
 * MAX playlisturi, aceeași ca la salvare. Codurile comune au aceleași valori ca în PlaylistRename.
 */
object PlaylistCopy {
    const val OK = PlaylistRename.OK
    const val TAKEN = PlaylistRename.TAKEN
    const val MISSING = PlaylistRename.MISSING
    const val BAD = PlaylistRename.BAD
    const val FULL = 5
    const val MAX = 12
    // „Rock 2” → baza „Rock”, ca duplicarea copiei să propună „Rock 3”, nu „Rock 2 2”.
    private val NUMBERED = Regex("^(.*\\S) (\\d{1,2})$")

    @JvmStatic fun decide(existing: Collection<String>, from: String?, raw: String?): Int {
        var to: String? = FormCheck.list(raw)
        if (to == null || to.isEmpty()) {
            return BAD
        }
        if (from == null || !existing.contains(from)) {
            return MISSING
        }
        if (existing.contains(to)) {
            return TAKEN
        }
        if (existing.size >= MAX) {
            return FULL
        }
        return OK
    }

    /**
     * Numele propus în câmp: „<nume> 2”, „<nume> 3”… primul liber și valid, tăiat la FormCheck.LIST
     * caractere. Dacă nu se găsește unul (nume vechi cu semne care nu mai sunt permise), întoarce numele
     * originalului, iar dialogul arată ce trebuie schimbat.
     */
    @JvmStatic fun suggest(existing: Collection<String>, from: String): String {
        var base: String = from.trim()
        var match: MatchResult? = NUMBERED.find(base)
        if (match != null) {
            base = match.groupValues[1]
        }
        for (n in 2..99) {
            var tail: String = " " + n
            var head: String = if (base.length + tail.length > FormCheck.LIST) base.substring(0, Math.max(0, FormCheck.LIST - tail.length)).trimEnd() else base
            var candidate: String = head + tail
            if (head.isNotEmpty() && FormCheck.list(candidate) == candidate && !existing.contains(candidate)) {
                return candidate
            }
        }
        return from
    }
}
