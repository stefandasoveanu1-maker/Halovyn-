package app.halovyn.visualizer

object TrackLag {
    @JvmStatic fun fullMs(trackBytes: Int, channels: Int, rate: Int): Int {
        return PcmWeight.trackMs(trackBytes, channels, rate)
    }
    @JvmStatic fun openMs(frames: Int, rate: Int): Int {
        if (frames <= 0 || rate <= 0) {
            return 0
        }
        return frames * 1000 / rate
    }
    @JvmStatic fun note(trackBytes: Int, channels: Int, rate: Int, frames: Int): String {
        return "pistă " + (fullMs(trackBytes, channels, rate)).toString() + " ms · start " + (openMs(frames, rate)).toString() + " ms"
    }
}
