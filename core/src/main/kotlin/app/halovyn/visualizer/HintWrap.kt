package app.halovyn.visualizer

/**
 * Împarte indiciul din vizualizator pe rânduri și alege mărimea textului.
 * Funcții pure, fără API Android, ca să poată fi testate pe JVM.
 */
object HintWrap {
    /** Cel mult atâtea rânduri înainte să micșorăm textul. */
    const val MAX_LINES = 4

    /**
     * Mărimea textului în pixeli: 7% din înălțimea zonei, dar niciodată sub [minPx]
     * (care vine din sp, deci respectă densitatea și „fonturi mari”) și nici peste [maxPx].
     */
    @JvmStatic fun size(viewH: Float, minPx: Float, maxPx: Float): Float {
        var low: Float = if (minPx.isNaN() || minPx <= 0f) 1f else minPx
        var high: Float = if (maxPx.isNaN() || maxPx < low) low else maxPx
        var want: Float = if (viewH.isNaN() || viewH <= 0f) low else viewH * 0.07f
        return Math.max(low, Math.min(high, want))
    }

    /**
     * Rupe [text] în rânduri care încap în [max] pixeli, după spații (fără regex).
     * Un cuvânt mai lung decât rândul se rupe pe litere, ca să nu iasă din ecran
     * pe telefoanele înguste sau cu fonturi mari.
     */
    @JvmStatic fun lines(text: String?, max: Float, measure: (String) -> Float): ArrayList<String> {
        var out: ArrayList<String> = ArrayList()
        if (text == null) {
            return out
        }
        var limit: Float = if (max.isNaN() || max < 1f) 1f else max
        var line: StringBuilder = StringBuilder()
        var i: Int = 0
        var n: Int = text.length
        while (i < n) {
            while (i < n && Character.isWhitespace(text[i])) {
                i++
            }
            if (i >= n) {
                break
            }
            var start: Int = i
            while (i < n && !Character.isWhitespace(text[i])) {
                i++
            }
            var word: String = text.substring(start, i)
            if (line.length > 0) {
                var joined: String = line.toString() + " " + word
                if (measure(joined) <= limit) {
                    line.setLength(0)
                    line.append(joined)
                    continue
                }
                out.add(line.toString())
                line.setLength(0)
            }
            if (measure(word) <= limit) {
                line.append(word)
                continue
            }
            // Cuvânt prea lung: îl rupem pe bucăți care încap (cel puțin o literă pe rând).
            var from: Int = 0
            while (from < word.length) {
                var to: Int = from + 1
                while (to < word.length && measure(word.substring(from, to + 1)) <= limit) {
                    to++
                }
                var piece: String = word.substring(from, to)
                if (to < word.length) {
                    out.add(piece)
                } else {
                    line.append(piece)
                }
                from = to
            }
        }
        if (line.length > 0) {
            out.add(line.toString())
        }
        return out
    }
}
