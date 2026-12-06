package app.halovyn.visualizer

object NativePcm {
    private val LIVE: Boolean
    init {
        var ok: Boolean = false
        try {
            System.loadLibrary("halovyn_pcm")
            ok = true
        } catch (ignored: Throwable) {
        }
        LIVE = ok
    }
    /** Încarcă biblioteca (inițializarea obiectului) și spune dacă e disponibilă. */
    @JvmStatic fun ready(): Boolean {
        return LIVE
    }
    @JvmStatic fun bytes(min: Int, rate: Int, channels: Int, lean: Boolean): Int {
        return bytes(min, rate, channels, lean, false)
    }
    @JvmStatic fun bytes(min: Int, rate: Int, channels: Int, lean: Boolean, wide: Boolean): Int {
        if (LIVE) {
            try {
                return bytesNative(min, rate, channels, lean, wide)
            } catch (ignored: Throwable) {
            }
        }
        return AudioBuffer.bytes(min, rate, channels, lean, wide)
    }
    @JvmStatic fun frames(trackBytes: Int, channels: Int, lean: Boolean): Int {
        if (LIVE) {
            try {
                return framesNative(trackBytes, channels, lean)
            } catch (ignored: Throwable) {
            }
        }
        return PcmChunk.frames(trackBytes, channels, lean)
    }
    @JvmStatic fun of(choice: Int): Float {
        if (LIVE) {
            try {
                return ofNative(choice)
            } catch (ignored: Throwable) {
            }
        }
        return VolumeSteps.of(choice)
    }
    @JvmStatic fun capSpeaker(volume: Float): Float {
        if (LIVE) {
            try {
                return capNative(volume)
            } catch (ignored: Throwable) {
            }
        }
        return VolumeSteps.capSpeaker(volume)
    }
    @JvmStatic fun alsaFrames(periodFrames: Int, periods: Int): Int {
        if (LIVE) {
            try {
                return alsaFramesNative(periodFrames, periods)
            } catch (ignored: Throwable) {
            }
        }
        return AlsaBuf.frames(periodFrames, periods)
    }
    @JvmStatic fun alsaMs(frames: Int, rate: Int): Int {
        if (LIVE) {
            try {
                return alsaMsNative(frames, rate)
            } catch (ignored: Throwable) {
            }
        }
        return AlsaBuf.ms(frames, rate)
    }
    @JvmStatic fun alsaFits(bufferFrames: Int, periodFrames: Int): Boolean {
        if (LIVE) {
            try {
                return alsaFitsNative(bufferFrames, periodFrames)
            } catch (ignored: Throwable) {
            }
        }
        return AlsaBuf.fits(bufferFrames, periodFrames)
    }
    @JvmStatic fun write(volume: Float, duck: Float, sleep: Float, balance: Int, mono: Boolean, out: FloatArray) {
        if (LIVE && out.size >= 2) {
            try {
                if (writeNative(volume, duck, sleep, balance, mono, out)) {
                    return
                }
            } catch (ignored: Throwable) {
            }
        }
        EarGain.write(volume, duck, sleep, balance, mono, out)
    }
    @JvmStatic external fun bytesNative(min: Int, rate: Int, channels: Int, lean: Boolean, wide: Boolean): Int
    @JvmStatic external fun framesNative(trackBytes: Int, channels: Int, lean: Boolean): Int
    @JvmStatic external fun ofNative(choice: Int): Float
    @JvmStatic external fun capNative(volume: Float): Float
    @JvmStatic external fun alsaFramesNative(periodFrames: Int, periods: Int): Int
    @JvmStatic external fun alsaMsNative(frames: Int, rate: Int): Int
    @JvmStatic external fun alsaFitsNative(bufferFrames: Int, periodFrames: Int): Boolean
    @JvmStatic external fun writeNative(volume: Float, duck: Float, sleep: Float, balance: Int, mono: Boolean, out: FloatArray): Boolean
}
