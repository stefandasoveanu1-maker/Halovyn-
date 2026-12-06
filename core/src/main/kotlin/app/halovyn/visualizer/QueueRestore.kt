package app.halovyn.visualizer

/**
 * Lista salvată se citește în fundal la pornire. Dacă între timp au intrat piese noi
 * (ex. deschise din altă aplicație), le păstrăm după cele salvate, fără dubluri,
 * și rămânem pe piesa care era aleasă.
 */
object QueueRestore {
    class Plan(val extra: IntArray, val index: Int)

    @JvmStatic fun plan(saved: List<String>, savedIndex: Int, current: List<String>, currentIndex: Int): Plan {
        var seen: HashMap<String, Int> = HashMap()
        for (i in 0 until saved.size) {
            if (!seen.containsKey(saved[i])) {
                seen.put(saved[i], i)
            }
        }
        var extra: ArrayList<Int> = ArrayList()
        var extraAt: HashMap<String, Int> = HashMap()
        for (i in 0 until current.size) {
            var key: String = current[i]
            if (seen.containsKey(key) || extraAt.containsKey(key)) {
                continue
            }
            extraAt.put(key, saved.size + extra.size)
            extra.add(i)
        }
        var total: Int = saved.size + extra.size
        var index: Int
        if (currentIndex >= 0 && currentIndex < current.size) {
            var key: String = current[currentIndex]
            index = seen[key] ?: (extraAt[key] ?: -1)
        } else {
            index = Math.min(savedIndex, total - 1)
        }
        if (index < -1) {
            index = -1
        }
        if (index >= total) {
            index = total - 1
        }
        return Plan(extra.toIntArray(), index)
    }
}
