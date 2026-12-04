package app.halovyn.visualizer

object AudioBuffer {
    @JvmStatic fun deviceMin(reported: Int): Int {
        return if (reported > 0) reported else 0
    }
    @JvmStatic fun bytes(min: Int, rate: Int, channels: Int, lean: Boolean): Int {
        return bytes(min, rate, channels, lean, false)
    }
    @JvmStatic fun bytes(min: Int, rate: Int, channels: Int, lean: Boolean, wide: Boolean): Int {
        var channelsSafe: Int = Math.max(1, channels)
        var wanted: Int = if (wide) Math.max(1, rate) * channelsSafe else Math.max(1, rate) * channelsSafe * 2 / 5
        var stable: Int = Math.max(min, wanted)
        var budget: Int = stable
        if (lean) {
            var floor: Int = Math.max(min, 1024)
            var tight: Int = floor * 2
            budget = if (tight < stable) tight else stable
        }
        return align(budget, Math.max(1, channels) * 2)
    }
    @JvmStatic fun align(bytes: Int, frame: Int): Int {
        var size: Int = Math.max(0, bytes)
        var unit: Int = Math.max(1, frame)
        var over: Int = size % unit
        if (over == 0) {
            return size
        }
        return size + (unit - over)
    }
}
