package app.halovyn.visualizer

object AlsaBuf {
    @JvmStatic fun frames(periodFrames: Int, periods: Int): Int {
        if (periodFrames <= 0 || periods <= 0) {
            return 0
        }
        return periodFrames * periods
    }
    @JvmStatic fun ms(frames: Int, rate: Int): Int {
        if (frames <= 0 || rate <= 0) {
            return 0
        }
        return frames * 1000 / rate
    }
    @JvmStatic fun fits(bufferFrames: Int, periodFrames: Int): Boolean {
        return periodFrames > 0 && bufferFrames > 0 && bufferFrames % periodFrames == 0
    }
    @JvmStatic fun note(periodFrames: Int, periods: Int, rate: Int): String {
        var buffer: Int = frames(periodFrames, periods)
        return "ALSA " + (periods).toString() + "×" + (periodFrames).toString() + " · " + (ms(buffer, rate)).toString() + " ms"
    }
}
