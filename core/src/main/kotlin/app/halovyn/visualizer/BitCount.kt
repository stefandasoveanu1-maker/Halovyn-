package app.halovyn.visualizer

object BitCount {
    private val ONES = IntArray(256)
    init {
        for (i in 0 until 256) {
            var n: Int = i
            var count: Int = 0
            while (n != 0) {
                count += (n and 1)
                n = (n shr 1)
            }
            ONES[i] = count
        }
    }
    @JvmStatic fun ones(value: Int): Int {
        return ONES[(value and 255)]
    }
    @JvmStatic fun span(data: ByteArray, base: Int, count: Int): Int {
        var ones: Int = 0
        var i: Int = 0
        while (i + 8 <= count) {
            var at: Int = base + i
            var word: Long = ((((((((((data[at]).toLong() and 255L)) or (((((data[at + 1]).toLong() and 255L)) shl 8))) or (((((data[at + 2]).toLong() and 255L)) shl 16))) or (((((data[at + 3]).toLong() and 255L)) shl 24))) or (((((data[at + 4]).toLong() and 255L)) shl 32))) or (((((data[at + 5]).toLong() and 255L)) shl 40))) or (((((data[at + 6]).toLong() and 255L)) shl 48))) or (((((data[at + 7]).toLong() and 255L)) shl 56)))
            ones += java.lang.Long.bitCount(word)
            i += 8
        }
        while (i < count) {
            ones += ones((data[base + i]).toInt())
            i++
        }
        return ones
    }
}
