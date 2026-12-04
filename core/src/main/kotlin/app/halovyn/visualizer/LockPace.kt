package app.halovyn.visualizer

object LockPace {
    @JvmStatic fun kind(): Int {
        return 1
    }
    @JvmStatic fun screen(): Boolean {
        return false
    }
    @JvmStatic fun gps(): Boolean {
        return false
    }
    @JvmStatic fun gpsMilliAmps(): Int {
        return if (gps()) 25 else 0
    }
    @JvmStatic fun line(): String {
        return "parțial halovyn:playback, ecranul se stinge, GPS " + (gpsMilliAmps()).toString() + " mA"
    }
    @JvmStatic fun place(): String {
        return "fără ACCESS_FINE_LOCATION, fără ACCESS_COARSE_LOCATION, fără ACCESS_BACKGROUND_LOCATION, GPS " + (gpsMilliAmps()).toString() + " mA"
    }
}
