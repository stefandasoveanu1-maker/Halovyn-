package app.halovyn.visualizer

object TextBuf {
    private val BUF = StringBuilder(48)
    @JvmStatic fun clear(): StringBuilder {
        BUF.setLength(0)
        return BUF
    }
    @JvmStatic fun forget() {
        BUF.setLength(0)
        BUF.trimToSize()
    }
    @JvmStatic fun put(buf: StringBuilder, valueIn: Long) {
        var value = valueIn
        if (value == 0L) {
            buf.append('0')
            return
        }
        if (value < 0L) {
            buf.append('-')
            if (value == Long.MIN_VALUE) {
                buf.append("9223372036854775808")
                return
            }
            value = -value
        }
        var start: Int = buf.length
        while (value > 0L) {
            buf.append(((('0').code.toLong() + (value % 10L))).toInt().toChar())
            value /= 10L
        }
        var end: Int = buf.length - 1
        while (start < end) {
            var left: Char = buf[start]
            buf.setCharAt(start, buf[end])
            buf.setCharAt(end, left)
            start++
            end--
        }
    }
}
