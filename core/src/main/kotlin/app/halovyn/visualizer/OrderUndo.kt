package app.halovyn.visualizer

/**
 * „Anulează” pentru ultima ordonare a Listei (sortare după nume sau artist, inversare, amestecare,
 * mutarea piesei curente sus). Ordinea veche se pune înapoi doar dacă lista are exact aceleași piese
 * ca înainte (aceleași, cu tot cu repetările): dacă între timp s-a adăugat, s-a șters sau s-a mutat
 * ceva de mână, anularea nu mai are voie să le piardă sau să le readucă.
 */
object OrderUndo {
    /**
     * Pentru fiecare loc din ordinea veche, indicele aceleiași piese din lista de acum (piesele
     * repetate se iau în ordine, fiecare o singură dată), sau null dacă lista nu mai are aceleași
     * piese. Lucrează în O(n), ca să nu țină firul principal pe listele de mii de piese.
     */
    @JvmStatic fun <T> map(before: List<T>, now: List<T>): IntArray? {
        if (before.size != now.size || now.isEmpty()) {
            return null
        }
        val spots = HashMap<T, ArrayDeque<Int>>(now.size * 2)
        for (i in now.indices) {
            spots.getOrPut(now[i]) { ArrayDeque() }.addLast(i)
        }
        val out = IntArray(before.size)
        for (i in before.indices) {
            val queue = spots[before[i]] ?: return null
            out[i] = queue.removeFirstOrNull() ?: return null
        }
        return out
    }
}
