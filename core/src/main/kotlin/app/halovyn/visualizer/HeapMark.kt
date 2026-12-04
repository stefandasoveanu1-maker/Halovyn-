package app.halovyn.visualizer

object HeapMark {
    @JvmStatic fun usedBytes(total: Long, free: Long): Long {
        if (total <= (0).toLong() || free < (0).toLong() || free > total) {
            return (0).toLong()
        }
        return total - free
    }
    @JvmStatic fun mega(bytes: Long): Long {
        if (bytes <= (0).toLong()) {
            return (0).toLong()
        }
        return (bytes shr 20)
    }
    private var seenUsed = Long.MIN_VALUE
    private var seenMax: Long = 0L
    private var seenPeak: Long = 0L
    private var seenNative: Long = 0L
    private var seenFreed: Long = 0L
    private var seenText: String? = null
    private var seenLineUsed = Long.MIN_VALUE
    private var seenLineMax: Long = 0L
    private var seenLine: String? = null
    @JvmStatic fun forget() {
        seenUsed = Long.MIN_VALUE
        seenLineUsed = Long.MIN_VALUE
        seenText = null
        seenLine = null
    }
    @JvmStatic fun line(used: Long, max: Long): String {
        var usedMb: Long = mega(used)
        var maxMb: Long = mega(max)
        if (seenLine != null && usedMb == seenLineUsed && maxMb == seenLineMax) {
            return seenLine!!
        }
        var buf: StringBuilder = TextBuf.clear()
        TextBuf.put(buf, usedMb)
        buf.append('/')
        TextBuf.put(buf, maxMb)
        buf.append(" MB")
        seenLineUsed = usedMb
        seenLineMax = maxMb
        seenLine = buf.toString()
        return seenLine!!
    }
    @JvmStatic fun freed(before: Long, after: Long): Long {
        if (before <= 0L || after < 0L || after >= before) {
            return 0L
        }
        return before - after
    }
    @JvmStatic fun moved(usedMb: Long, maxMb: Long, peakMb: Long, nativeMb: Long, freedMb: Long, prevUsed: Long, prevMax: Long, prevPeak: Long, prevNative: Long, prevFreed: Long): Boolean {
        return usedMb != prevUsed || maxMb != prevMax || peakMb != prevPeak || nativeMb != prevNative || freedMb != prevFreed
    }
    @JvmStatic fun profile(used: Long, max: Long, peak: Long, nativeBytes: Long, freed: Long): String {
        var usedMb: Long = mega(used)
        var maxMb: Long = mega(max)
        var peakMb: Long = mega(peak)
        var nativeMb: Long = mega(nativeBytes)
        var freedMb: Long = mega(freed)
        if (seenText != null && usedMb == seenUsed && maxMb == seenMax && peakMb == seenPeak && nativeMb == seenNative && freedMb == seenFreed) {
            return seenText!!
        }
        var buf: StringBuilder = TextBuf.clear()
        TextBuf.put(buf, usedMb)
        buf.append('/')
        TextBuf.put(buf, maxMb)
        buf.append(" MB")
        if (peakMb > usedMb) {
            buf.append(" \u00b7 peak ")
            TextBuf.put(buf, peakMb)
        }
        if (nativeMb > 0L) {
            buf.append(" \u00b7 native ")
            TextBuf.put(buf, nativeMb)
        }
        if (freedMb > 0L) {
            buf.append(" \u00b7 freed ")
            TextBuf.put(buf, freedMb)
        }
        seenUsed = usedMb
        seenMax = maxMb
        seenPeak = peakMb
        seenNative = nativeMb
        seenFreed = freedMb
        seenText = buf.toString()
        return seenText!!
    }
}
