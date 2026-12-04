package app.halovyn.visualizer

object DsdLevel {
    @JvmStatic fun table(step: Int): ShortArray {
        var span: Int = Math.max(1, step)
        var out: ShortArray = ShortArray(span + 1)
        for (i in 0..span) {
            var unit: Float = (i).toFloat() * 2f / (span).toFloat() - 1f
            out[i] = ((unit * 28000f)).toInt().toShort()
        }
        return out
    }
    @JvmStatic fun at(table: ShortArray?, ones: Int): Short {
        if (table == null || table.size == 0) {
            return (0).toShort()
        }
        if (ones <= 0) {
            return table[0]
        }
        if (ones >= table.size) {
            return table[table.size - 1]
        }
        return table[ones]
    }
}
