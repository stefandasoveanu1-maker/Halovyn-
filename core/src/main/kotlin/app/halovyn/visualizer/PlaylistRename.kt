package app.halovyn.visualizer

/**
 * Hotărârea pentru redenumirea unui playlist salvat, fără Android, ca să poată fi testată pe JVM.
 * Numele nou trece aceleași reguli ca la salvare (FormCheck.LIST); numele vechi trebuie să existe, iar
 * numele nou nu poate fi al altui playlist, ca redenumirea să nu scrie peste el și să-l piardă.
 * Aceeași literă mare/mică diferită („rock” → „Rock”) e o redenumire a aceluiași playlist, nu o ciocnire.
 */
object PlaylistRename {
    const val OK = 0
    const val SAME = 1
    const val TAKEN = 2
    const val MISSING = 3
    const val BAD = 4

    @JvmStatic fun decide(existing: Collection<String>, from: String?, raw: String?): Int {
        var to: String? = FormCheck.list(raw)
        if (to == null || to.isEmpty()) {
            return BAD
        }
        if (from == null || !existing.contains(from)) {
            return MISSING
        }
        if (to == from) {
            return SAME
        }
        if (existing.contains(to)) {
            return TAKEN
        }
        return OK
    }
}
