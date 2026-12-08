package app.halovyn.visualizer

/**
 * Poziția actuală a unei piese în listă, după cheie (adresa piesei). Meniul unei piese rămâne deschis
 * cât lista se schimbă (mutare, ștergere, trecerea la piesa următoare): piesa se caută întâi la locul
 * așteptat, apoi la cel mai apropiat, fiindcă aceeași piesă poate apărea de mai multe ori în listă.
 * `keyAt` întoarce cheia de pe o poziție sau "" în afara listei. Rezultatul e -1 dacă piesa nu mai e în listă.
 */
object KeyNear {
    @JvmStatic fun find(key: String?, hint: Int, size: Int, keyAt: (Int) -> String): Int {
        if (key == null || key.isEmpty() || size <= 0) {
            return -1
        }
        val at: Int = Math.max(0, Math.min(size - 1, hint))
        if (key == keyAt(at)) {
            return at
        }
        for (d in 1..size) {
            val below: Int = at - d
            if (below >= 0 && below < size && key == keyAt(below)) {
                return below
            }
            val above: Int = at + d
            if (above >= 0 && above < size && key == keyAt(above)) {
                return above
            }
            if (below < 0 && above >= size) {
                break
            }
        }
        return -1
    }
}
