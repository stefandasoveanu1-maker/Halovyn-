package app.halovyn.visualizer

object QueueFilter {
    @JvmStatic fun visible(count: Int, current: Int, favorite: BooleanArray?, names: Array<out String?>?, query: String?, favOnly: Boolean, hidePlayed: Boolean, pin: Boolean): IntArray {
        return visible(count, current, favorite, names, query, favOnly, hidePlayed, pin, false, false, false)
    }
    @JvmStatic fun visible(count: Int, current: Int, favorite: BooleanArray?, names: Array<out String?>?, query: String?, favOnly: Boolean, hidePlayed: Boolean, pin: Boolean, fromStart: Boolean, exact: Boolean, matchCase: Boolean): IntArray {
        return visible(count, current, favorite, names, query, favOnly, hidePlayed, pin, fromStart, exact, matchCase, false, false)
    }
    @JvmStatic fun visible(count: Int, current: Int, favorite: BooleanArray?, names: Array<out String?>?, query: String?, favOnly: Boolean, hidePlayed: Boolean, pin: Boolean, fromStart: Boolean, exact: Boolean, matchCase: Boolean, fold: Boolean, rank: Boolean): IntArray {
        var needle: String = if (query == null) "" else query
        if (fold) {
            needle = TextFind.fold(needle)
        }
        var found: IntArray = IntArray(Math.max(0, count))
        var size: Int = 0
        var seen: Boolean = false
        for (i in 0 until count) {
            if (favOnly && (favorite == null || i >= favorite.size || !favorite[i])) {
                continue
            }
            if (hidePlayed && i < current - 1) {
                continue
            }
            var name: String? = if (names != null && i < names.size && names[i] != null) names[i] else ""
            if (fold) {
                name = TextFind.fold(name)
            }
            if (!TextFind.hit(name, needle, fromStart, exact, matchCase)) {
                continue
            }
            found[size++] = i
            if (i == current) {
                seen = true
            }
        }
        if (pin && current >= 0 && current < count && !seen) {
            var with: IntArray = IntArray(size + 1)
            var at: Int = 0
            var placed: Boolean = false
            for (i in 0 until size) {
                if (!placed && found[i] > current) {
                    with[at++] = current
                    placed = true
                }
                with[at++] = found[i]
            }
            if (!placed) {
                with[at++] = current
            }
            var out: IntArray = IntArray(at)
            System.arraycopy(with, 0, out, 0, at)
            return finish(out, names, needle, matchCase, fold, rank)
        }
        var out: IntArray = IntArray(size)
        System.arraycopy(found, 0, out, 0, size)
        return finish(out, names, needle, matchCase, fold, rank)
    }
    @JvmStatic private fun finish(out: IntArray, names: Array<out String?>?, needle: String, matchCase: Boolean, fold: Boolean, rank: Boolean): IntArray {
        if (rank && !needle.isEmpty() && out.size > 1) {
            return order(out, names, needle, matchCase, fold)
        }
        return out
    }
    @JvmStatic private fun order(rows: IntArray, names: Array<out String?>?, needle: String, matchCase: Boolean, fold: Boolean): IntArray {
        var first: IntArray = IntArray(rows.size)
        var rest: IntArray = IntArray(rows.size)
        var head: Int = 0
        var tail: Int = 0
        for (at in rows) {
            var name: String? = if (names != null && at >= 0 && at < names.size && names[at] != null) names[at] else ""
            if (fold) {
                name = TextFind.fold(name)
            }
            if (TextFind.hit(name, needle, true, false, matchCase)) {
                first[head++] = at
            } else {
                rest[tail++] = at
            }
        }
        var ranked: IntArray = IntArray(rows.size)
        System.arraycopy(first, 0, ranked, 0, head)
        System.arraycopy(rest, 0, ranked, head, tail)
        return ranked
    }
}
