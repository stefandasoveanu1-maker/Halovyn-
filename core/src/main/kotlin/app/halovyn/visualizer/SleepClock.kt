package app.halovyn.visualizer

object SleepClock {
    @JvmStatic fun until(nowElapsed: Long, minutes: Int): Long {
        if (minutes <= 0) {
            return 0L
        }
        var start: Long = if (nowElapsed < 0L) 0L else nowElapsed
        return start + (minutes).toLong() * 60000L
    }
    @JvmStatic fun due(until: Long, nowElapsed: Long): Boolean {
        return until > 0L && nowElapsed >= until
    }
    @JvmStatic fun fading(until: Long, nowElapsed: Long, quiet: Boolean): Boolean {
        return quiet && until > 0L && until - nowElapsed < 20000L
    }
    @JvmStatic fun gain(until: Long, nowElapsed: Long, quiet: Boolean): Float {
        if (!fading(until, nowElapsed, quiet)) {
            return 1.0f
        }
        var left: Long = until - nowElapsed
        return Math.max(0.15f, (left).toFloat() / 20000.0f)
    }
    @JvmStatic fun minutesLeft(until: Long, nowElapsed: Long): Int {
        if (until <= 0L) {
            return 0
        }
        var left: Long = until - nowElapsed
        if (left <= 0L) {
            return 0
        }
        return (((left + 59999L) / 60000L)).toInt()
    }
}
