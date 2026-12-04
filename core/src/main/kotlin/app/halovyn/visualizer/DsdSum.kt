package app.halovyn.visualizer

object DsdSum {
    @JvmStatic fun fast(bitPos: Long, step: Int): Boolean {
        return step > 0 && ((step and 7)) == 0 && ((bitPos and 7L)) == 0L
    }
    @JvmStatic fun ones(group: ByteArray?, groupSize: Int, interleaved: Boolean, channels: Int, channel: Int, block: Int, bitPos: Long, step: Int, blockBits: Long): Int {
        if (!fast(bitPos, step) || group == null || channels < 1 || blockBits <= (0).toLong()) {
            return -1
        }
        var end: Long = bitPos + (step).toLong()
        var blockIndex: Long = bitPos / blockBits
        if (end > (blockIndex + 1L) * blockBits) {
            return -1
        }
        var count: Int = (step shr 3)
        var byteStart: Int = ((((bitPos % blockBits) shr 3))).toInt()
        var ones: Int = 0
        if (!interleaved) {
            var base: Int = channel * block + byteStart
            if (base < 0 || base + count > groupSize) {
                return -1
            }
            return BitCount.span(group!!, base, count)
        }
        var base: Int = byteStart * channels + channel
        if (count > 0) {
            var last: Int = base + (count - 1) * channels
            if (base < 0 || last >= groupSize) {
                return -1
            }
        }
        for (i in 0 until count) {
            ones += BitCount.ones((group[base + i * channels]).toInt())
        }
        return ones
    }
    @JvmStatic fun both(group: ByteArray?, groupSize: Int, interleaved: Boolean, block: Int, bitPos: Long, step: Int, blockBits: Long, into: IntArray?): Boolean {
        if (into == null || into.size < 2 || !fast(bitPos, step) || group == null || blockBits <= (0).toLong()) {
            return false
        }
        var end: Long = bitPos + (step).toLong()
        var blockIndex: Long = bitPos / blockBits
        if (end > (blockIndex + 1L) * blockBits) {
            return false
        }
        var count: Int = (step shr 3)
        var byteStart: Int = ((((bitPos % blockBits) shr 3))).toInt()
        var left: Int = 0
        var right: Int = 0
        if (!interleaved) {
            var baseLeft: Int = byteStart
            var baseRight: Int = block + byteStart
            if (baseLeft < 0 || count > 0 && baseRight + count > groupSize) {
                return false
            }
            left = BitCount.span(group!!, baseLeft, count)
            right = BitCount.span(group!!, baseRight, count)
        } else {
            var base: Int = byteStart * 2
            if (count > 0) {
                var last: Int = base + (count - 1) * 2 + 1
                if (base < 0 || last >= groupSize) {
                    return false
                }
            }
            for (i in 0 until count) {
                var at: Int = base + i * 2
                left += BitCount.ones((group[at]).toInt())
                right += BitCount.ones((group[at + 1]).toInt())
            }
        }
        into[0] = left
        into[1] = right
        return true
    }
    @JvmStatic fun note(step: Int): String {
        var slow: Int = Math.max(0, step)
        var quick: Int = if (fast(0L, step)) (step shr 3) else slow
        return "bit " + (slow).toString() + " · octet " + (quick).toString()
    }
}
