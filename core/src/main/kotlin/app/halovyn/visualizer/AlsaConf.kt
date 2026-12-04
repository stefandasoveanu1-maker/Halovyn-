package app.halovyn.visualizer

object AlsaConf {
    const val APPLIED = false
    @JvmStatic fun bufferMs(periodFrames: Int, periods: Int, rate: Int): Int {
        return AlsaBuf.ms(AlsaBuf.frames(periodFrames, periods), rate)
    }
    @JvmStatic fun note(periodFrames: Int, periods: Int, rate: Int): String {
        return "alsaconf neaplicat · " + AlsaBuf.note(periodFrames, periods, rate)
    }
}
