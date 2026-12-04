package app.halovyn.visualizer

object PcmChunk {
    @JvmStatic fun frames(trackBytes: Int, channels: Int, lean: Boolean): Int {
        var cap: Int = if (lean) 512 else 1024
        var frameBytes: Int = Math.max(1, channels) * 2
        if (trackBytes <= 0) {
            return cap
        }
        var room: Int = Math.max(1, trackBytes / frameBytes)
        return Math.min(cap, room)
    }
}
