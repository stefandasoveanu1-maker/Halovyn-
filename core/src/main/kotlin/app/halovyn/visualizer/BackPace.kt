package app.halovyn.visualizer

object BackPace {
    @JvmStatic fun wake(playing: Boolean): Boolean {
        return playing
    }
    @JvmStatic fun clock(playing: Boolean): Boolean {
        return playing
    }
    @JvmStatic fun screen(visible: Boolean): Boolean {
        return visible
    }
    @JvmStatic fun lean(visible: Boolean, userLean: Boolean): Boolean {
        return userLean || !visible
    }
    @JvmStatic fun within(wakes: Int, budget: Int): Boolean {
        return wakes >= 0 && budget >= 0 && wakes <= budget
    }
    @JvmStatic fun perDay(perHour: Int): Int {
        if (perHour <= 0) {
            return 0
        }
        var day: Long = (perHour).toLong() * 24L
        return if (day > (Int.MAX_VALUE).toLong()) Int.MAX_VALUE else (day).toInt()
    }
    @JvmStatic fun wakesPerHour(playing: Boolean, lean: Boolean, outro: Boolean, mix: Boolean, fading: Boolean): Int {
        if (!clock(playing)) {
            return 0
        }
        var step: Int = PlayPace.stepMs(lean, outro, mix, fading)
        if (step <= 0) {
            return 0
        }
        return 3600000 / step
    }
    @JvmStatic fun profile(playing: Boolean, visible: Boolean): String {
        if (!playing && !visible) {
            return "pauză și ecran închis: fără ceas, fără desen, fără citire"
        }
        if (playing && !visible) {
            return "redare în fundal: serviciu și ceas, " + ((3600000 / PlayPace.stepMs(false, true, false, false, false))).toString() + " treziri/oră, fără desen"
        }
        if (!playing) {
            return "ecran deschis, pauză: fără serviciu în față, fără ceas"
        }
        return "redare pe ecran: serviciu, ceas, desen"
    }
}
