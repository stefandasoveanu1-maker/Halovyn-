package app.halovyn.visualizer

object AndroidCpu {
    val AUDIO_NICE = -16
    const val APP_NICE = 0
    @JvmStatic fun helps(cpuBusy: Boolean): Boolean {
        return cpuBusy
    }
    @JvmStatic fun note(): String {
        return "fir audio " + (AUDIO_NICE).toString() + " · pistă neschimbată"
    }
}
