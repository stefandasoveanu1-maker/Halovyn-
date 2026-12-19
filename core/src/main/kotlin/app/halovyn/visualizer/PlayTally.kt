package app.halovyn.visualizer

/**
 * Statisticile de ascultare locale: de câte ori a pornit fiecare piesă. Stau doar pe telefon,
 * în fișierul files/plays-top.txt (exclus din backup, pentru că adresele pieselor sunt valabile
 * doar pe acest telefon), și nu se trimit nicăieri.
 *
 * Formatul e un rând pe piesă: număr, TAB, adresă, TAB, nume. Lista e ținută mică (cel mult
 * [CAP] piese), ca citirea și scrierea să rămână de câțiva KB și pe telefoanele cu 1-2 GB RAM:
 * când se depășește, pleacă piesa cu cele mai puține redări, iar la egalitate cea mai veche.
 */
object PlayTally {
    const val FILE: String = "plays-top.txt"
    const val CAP: Int = 300
    // Fișierul nu se citește dacă e mai mare (stricat sau scris de altceva): se pornește de la zero.
    const val MAX_BYTES: Int = 256 * 1024

    class Entry(val key: String, val name: String, val count: Int)

    private fun clean(text: String?): String {
        if (text == null) {
            return ""
        }
        return text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
    }

    /** Citește rândurile valide, în ordinea din fișier (cele mai vechi întâi); rândurile stricate se sar. */
    fun parse(text: String?): ArrayList<Entry> {
        val out = ArrayList<Entry>()
        if (text == null || text.isEmpty()) {
            return out
        }
        val seen = HashSet<String>()
        for (line in text.split('\n')) {
            val parts = line.split('\t', limit = 3)
            if (parts.size < 2) {
                continue
            }
            val count = parts[0].trim().toIntOrNull() ?: continue
            val key = parts[1].trim()
            if (count <= 0 || key.isEmpty() || !seen.add(key)) {
                continue
            }
            out.add(Entry(key, if (parts.size > 2) clean(parts[2]) else "", count))
            if (out.size >= CAP) {
                break
            }
        }
        return out
    }

    fun write(list: List<Entry>): String {
        val text = StringBuilder()
        for (entry in list) {
            text.append(entry.count).append('\t').append(entry.key).append('\t').append(entry.name).append('\n')
        }
        return text.toString()
    }

    /**
     * O redare nouă pentru piesa [key]: numărul crește, numele se ține la zi, iar piesa trece la
     * sfârșit (cea mai recentă). Întoarce lista nouă; cea primită nu se schimbă.
     */
    fun bump(list: List<Entry>, key: String?, name: String?, cap: Int = CAP): ArrayList<Entry> {
        val out = ArrayList<Entry>(list)
        val safeKey = clean(key)
        if (safeKey.isEmpty()) {
            return out
        }
        var count = 0
        var oldName = ""
        val at = out.indexOfFirst { it.key == safeKey }
        if (at >= 0) {
            count = out[at].count
            oldName = out[at].name
            out.removeAt(at)
        }
        val shown = clean(name)
        val next = if (count >= Int.MAX_VALUE - 1) Int.MAX_VALUE else count + 1
        out.add(Entry(safeKey, if (shown.isEmpty()) oldName else shown, next))
        val limit = if (cap < 1) 1 else cap
        while (out.size > limit) {
            // Piesa abia numărată (ultima) nu pleacă niciodată.
            var drop = 0
            for (i in 1 until out.size - 1) {
                if (out[i].count < out[drop].count) {
                    drop = i
                }
            }
            out.removeAt(drop)
        }
        return out
    }

    /** Cele mai ascultate [n] piese: după număr, iar la egalitate cea ascultată mai recent întâi. */
    fun top(list: List<Entry>, n: Int): List<Entry> {
        if (n <= 0 || list.isEmpty()) {
            return emptyList()
        }
        val order = ArrayList<Int>()
        for (i in list.indices) {
            order.add(i)
        }
        order.sortWith(Comparator { a, b ->
            val byCount = list[b].count.compareTo(list[a].count)
            if (byCount != 0) byCount else b.compareTo(a)
        })
        val out = ArrayList<Entry>()
        for (i in order) {
            if (out.size >= n) {
                break
            }
            out.add(list[i])
        }
        return out
    }
}
