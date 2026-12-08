package app.halovyn.visualizer

/**
 * „Redă după piesa curentă” pentru piesele bifate în listă: noua ordine, calculată o singură dată.
 * Înainte, serviciul muta piesele una câte una într-o buclă care nu-și scădea contorul după mutare,
 * deci nu se mai termina: firul principal rămânea blocat („Aplicația nu răspunde”) la orice selecție
 * cu măcar o piesă în afară de cea curentă, pe toate telefoanele și versiunile de Android.
 */
object PickNext {
    /**
     * Rezultatul: `order[k]` = poziția veche a piesei care ajunge pe locul k, iar `index` = noul loc
     * al piesei curente. Piesele bifate (fără cea curentă) vin imediat după piesa curentă, în ordinea
     * din listă; celelalte își păstrează ordinea. Întoarce null când nu e nimic de mutat.
     */
    class Plan(@JvmField val order: IntArray, @JvmField val index: Int)

    @JvmStatic fun plan(keys: List<String>, picked: Collection<String>?, index: Int): Plan? {
        if (picked == null || picked.isEmpty() || index < 0 || index >= keys.size) {
            return null
        }
        val moved = ArrayList<Int>()
        val rest = ArrayList<Int>()
        for (i in keys.indices) {
            if (i != index && picked.contains(keys[i])) {
                moved.add(i)
            } else {
                rest.add(i)
            }
        }
        if (moved.isEmpty()) {
            return null
        }
        val order = IntArray(keys.size)
        var k = 0
        var at = -1
        for (i in rest) {
            order[k] = i
            if (i == index) {
                at = k
                k++
                for (m in moved) {
                    order[k++] = m
                }
            } else {
                k++
            }
        }
        for (i in order.indices) {
            if (order[i] != i) {
                return Plan(order, at)
            }
        }
        // Piesele bifate erau deja imediat după cea curentă.
        return null
    }

    /**
     * Locul actual al piesei `key`, cunoscută la poziția `hint`. Lista se poate schimba cât o piesă
     * se pregătește în fundal (ștergere, mutare, sortare, amestecare): atunci o căutăm din nou după
     * cheie. Întoarce -1 dacă piesa nu mai e în listă.
     */
    @JvmStatic fun locate(keys: List<String>, hint: Int, key: String?): Int {
        if (key == null) {
            return -1
        }
        if (hint >= 0 && hint < keys.size && key == keys[hint]) {
            return hint
        }
        return keys.indexOf(key)
    }
}
