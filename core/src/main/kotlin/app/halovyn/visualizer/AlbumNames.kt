package app.halovyn.visualizer

// Grupează numele de album din MediaStore după forma afișată (fără spații la capete),
// dar păstrează valorile exacte din bază, ca filtrul „album IN (...)” să găsească piesele
// și când eticheta are spații în plus.
object AlbumNames {
    const val MAX_ALBUMS: Int = 2000
    const val MAX_RAW: Int = 40

    @JvmStatic fun shown(raw: String?): String? {
        if (raw == null) {
            return null
        }
        val clean: String = raw.trim()
        if (clean.isEmpty() || clean.equals("<unknown>", ignoreCase = true)) {
            return null
        }
        return clean
    }

    @JvmStatic fun group(raws: Iterable<String?>): LinkedHashMap<String, ArrayList<String>> {
        val byName: HashMap<String, ArrayList<String>> = HashMap()
        for (raw in raws) {
            val name: String = shown(raw) ?: continue
            var list: ArrayList<String>? = byName[name]
            if (list == null) {
                if (byName.size >= MAX_ALBUMS) {
                    continue
                }
                list = ArrayList()
                byName[name] = list
            }
            if (list.size < MAX_RAW && !list.contains(raw!!)) {
                list.add(raw)
            }
        }
        val names: ArrayList<String> = ArrayList(byName.keys)
        names.sortWith(Comparator { a, b ->
            val loose: Int = a.compareTo(b, ignoreCase = true)
            if (loose != 0) loose else a.compareTo(b)
        })
        val out: LinkedHashMap<String, ArrayList<String>> = LinkedHashMap()
        for (name in names) {
            out[name] = byName[name]!!
        }
        return out
    }

    @JvmStatic fun where(count: Int): String {
        if (count <= 0) {
            return ""
        }
        val marks: StringBuilder = StringBuilder(" AND album IN (")
        for (i in 0 until count) {
            marks.append(if (i == 0) "?" else ",?")
        }
        return marks.append(')').toString()
    }
}
