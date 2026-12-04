package app.halovyn.visualizer

object DriverFit {
    @JvmStatic fun kept(frames: Int, channels: Int): Int {
        if (frames <= 0 || channels <= 0) {
            return 0
        }
        var bytes: Long = (frames).toLong() * (channels).toLong() * 2L
        return if (bytes > (Int.MAX_VALUE).toLong()) Int.MAX_VALUE else (bytes).toInt()
    }
    @JvmStatic fun holds(minBytes: Int, keptBytes: Int): Boolean {
        return holds(minBytes, keptBytes, 1)
    }
    @JvmStatic fun holds(minBytes: Int, keptBytes: Int, frameBytes: Int): Boolean {
        if (keptBytes <= 0 || minBytes <= 0) {
            return true
        }
        var slack: Int = Math.max(1, frameBytes)
        return (keptBytes).toLong() + (slack).toLong() >= (minBytes).toLong()
    }
}
