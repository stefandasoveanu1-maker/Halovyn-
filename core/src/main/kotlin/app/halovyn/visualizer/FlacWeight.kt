package app.halovyn.visualizer

object FlacWeight {
    @JvmStatic fun flac(name: String?): Boolean {
        if (name == null) {
            return false
        }
        var dot: Int = name.lastIndexOf('.')
        if (dot < 0 || dot >= name.length - 1) {
            return false
        }
        var span: Int = name.length - dot - 1
        if (span != 4) {
            return false
        }
        return name.regionMatches(dot + 1, "flac", 0, 4, ignoreCase = true)
    }
    @JvmStatic fun sampleBytes(bits: Int): Int {
        if (bits >= 32) {
            return 4
        }
        if (bits >= 24) {
            return 3
        }
        return 2
    }
    @JvmStatic fun stageBytes(frames: Int, channels: Int, bits: Int): Int {
        return Math.max(0, frames) * Math.max(1, channels) * sampleBytes(bits)
    }
    @JvmStatic fun holdMs(frames: Int, rate: Int): Int {
        if (frames <= 0 || rate <= 0) {
            return 0
        }
        return frames * 1000 / Math.max(1, rate)
    }
    @JvmStatic fun trackMs(rate: Int, channels: Int, bits: Int): Int {
        var budget: Int = Math.max(1, rate) * Math.max(1, channels)
        var frame: Int = Math.max(1, channels) * sampleBytes(bits)
        return budget / frame * 1000 / Math.max(1, rate)
    }
    @JvmStatic fun note(rate: Int, channels: Int, bits: Int): String {
        var speed: Int = if (rate > 0) rate else 44100
        var wide: Int = if (bits >= 24) bits else 16
        var budget: Int = Math.max(1, speed) * Math.max(1, channels)
        var frames: Int = PcmChunk.frames(budget, channels, false)
        return (wide).toString() + " bit · " + (trackMs(speed, channels, wide)).toString() + " ms · pcm " + (holdMs(frames, speed)).toString() + " ms"
    }
}
