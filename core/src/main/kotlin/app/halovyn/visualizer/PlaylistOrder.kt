package app.halovyn.visualizer

/**
 * Ordinea playlisturilor salvate în lista de alegere, fără Android, ca să poată fi testată pe JVM.
 * După nume (implicit, ca înainte) sau după data salvării, cele mai noi întâi. Playlisturile salvate
 * înainte de această versiune nu au ora salvării (0): vin după cele cu oră, iar între ele contează
 * ordinea din fișier (cele scrise mai târziu sunt mai noi), așa că nimic nu se pierde și nu trebuie migrat.
 */
object PlaylistOrder {
    /** Cheia din setări (halovyn.xml); trece și pe un telefon nou, prin PrefCarry. */
    const val KEY: String = "plOrder"
    const val BY_NAME: Int = 0
    const val NEWEST: Int = 1
    /** Cheia din obiectul JSON al playlistului: ora salvării, în milisecunde. */
    const val SAVED: String = "t"

    /** O valoare citită din setări (poate fi orice, dintr-un fișier vechi sau stricat) adusă la o ordine validă. */
    @JvmStatic fun valid(raw: Int): Int = if (raw == NEWEST) NEWEST else BY_NAME

    @JvmStatic fun next(mode: Int): Int = if (valid(mode) == NEWEST) BY_NAME else NEWEST

    /**
     * Numele în ordinea cerută. [names] sunt în ordinea din fișier, iar [saved] are ora salvării pentru
     * fiecare (0 sau negativ = necunoscută). Listele de lungimi diferite se tratează ca ore necunoscute.
     */
    @JvmStatic fun sort(names: List<String>, saved: List<Long>, mode: Int): List<String> {
        var out: ArrayList<String> = ArrayList<String>(names.size)
        for (i in rows(names, saved, mode)) {
            out.add(names[i])
        }
        return out
    }

    /**
     * Ora salvării pentru fiecare nume, în aceeași ordine ca [sort] (0 = necunoscută), ca lista de alegere
     * să poată scrie „Salvat pe …” sub fiecare playlist fără o a doua citire a fișierului.
     */
    @JvmStatic fun sortedTimes(names: List<String>, saved: List<Long>, mode: Int): LongArray {
        var order: List<Int> = rows(names, saved, mode)
        var out: LongArray = LongArray(order.size)
        for (i in order.indices) {
            out[i] = Math.max(0L, saved.getOrElse(order[i]) { 0L })
        }
        return out
    }

    /**
     * Numărul de piese al fiecărui playlist, în aceeași ordine ca [sort] (lipsă sau negativ = 0), pentru
     * „Piese: …” lângă data salvării, din aceeași citire a fișierului.
     */
    @JvmStatic fun sortedCounts(names: List<String>, saved: List<Long>, counts: List<Int>, mode: Int): IntArray {
        var order: List<Int> = rows(names, saved, mode)
        var out: IntArray = IntArray(order.size)
        for (i in order.indices) {
            out[i] = Math.max(0, counts.getOrElse(order[i]) { 0 })
        }
        return out
    }

    /** Pozițiile din [names] în ordinea cerută. */
    @JvmStatic fun rows(names: List<String>, saved: List<Long>, mode: Int): List<Int> {
        var rows: ArrayList<Int> = ArrayList<Int>(names.size)
        for (i in names.indices) {
            rows.add(i)
        }
        if (valid(mode) == NEWEST) {
            rows.sortWith(Comparator { a, b ->
                var ta: Long = Math.max(0L, saved.getOrElse(a) { 0L })
                var tb: Long = Math.max(0L, saved.getOrElse(b) { 0L })
                if (ta != tb) tb.compareTo(ta) else b.compareTo(a)
            })
        } else {
            rows.sortWith(Comparator { a, b ->
                var byName: Int = names[a].compareTo(names[b], ignoreCase = true)
                if (byName != 0) byName else a.compareTo(b)
            })
        }
        return rows
    }
}
