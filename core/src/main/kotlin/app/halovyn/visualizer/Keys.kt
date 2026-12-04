package app.halovyn.visualizer

object Keys {
    @JvmStatic fun step(row: IntArray?, from: Int, direction: Int): Int {
        if (row == null || direction == 0) {
            return from
        }
        for (i in 0 until row.size) {
            if (row[i] != from) {
                continue
            }
            var next: Int = i + direction
            if (next < 0 || next >= row.size) {
                return from
            }
            return row[next]
        }
        return from
    }
}
