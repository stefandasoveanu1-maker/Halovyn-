package app.halovyn.visualizer

object VoiceGesture {
    const val NONE = 0
    const val TAP = 1
    const val SKIP = 2
    @JvmStatic fun loud(rms: Double, gate: Int): Boolean {
        return rms >= (gate).toDouble()
    }
    @JvmStatic fun hear(loud: Boolean, wasLoud: Boolean, now: Long, lastBurst: Long, gapMs: Long): Int {
        if (!loud || wasLoud) {
            return NONE
        }
        if (lastBurst > (0).toLong() && now - lastBurst >= (120).toLong() && now - lastBurst <= gapMs) {
            return SKIP
        }
        return TAP
    }
}
