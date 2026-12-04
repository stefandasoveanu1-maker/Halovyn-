package app.halovyn.visualizer

object FramePace {
    @JvmStatic fun meter(wanted: Boolean, active: Boolean, tick: Int): Boolean {
        if (!wanted) {
            return false
        }
        return active || ((tick and 3)) == 0
    }
}
