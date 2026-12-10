package app.halovyn.visualizer

/**
 * Pozițiile salvate („pos:<adresa piesei>”) stau în setările principale, citite la fiecare pornire.
 * Cele ale pieselor sărite sau scoase din listă rămâneau pentru totdeauna, iar fișierul creștea luni
 * la rând (pornire mai lentă, rescrieri mari la fiecare 8 s pe telefoanele lente). Peste [MAX] poziții,
 * le ștergem pe cele ale pieselor care nu mai sunt în lista de redare.
 */
object PlaceTrim {
    const val MAX: Int = 300
    const val PREFIX: String = "pos:"

    /** Cheile de șters dintre [keys] (toate cheile setărilor), păstrând pozițiile pieselor din [live]. */
    @JvmStatic fun drop(keys: Collection<String>, live: Set<String>, max: Int = MAX): List<String> {
        var places: ArrayList<String> = ArrayList()
        for (key in keys) {
            if (key.startsWith(PREFIX)) {
                places.add(key)
            }
        }
        if (places.size <= max) {
            return emptyList()
        }
        var out: ArrayList<String> = ArrayList()
        for (key in places) {
            if (!live.contains(key.substring(PREFIX.length))) {
                out.add(key)
            }
        }
        return out
    }
}
