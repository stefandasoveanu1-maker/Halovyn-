package app.halovyn.visualizer

/**
 * Statisticile de ascultare locale: de câte ori a pornit fiecare piesă. Stau doar pe telefon,
 * în fișierul files/plays-top.txt (exclus din backup, pentru că adresele pieselor sunt valabile
 * doar pe acest telefon), și nu se trimit nicăieri.
 *
 * Formatul e un rând pe piesă: număr, TAB, adresă, TAB, nume, TAB, secunde ascultate (coloana a patra
 * a venit în codul 102; rândurile vechi, cu trei coloane, se citesc mai departe, cu 0 secunde).
 * Numele nu poate conține TAB (se curăță la scriere), deci coloanele nu se amestecă. Lista e ținută mică (cel mult
 * [CAP] piese), ca citirea și scrierea să rămână de câțiva KB și pe telefoanele cu 1-2 GB RAM:
 * când se depășește, pleacă piesa cu cele mai puține redări, iar la egalitate cea mai veche.
 */
object PlayTally {
    const val FILE: String = "plays-top.txt"
    const val CAP: Int = 300
    // Fișierul nu se citește dacă e mai mare (stricat sau scris de altceva): se pornește de la zero.
    const val MAX_BYTES: Int = 256 * 1024

    /** [seconds] = cât s-a ascultat piesa de fapt, în secunde; [count] poate fi 0 când piesa s-a
     *  ascultat, dar nu s-a numărat încă (setarea „numără la capăt”, piesa nu s-a terminat). */
    class Entry(val key: String, val name: String, val count: Int, val seconds: Int = 0)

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
            val parts = line.split('\t', limit = 4)
            if (parts.size < 2) {
                continue
            }
            val count = parts[0].trim().toIntOrNull() ?: continue
            val key = parts[1].trim()
            var seconds = if (parts.size > 3) parts[3].trim().toIntOrNull() ?: 0 else 0
            if (seconds < 0) {
                seconds = 0
            }
            if (count < 0 || count == 0 && seconds == 0 || key.isEmpty() || !seen.add(key)) {
                continue
            }
            out.add(Entry(key, if (parts.size > 2) clean(parts[2]) else "", count, seconds))
            if (out.size >= CAP) {
                break
            }
        }
        return out
    }

    fun write(list: List<Entry>): String {
        val text = StringBuilder()
        for (entry in list) {
            text.append(entry.count).append('\t').append(entry.key).append('\t').append(entry.name).append('\t').append(entry.seconds).append('\n')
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
        var seconds = 0
        var oldName = ""
        val at = out.indexOfFirst { it.key == safeKey }
        if (at >= 0) {
            count = out[at].count
            seconds = out[at].seconds
            oldName = out[at].name
            out.removeAt(at)
        }
        val shown = clean(name)
        val next = if (count >= Int.MAX_VALUE - 1) Int.MAX_VALUE else count + 1
        out.add(Entry(safeKey, if (shown.isEmpty()) oldName else shown, next, seconds))
        trim(out, cap)
        return out
    }

    /**
     * [add] secunde ascultate în plus pentru piesa [key]. Ordinea din listă nu se schimbă (vechimea
     * ține de redări); o piesă încă nenumărată intră cu 0 redări, ca timpul să nu se piardă până la
     * numărarea de la capăt, și pleacă prima când lista e plină. Întoarce lista nouă.
     */
    fun addSeconds(list: List<Entry>, key: String?, name: String?, add: Int, cap: Int = CAP): ArrayList<Entry> {
        val out = ArrayList<Entry>(list)
        val safeKey = clean(key)
        if (safeKey.isEmpty() || add <= 0) {
            return out
        }
        val shown = clean(name)
        val at = out.indexOfFirst { it.key == safeKey }
        if (at >= 0) {
            val old = out[at]
            val sum = old.seconds.toLong() + add.toLong()
            out[at] = Entry(old.key, if (shown.isEmpty()) old.name else shown, old.count, if (sum > Int.MAX_VALUE) Int.MAX_VALUE else sum.toInt())
            return out
        }
        out.add(Entry(safeKey, shown, 0, add))
        trim(out, cap)
        return out
    }

    // Când lista trece de [cap], pleacă piesa cu cele mai puține redări (la egalitate cea mai veche);
    // ultima din listă (abia numărată sau abia ascultată) nu pleacă niciodată.
    private fun trim(out: ArrayList<Entry>, cap: Int) {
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
    }

    /** Cele mai ascultate [n] piese: după număr, iar la egalitate cea ascultată mai recent întâi. */
    fun top(list: List<Entry>, n: Int): List<Entry> {
        if (n <= 0 || list.isEmpty()) {
            return emptyList()
        }
        val order = ArrayList<Int>()
        for (i in list.indices) {
            // Piesele doar ascultate, încă nenumărate, nu intră în clasament.
            if (list[i].count > 0) {
                order.add(i)
            }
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
