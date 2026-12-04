package app.halovyn.visualizer

object DriverMs {
    @JvmStatic fun of(bytes: Int, channels: Int, rate: Int): Int {
        var frame: Int = Math.max(1, channels) * 2
        if (bytes <= 0 || rate <= 0) {
            return 0
        }
        return bytes * 1000 / (frame * rate)
    }
}
