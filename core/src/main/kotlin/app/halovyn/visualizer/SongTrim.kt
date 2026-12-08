package app.halovyn.visualizer

// Regulile pentru copiile locale ale pieselor (memoria cache „songs”).
// Fără limită, fiecare piesă ascultată rămânea copiată pe telefon și umplea stocarea internă.
object SongTrim {
    const val MB: Long = 1024L * 1024L
    // Cât lăsăm mereu liber pe telefon, ca sistemul și celelalte aplicații să nu rămână fără loc.
    const val RESERVE: Long = 400L * MB
    const val MIN_BUDGET: Long = 256L * MB
    const val MAX_BUDGET: Long = 2048L * MB
    // Un fișier „.part” mai vechi de atât a rămas de la o copiere întreruptă (aplicația a fost oprită).
    const val STALE_PART_MS: Long = 30L * 60L * 1000L

    // Numele fișierului în care se copiază o piesă până e gata: fiecare copiere are fișierul ei
    // (procesul și numărul copierii), ca două copieri în paralel să nu scrie în același fișier.
    // Se termină mereu cu „.part”, ca victims() să-l recunoască drept copiere în curs.
    @JvmStatic fun partName(target: String, pid: Int, seq: Long): String {
        return target + "." + Math.max(0, pid) + "-" + Math.max(0L, seq) + ".part"
    }

    // Cât pot ocupa copiile: o cincime din spațiul liber plus ce ocupă deja, între 256 MB și 2 GB.
    @JvmStatic fun budget(free: Long, used: Long): Long {
        val room = Math.max(0L, free) + Math.max(0L, used)
        return Math.min(MAX_BUDGET, Math.max(MIN_BUDGET, room / 5L))
    }

    // Copiem o piesă nouă doar dacă după copiere rămâne rezerva liberă; altfel piesa se redă direct din sursă.
    @JvmStatic fun roomFor(free: Long, size: Long): Boolean {
        if (free <= 0L) {
            return false
        }
        return free - Math.max(0L, size) >= RESERVE
    }

    // Indicii fișierelor de șters: întâi resturile „.part” vechi, apoi copiile folosite cel mai demult,
    // până când totalul încape în buget. Fișierul `keep` (piesa curentă) nu se șterge niciodată.
    @JvmStatic fun victims(names: Array<String?>, sizes: LongArray, times: LongArray, keep: String?, budget: Long, now: Long): IntArray {
        val count = Math.min(names.size, Math.min(sizes.size, times.size))
        val out = ArrayList<Int>()
        val removed = BooleanArray(count)
        var total = 0L
        for (i in 0 until count) {
            total += Math.max(0L, sizes[i])
        }
        for (i in 0 until count) {
            val name = names[i] ?: continue
            if (name.endsWith(".part") && name != keep && now - times[i] > STALE_PART_MS) {
                removed[i] = true
                out.add(i)
                total -= Math.max(0L, sizes[i])
            }
        }
        if (total > budget) {
            val order = (0 until count).filter { !removed[it] && names[it] != null && names[it] != keep && !names[it]!!.endsWith(".part") }
                .sortedWith(compareBy<Int>({ times[it] }, { names[it] }))
            for (i in order) {
                if (total <= budget) {
                    break
                }
                out.add(i)
                total -= Math.max(0L, sizes[i])
            }
        }
        return out.toIntArray()
    }
}
