package app.halovyn.visualizer

object DsdBuffer {
    @JvmStatic fun bytes(trackBytes: Int, chunkBytes: Int): Int {
        var chunk: Int = Math.max(1, chunkBytes)
        var budget: Int = Math.max(0, trackBytes)
        if (budget <= chunk) {
            return chunk
        }
        var slots: Int = (budget + chunk - 1) / chunk
        return slots * chunk
    }
    @JvmStatic fun track(min: Int, rate: Int, channels: Int): Int {
        var frame: Int = Math.max(1, channels) * 2
        var wanted: Long = (Math.max(1, rate)).toLong() * (frame).toLong() * 80L / 1000L
        var budget: Long = (Math.max((Math.max(0, min)).toLong(), wanted)).toLong()
        if (budget > (Int.MAX_VALUE).toLong()) {
            budget = (Int.MAX_VALUE).toLong()
        }
        return AudioBuffer.align((budget).toInt(), frame)
    }
}
