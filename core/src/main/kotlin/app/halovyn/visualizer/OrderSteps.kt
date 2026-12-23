package app.halovyn.visualizer

/**
 * „Anulează ordonarea” în mai mulți pași: ultimele ordonări ale Listei (sortare, inversare,
 * amestecare, mutarea piesei curente sus) și, în aceeași stivă, ștergerile și mutările de mână,
 * anulate pe rând, de la cea mai nouă la cea mai veche. Se țin doar în memorie, cel mult [depth]
 * pași (3 pe telefoanele cu memorie puțină, 5 în rest), fiecare cu lista de dinainte (adresele),
 * mărimea și amprenta listei de după. Un pas de mână ([keepEdit]) ține și numele de dinainte,
 * ca piesele scoase să revină cu numele lor.
 *
 * Lanțul rămâne mereu valid: un pas nou se pune peste cei vechi doar dacă lista de dinaintea lui
 * e exact lista lăsată de pasul de dedesubt; dacă între timp s-a adăugat, s-a șters sau s-a mutat
 * ceva de mână, pașii vechi nu mai au voie să piardă sau să readucă piese și se aruncă.
 */
class OrderSteps<T>(private val depth: Int) {
    private class Step<T>(val before: List<T>, val labels: List<String>?, val afterSize: Int, val afterMark: Int)

    /** Lista de dinaintea pasului anulat; [labels] e nenul doar pentru ștergeri și mutări de mână. */
    class Back<T>(val before: List<T>, val labels: List<String>?)

    private val steps = ArrayDeque<Step<T>>()
    private var pending: List<T>? = null
    private var pendingLabels: List<String>? = null

    /** Ordinea de dinaintea unei ordonări care urmează (aceleași piese, altă ordine). */
    fun keep(now: List<T>) {
        pending = ArrayList(now)
        pendingLabels = null
    }

    /**
     * Lista de dinaintea unei ștergeri sau mutări de mână care urmează, cu numele pieselor
     * ([labels], aceeași mărime ca [now]); altfel pasul nu se ține.
     */
    fun keepEdit(now: List<T>, labels: List<String>) {
        if (labels.size != now.size) {
            pending = null
            pendingLabels = null
            return
        }
        pending = ArrayList(now)
        pendingLabels = ArrayList(labels)
    }

    /** Ordonarea s-a făcut: lista nouă e [now]. Dacă nu s-a schimbat nimic, nu se ține niciun pas. */
    fun mark(now: List<T>) {
        val before = pending ?: return
        val labels = pendingLabels
        pending = null
        pendingLabels = null
        if (before == now) {
            return
        }
        val top = steps.lastOrNull()
        if (top != null && (top.afterSize != before.size || top.afterMark != before.hashCode())) {
            steps.clear()
        }
        steps.addLast(Step(before, labels, now.size, now.hashCode()))
        while (steps.size > depth.coerceAtLeast(1)) {
            steps.removeFirst()
        }
    }

    /** Se poate anula ultima ordonare cât lista a rămas exact cum a lăsat-o ea. */
    fun canUndo(now: List<T>): Boolean {
        val top = steps.lastOrNull() ?: return false
        return top.afterSize == now.size && top.afterMark == now.hashCode()
    }

    /** Ordinea de dinaintea ultimei ordonări, scoasă din stivă, sau null dacă nu se mai poate anula. */
    fun undo(now: List<T>): List<T>? = undoStep(now)?.before

    /** Ca [undo], cu tot cu numele de dinainte pentru pașii de mână. */
    fun undoStep(now: List<T>): Back<T>? {
        if (!canUndo(now)) {
            steps.clear()
            return null
        }
        val step = steps.removeLast()
        return Back(step.before, step.labels)
    }

    /** Ultimul pas e o ștergere sau o mutare de mână (pentru mesajul de după anulare). */
    fun topIsEdit(): Boolean = steps.lastOrNull()?.labels != null

    /** Câți pași mai sunt în stivă (pentru teste și pentru eliberarea memoriei). */
    fun size(): Int = steps.size

    fun clear() {
        steps.clear()
        pending = null
        pendingLabels = null
    }

    companion object {
        /**
         * Numele pentru fiecare loc din lista [before] de după anulare: numele din lista de acum
         * ([now], [nowLabels]) când piesa e încă acolo (poate fi citit din etichete între timp),
         * altfel cel ținut în pas ([kept]). Piesele repetate se iau în ordine. O(n).
         */
        @JvmStatic fun <T> labelsFor(before: List<T>, kept: List<String>, now: List<T>, nowLabels: List<String>): List<String>? {
            if (kept.size != before.size || nowLabels.size != now.size) {
                return null
            }
            val spots = HashMap<T, ArrayDeque<String>>(now.size * 2)
            for (i in now.indices) {
                spots.getOrPut(now[i]) { ArrayDeque() }.addLast(nowLabels[i])
            }
            val out = ArrayList<String>(before.size)
            for (i in before.indices) {
                out.add(spots[before[i]]?.removeFirstOrNull() ?: kept[i])
            }
            return out
        }

        /** 3 pași pe telefoanele cu cel mult 128 MB pentru aplicație (1-2 GB RAM, Android Go), altfel 5. */
        @JvmStatic fun depthFor(maxHeapMb: Long): Int = if (maxHeapMb in 1..128) 3 else 5
    }
}
