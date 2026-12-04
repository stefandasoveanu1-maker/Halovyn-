package app.halovyn.visualizer

object PcmWeight {
    @JvmStatic fun bytes(samples: Int): Int {
        return Math.max(0, samples) * 2
    }
    @JvmStatic fun holdMs(samples: Int, channels: Int, rate: Int): Int {
        var frame: Int = Math.max(1, channels)
        var speed: Int = Math.max(1, rate)
        if (samples <= 0) {
            return 0
        }
        return samples / frame * 1000 / speed
    }
    @JvmStatic fun trackMs(trackBytes: Int, channels: Int, rate: Int): Int {
        var frame: Int = Math.max(1, channels) * 2
        var speed: Int = Math.max(1, rate)
        if (trackBytes <= 0) {
            return 0
        }
        return trackBytes / frame * 1000 / speed
    }
    @JvmStatic fun note(rate: Int, channels: Int, stagedSamples: Int, trackBytes: Int, lean: Boolean): String {
        var head: String = if (lean) "strâns " else "stabil "
        var body: String = head + (trackMs(trackBytes, channels, rate)).toString() + " ms"
        var held: Int = holdMs(stagedSamples, channels, rate)
        return if (held > 0) body + " · pcm " + (held).toString() + " ms" else body
    }
}
