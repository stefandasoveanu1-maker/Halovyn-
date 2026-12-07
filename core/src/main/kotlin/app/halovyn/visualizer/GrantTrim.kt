package app.halovyn.visualizer

/**
 * Permisiunile persistente pentru fișierele alese din selector (takePersistableUriPermission) sunt
 * limitate de sistem: 128 pe Android 7.0–10 și 512 pe Android 11+. Peste limită, Android le șterge
 * singur pe cele mai vechi, chiar dacă piesele sunt încă în listă. După o repornire, piesele acelea
 * nu se mai pot deschide. Aici alegem ce permisiuni vechi, nefolosite nicăieri (listă, favorite,
 * playlisturi, lista păstrată), se pot elibera înainte să luăm permisiuni noi.
 */
object GrantTrim {
    const val CAP_OLD: Int = 128
    const val CAP_NEW: Int = 512

    /** Eliberăm puțin în plus, ca să nu interogăm sistemul la fiecare fișier adăugat. */
    const val SPARE: Int = 16

    @JvmStatic fun cap(sdk: Int): Int {
        return if (sdk >= 30) CAP_NEW else CAP_OLD
    }

    /**
     * @param held adresele care au acum permisiune persistentă
     * @param ages momentul acordării fiecăreia (același ordin ca [held])
     * @param keep adresele folosite de aplicație, care nu se eliberează niciodată
     * @param incoming câte permisiuni noi urmează să luăm
     * @return adresele de eliberat, cele mai vechi întâi; goală dacă e loc destul
     */
    @JvmStatic fun release(held: List<String>, ages: List<Long>, keep: Set<String>, incoming: Int, cap: Int): List<String> {
        if (cap <= 0 || held.isEmpty()) {
            return emptyList()
        }
        val over: Int = held.size + Math.max(0, incoming) - (cap - SPARE)
        if (over <= 0) {
            return emptyList()
        }
        val free = ArrayList<Int>()
        for (i in held.indices) {
            if (!keep.contains(held[i])) {
                free.add(i)
            }
        }
        free.sortWith(Comparator { a, b -> java.lang.Long.compare(ages.getOrElse(a) { 0L }, ages.getOrElse(b) { 0L }) })
        val count: Int = Math.min(free.size, over + SPARE)
        val out = ArrayList<String>(count)
        for (k in 0 until count) {
            out.add(held[free[k]])
        }
        return out
    }
}
