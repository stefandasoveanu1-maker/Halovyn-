package app.halovyn.visualizer

object DsdRate {
    @JvmStatic fun prefer(dsd: Int): Int {
        if (dsd > 0 && dsd % 88200 == 0) {
            return 88200
        }
        if (dsd > 0 && dsd % 44100 == 0) {
            return 44100
        }
        return 0
    }
    @JvmStatic fun fallback(dsd: Int, chosen: Int): Int {
        if (chosen == 88200 && dsd % 44100 == 0) {
            return 44100
        }
        return 0
    }
    @JvmStatic fun plays(minBuffer: Int): Boolean {
        return minBuffer > 0
    }
}
