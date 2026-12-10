package app.halovyn.visualizer

/**
 * Pozițiile salvate („pos:<adresa piesei>”), semnele („mark:”) și buclele A-B („loopA:”, „loopB:”)
 * stau în setările principale, citite la fiecare pornire. Cele ale pieselor sărite sau scoase din listă
 * rămâneau pentru totdeauna, iar fișierul creștea luni la rând (pornire mai lentă, rescrieri mari la
 * fiecare 8 s pe telefoanele lente). Peste [MAX] chei de același fel, le ștergem pe cele ale pieselor
 * care nu mai sunt în lista de redare.
 */
object PlaceTrim {
    const val MAX: Int = 300
    const val PREFIX: String = "pos:"

    /** Felurile de chei legate de o piesă; fiecare fel are limita lui. */
    @JvmField val PREFIXES: List<String> = listOf(PREFIX, "mark:", "loopA:", "loopB:")

    private fun prefixOf(key: String): String? {
        for (prefix in PREFIXES) {
            if (key.startsWith(prefix)) {
                return prefix
            }
        }
        return null
    }

    /**
     * Cheile de șters dintre [keys] (toate cheile setărilor), păstrând cheile pieselor din [live].
     * Un fel de chei se curăță doar când are peste [max] intrări.
     */
    @JvmStatic fun drop(keys: Collection<String>, live: Set<String>, max: Int = MAX): List<String> {
        var groups: HashMap<String, ArrayList<String>> = HashMap()
        for (key in keys) {
            var prefix: String = prefixOf(key) ?: continue
            groups.getOrPut(prefix, { ArrayList() }).add(key)
        }
        var out: ArrayList<String> = ArrayList()
        for (prefix in PREFIXES) {
            var group: ArrayList<String> = groups.get(prefix) ?: continue
            if (group.size <= max) {
                continue
            }
            for (key in group) {
                if (!live.contains(key.substring(prefix.length))) {
                    out.add(key)
                }
            }
        }
        return out
    }

    /** Curățarea cerută de utilizator: toate cheile pieselor care nu sunt în [live], fără limită. */
    @JvmStatic fun stale(keys: Collection<String>, live: Set<String>): List<String> {
        var out: ArrayList<String> = ArrayList()
        for (key in keys) {
            var prefix: String = prefixOf(key) ?: continue
            if (!live.contains(key.substring(prefix.length))) {
                out.add(key)
            }
        }
        return out
    }
}
