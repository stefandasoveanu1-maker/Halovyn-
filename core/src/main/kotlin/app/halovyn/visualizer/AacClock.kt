package app.halovyn.visualizer

object AacClock {
    @JvmStatic fun shown(seekMs: Int, frames: Long, rate: Int, presentationUs: Long): Int {
        if (presentationUs > 0L) {
            var ms: Long = presentationUs / 1000L
            return if (ms > (Int.MAX_VALUE).toLong()) Int.MAX_VALUE else (ms).toInt()
        }
        var base: Int = Math.max(0, seekMs)
        if (rate <= 0 || frames <= 0L) {
            return base
        }
        var add: Long = frames * 1000L / (rate).toLong()
        var sum: Long = (base).toLong() + add
        return if (sum > (Int.MAX_VALUE).toLong()) Int.MAX_VALUE else (sum).toInt()
    }
}
