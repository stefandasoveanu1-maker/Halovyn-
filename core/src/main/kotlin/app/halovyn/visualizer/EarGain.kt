package app.halovyn.visualizer

object EarGain {
    @JvmStatic fun write(volume: Float, duck: Float, sleep: Float, balance: Int, mono: Boolean, out: FloatArray) {
        var level: Float = clamp(volume) * clamp(duck) * clamp(sleep)
        var left: Float = level
        var right: Float = level
        var pan: Int = Math.max(-100, Math.min(100, balance))
        if (pan > 0) {
            left = level * ((100 - pan)).toFloat() / 100f
        } else if (pan < 0) {
    right = level * ((100 + pan)).toFloat() / 100f
}
        ChannelMix.write(left, right, mono, out)
    }
    @JvmStatic private fun clamp(value: Float): Float {
        if (value < 0f) {
            return 0f
        }
        if (value > 1f) {
            return 1f
        }
        return value
    }
}
