package app.halovyn.visualizer

/**
 * Informațiile citite din fișierele pieselor pentru ordonarea Listei după album, după durată sau după
 * dată: durata în ms, albumul, numărul piesei din album și data la care fișierul a ajuns pe telefon. Se citesc o singură dată pe piesă, pe un fir de
 * fundal, și se țin doar pe telefon în fișierul files/track-meta.txt (exclus din backup, pentru că
 * adresele pieselor sunt valabile doar pe acest telefon).
 *
 * Formatul e un rând pe piesă: durată, TAB, număr, TAB, album, TAB, adresă, TAB, dată (ms). Rândurile
 * scrise de codul 99, fără dată, se citesc mai departe: data lor e „necitită” (-1) și se citește doar
 * ea, la prima ordonare după dată, fără să se mai deschidă fișierul piesei. Fișierul e ținut mic
 * (cel mult [CAP] piese, cele mai noi rămân), ca citirea să rămână de câteva sute de KB și pe
 * telefoanele cu 1-2 GB RAM și Android Go.
 */
object TrackFacts {
    const val FILE: String = "track-meta.txt"
    const val CAP: Int = 6000
    // Fișierul nu se citește dacă e mai mare (stricat sau scris de altceva): se pornește de la zero.
    const val MAX_BYTES: Int = 2 * 1024 * 1024

    const val BY_DURATION: Int = 0
    const val BY_ALBUM: Int = 1
    const val BY_DATE: Int = 2

    /** Data nu s-a citit încă (rând vechi, fără coloana datei). */
    const val DATE_UNREAD: Long = -1L

    /**
     * durationMs ≤ 0: durată necunoscută; album gol: album necunoscut; number ≤ 0: fără număr;
     * dateMs: [DATE_UNREAD] dacă nu s-a citit, 0 dacă fișierul nu are dată, altfel ms de la 1970.
     */
    class Facts(val durationMs: Long, val number: Int, val album: String, val dateMs: Long = DATE_UNREAD)

    /** Piesa are informația după care se ordonează. */
    fun has(f: Facts?, by: Int): Boolean {
        if (f == null) {
            return false
        }
        if (by == BY_ALBUM) {
            return f.album.isNotEmpty()
        }
        if (by == BY_DATE) {
            return f.dateMs > 0L
        }
        return f.durationMs > 0L
    }

    fun clean(text: String?): String {
        if (text == null) {
            return ""
        }
        return text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
    }

    /** Numărul piesei din eticheta fișierului: „3”, „03”, „3/12”; altceva întoarce 0. */
    fun number(raw: String?): Int {
        if (raw == null) {
            return 0
        }
        val head = raw.trim().substringBefore('/').trim()
        val n = head.toIntOrNull() ?: return 0
        return if (n in 1..9999) n else 0
    }

    /** Citește rândurile valide; la o adresă repetată rămâne ultimul rând. Rândurile stricate se sar. */
    fun parse(text: String?): LinkedHashMap<String, Facts> {
        val out = LinkedHashMap<String, Facts>()
        if (text == null || text.isEmpty()) {
            return out
        }
        for (line in text.split('\n')) {
            val parts = line.split('\t', limit = 5)
            if (parts.size < 4) {
                continue
            }
            val duration = parts[0].trim().toLongOrNull() ?: continue
            val number = parts[1].trim().toIntOrNull() ?: continue
            val key = parts[3].trim()
            if (key.isEmpty()) {
                continue
            }
            // Fără coloana datei (rând din codul 99) sau cu o dată stricată: data rămâne de citit.
            var date: Long = if (parts.size >= 5) (parts[4].trim().toLongOrNull() ?: DATE_UNREAD) else DATE_UNREAD
            if (date < 0L) {
                date = DATE_UNREAD
            }
            out.remove(key)
            out[key] = Facts(if (duration > 0L) duration else 0L, if (number > 0) number else 0, clean(parts[2]), date)
        }
        trim(out)
        return out
    }

    /** Păstrează cel mult [CAP] piese: pleacă cele adăugate cel mai demult. */
    fun trim(map: LinkedHashMap<String, Facts>) {
        val extra = map.size - CAP
        if (extra <= 0) {
            return
        }
        val it = map.keys.iterator()
        var left = extra
        while (left > 0 && it.hasNext()) {
            it.next()
            it.remove()
            --left
        }
    }

    fun write(map: Map<String, Facts>): String {
        val text = StringBuilder(map.size * 96)
        for ((key, facts) in map) {
            val safeKey = clean(key)
            if (safeKey.isEmpty()) {
                continue
            }
            text.append(facts.durationMs).append('\t').append(facts.number).append('\t')
                .append(clean(facts.album)).append('\t').append(safeKey).append('\t')
                .append(if (facts.dateMs >= 0L) facts.dateMs else DATE_UNREAD).append('\n')
        }
        return text.toString()
    }

    /**
     * Noua ordine a Listei: pentru fiecare loc, indicele piesei din lista de acum. Piesele fără
     * informații (fișier ilizibil sau adăugat după citire) rămân la sfârșit, în ordinea lor de acum.
     * După durată: de la cea mai scurtă la cea mai lungă (inversarea Listei le pune pe cele lungi
     * întâi), la egalitate după nume. După album: albumele în ordine alfabetică, în fiecare album după
     * numărul piesei, apoi după nume. După dată: cele mai noi fișiere întâi (inversarea Listei le pune
     * pe cele vechi întâi), la egalitate după nume. Ordonarea e stabilă și lucrează în O(n log n).
     */
    fun order(keys: List<String>, names: List<String>, facts: Map<String, Facts>, by: Int): IntArray {
        val known = ArrayList<Int>(keys.size)
        val unknown = ArrayList<Int>()
        for (i in keys.indices) {
            val f = facts[keys[i]]
            if (has(f, by)) known.add(i) else unknown.add(i)
        }
        fun name(i: Int): String = if (i < names.size) names[i] else ""
        val cmp: Comparator<Int> = if (by == BY_ALBUM) {
            Comparator { a, b ->
                val fa = facts[keys[a]]!!
                val fb = facts[keys[b]]!!
                var c = fa.album.compareTo(fb.album, ignoreCase = true)
                if (c == 0) {
                    // Piesele fără număr vin după cele numerotate din același album.
                    val na = if (fa.number > 0) fa.number else Int.MAX_VALUE
                    val nb = if (fb.number > 0) fb.number else Int.MAX_VALUE
                    c = na.compareTo(nb)
                }
                if (c == 0) c = name(a).compareTo(name(b), ignoreCase = true)
                c
            }
        } else if (by == BY_DATE) {
            Comparator { a, b ->
                var c = facts[keys[b]]!!.dateMs.compareTo(facts[keys[a]]!!.dateMs)
                if (c == 0) c = name(a).compareTo(name(b), ignoreCase = true)
                c
            }
        } else {
            Comparator { a, b ->
                var c = facts[keys[a]]!!.durationMs.compareTo(facts[keys[b]]!!.durationMs)
                if (c == 0) c = name(a).compareTo(name(b), ignoreCase = true)
                c
            }
        }
        java.util.Collections.sort(known, cmp)
        val out = IntArray(keys.size)
        var at = 0
        for (i in known) out[at++] = i
        for (i in unknown) out[at++] = i
        return out
    }
}
