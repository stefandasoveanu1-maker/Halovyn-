package app.halovyn.visualizer

object GcPace {
    @JvmStatic fun once(playing: Boolean, miui: Boolean, level: Int): Boolean {
        return due(playing, miui, level, 1L, 0L)
    }
    @JvmStatic fun due(playing: Boolean, miui: Boolean, level: Int, now: Long, last: Long): Boolean {
        if (playing) {
            return false
        }
        if (level < (if (miui) 10 else 15)) {
            return false
        }
        var wait: Long = if (miui) 20000L else 60000L
        return last <= 0L || now - last >= wait
    }
    @JvmStatic fun heavy(used: Long, max: Long): Boolean {
        if (max <= 0L || used <= 0L) {
            return false
        }
        return used * 100L / max >= 70L
    }
    @JvmStatic fun collect(playing: Boolean, miui: Boolean, level: Int, now: Long, last: Long, used: Long, max: Long): Boolean {
        if (!due(playing, miui, level, now, last)) {
            return false
        }
        if (level >= 40) {
            return true
        }
        return heavy(used, max)
    }
    @JvmStatic fun worth(freedBytes: Long, used: Long, lastUsed: Long, level: Int): Boolean {
        if (level >= 40) {
            return true
        }
        if (freedBytes < 0L) {
            return true
        }
        if (lastUsed > 0L && used > lastUsed + ((4L shl 20))) {
            return true
        }
        return freedBytes >= ((1L shl 20))
    }
}
