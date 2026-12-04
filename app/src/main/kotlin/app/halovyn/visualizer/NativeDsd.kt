package app.halovyn.visualizer

object NativeDsd {
    private val LIVE: Boolean
    init {
        var ok: Boolean = false
        try {
            System.loadLibrary("halovyn_dsd")
            ok = true
        } catch (ignored: Throwable) {
        }
        LIVE = ok
    }
    @JvmStatic fun ones(value: Int): Int {
        if (LIVE) {
            try {
                return bitOnesNative(value)
            } catch (ignored: Throwable) {
            }
        }
        return BitCount.ones(value)
    }
    @JvmStatic fun span(data: ByteArray, base: Int, count: Int): Int {
        if (LIVE) {
            try {
                return bitSpanNative(data, base, count)
            } catch (ignored: Throwable) {
            }
        }
        return BitCount.span(data, base, count)
    }
    @JvmStatic fun track(min: Int, rate: Int, channels: Int): Int {
        if (LIVE) {
            try {
                return trackNative(min, rate, channels)
            } catch (ignored: Throwable) {
            }
        }
        return DsdBuffer.track(min, rate, channels)
    }
    @JvmStatic fun bytes(trackBytes: Int, chunkBytes: Int): Int {
        if (LIVE) {
            try {
                return bytesNative(trackBytes, chunkBytes)
            } catch (ignored: Throwable) {
            }
        }
        return DsdBuffer.bytes(trackBytes, chunkBytes)
    }
    @JvmStatic fun fast(bitPos: Long, step: Int): Boolean {
        if (LIVE) {
            try {
                return fastNative(bitPos, step)
            } catch (ignored: Throwable) {
            }
        }
        return DsdSum.fast(bitPos, step)
    }
    @JvmStatic fun sum(group: ByteArray?, groupSize: Int, interleaved: Boolean, channels: Int, channel: Int, block: Int, bitPos: Long, step: Int, blockBits: Long): Int {
        if (LIVE) {
            try {
                return sumNative(group, groupSize, interleaved, channels, channel, block, bitPos, step, blockBits)
            } catch (ignored: Throwable) {
            }
        }
        return DsdSum.ones(group, groupSize, interleaved, channels, channel, block, bitPos, step, blockBits)
    }
    @JvmStatic fun both(group: ByteArray?, groupSize: Int, interleaved: Boolean, block: Int, bitPos: Long, step: Int, blockBits: Long, into: IntArray?): Boolean {
        if (LIVE) {
            try {
                return bothNative(group, groupSize, interleaved, block, bitPos, step, blockBits, into)
            } catch (ignored: Throwable) {
            }
        }
        return DsdSum.both(group, groupSize, interleaved, block, bitPos, step, blockBits, into)
    }
    @JvmStatic external fun bitOnesNative(value: Int): Int
    @JvmStatic external fun bitSpanNative(data: ByteArray, base: Int, count: Int): Int
    @JvmStatic external fun trackNative(min: Int, rate: Int, channels: Int): Int
    @JvmStatic external fun bytesNative(trackBytes: Int, chunkBytes: Int): Int
    @JvmStatic external fun fastNative(bitPos: Long, step: Int): Boolean
    @JvmStatic external fun sumNative(group: ByteArray?, groupSize: Int, interleaved: Boolean, channels: Int, channel: Int, block: Int, bitPos: Long, step: Int, blockBits: Long): Int
    @JvmStatic external fun bothNative(group: ByteArray?, groupSize: Int, interleaved: Boolean, block: Int, bitPos: Long, step: Int, blockBits: Long, into: IntArray?): Boolean
}
