package app.halovyn.visualizer

object DozePace {
    @JvmStatic fun hold(playing: Boolean): Boolean {
        return playing
    }
    @JvmStatic fun alarm(): Boolean {
        return false
    }
    @JvmStatic fun holdMs(): Long {
        return 12L * 60L * 60L * 1000L
    }
    @JvmStatic fun day(playing: Boolean, wakesPerHour: Int): String {
        if (!playing) {
            return "pauză: 0 treziri/zi, fără alarmă, fără lacăt"
        }
        var wakes: Int = if (wakesPerHour <= 0) 0 else BackPace.perDay(wakesPerHour)
        return "redare continuă: " + (wakes).toString() + " treziri/zi, lacăt eliberat la pauză, limită " + ((holdMs() / 3600000L)).toString() + " h"
    }
}
