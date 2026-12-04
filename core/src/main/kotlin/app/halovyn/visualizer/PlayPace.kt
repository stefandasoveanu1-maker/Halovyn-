package app.halovyn.visualizer

object PlayPace {
    @JvmStatic fun stepMs(lean: Boolean, outro: Boolean, mix: Boolean, fading: Boolean): Int {
        return stepMs(lean, false, outro, mix, fading)
    }
    @JvmStatic fun stepMs(lean: Boolean, away: Boolean, outro: Boolean, mix: Boolean, fading: Boolean): Int {
        if (outro || mix || fading) {
            return 2000
        }
        if (away) {
            return 8000
        }
        if (lean) {
            return 4000
        }
        return 2000
    }
    @JvmStatic fun placeGap(away: Boolean): Int {
        return if (away) 16000 else 8000
    }
    @JvmStatic fun needClock(outro: Boolean, mix: Boolean): Boolean {
        return outro || mix
    }
    @JvmStatic fun redrawTime(pos: Int, dur: Int, placeIn: String?, lastPos: Int, lastDur: Int, lastPlaceIn: String?): Boolean {
        var place = placeIn
        var lastPlace = lastPlaceIn
        if (pos / 1000 != lastPos / 1000 || dur != lastDur) {
            return true
        }
        if (place == null) {
            place = ""
        }
        if (lastPlace == null) {
            lastPlace = ""
        }
        return !place.equals(lastPlace)
    }
}
