package app.halovyn.visualizer

/**
 * „Anulează ordonarea” în mai mulți pași: ultimele ordonări ale Listei (sortare, inversare,
 * amestecare, mutarea piesei curente sus), anulate pe rând, de la cea mai nouă la cea mai veche.
 * Se țin doar în memorie, cel mult [depth] pași (3 pe telefoanele cu memorie puțină, 5 în rest),
 * fiecare cu ordinea de dinainte (doar adresele) și amprenta listei de după ordonare.
 *
 * Lanțul rămâne mereu valid: un pas nou se pune peste cei vechi doar dacă lista de dinaintea lui
 * e exact lista lăsată de pasul de dedesubt; dacă între timp s-a adăugat, s-a șters sau s-a mutat
 * ceva de mână, pașii vechi nu mai au voie să piardă sau să readucă piese și se aruncă.
 */
class OrderSteps<T>(private val depth: Int) {
    private class Step<T>(val before: List<T>, val afterMark: Int)

    private val steps = ArrayDeque<Step<T>>()
    private var pending: List<T>? = null

    /** Ordinea de dinaintea unei ordonări care urmează. */
    fun keep(now: List<T>) {
        pending = ArrayList(now)
    }

    /** Ordonarea s-a făcut: lista nouă e [now]. Dacă nu s-a schimbat nimic, nu se ține niciun pas. */
    fun mark(now: List<T>) {
        val before = pending ?: return
        pending = null
        if (before == now) {
            return
        }
        val top = steps.lastOrNull()
        if (top != null && top.afterMark != before.hashCode()) {
            steps.clear()
        }
        steps.addLast(Step(before, now.hashCode()))
        while (steps.size > depth.coerceAtLeast(1)) {
            steps.removeFirst()
        }
    }

    /** Se poate anula ultima ordonare cât lista a rămas exact cum a lăsat-o ea. */
    fun canUndo(now: List<T>): Boolean {
        val top = steps.lastOrNull() ?: return false
        return top.before.size == now.size && top.afterMark == now.hashCode()
    }

    /** Ordinea de dinaintea ultimei ordonări, scoasă din stivă, sau null dacă nu se mai poate anula. */
    fun undo(now: List<T>): List<T>? {
        if (!canUndo(now)) {
            steps.clear()
            return null
        }
        return steps.removeLast().before
    }

    /** Câți pași mai sunt în stivă (pentru teste și pentru eliberarea memoriei). */
    fun size(): Int = steps.size

    fun clear() {
        steps.clear()
        pending = null
    }

    companion object {
        /** 3 pași pe telefoanele cu cel mult 128 MB pentru aplicație (1-2 GB RAM, Android Go), altfel 5. */
        @JvmStatic fun depthFor(maxHeapMb: Long): Int = if (maxHeapMb in 1..128) 3 else 5
    }
}
