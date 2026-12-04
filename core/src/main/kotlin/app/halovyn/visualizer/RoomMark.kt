package app.halovyn.visualizer

object RoomMark {
    const val NONE = 0
    const val OFF = 1
    const val ON = 2
    const val BLOCKED = 3
    @JvmStatic fun state(sdk: Boolean, available: Boolean, enabled: Boolean): Int {
        return state(sdk, available, enabled, true)
    }
    @JvmStatic fun state(sdk: Boolean, available: Boolean, enabled: Boolean, fits: Boolean): Int {
        if (!sdk || !available) {
            return NONE
        }
        if (!fits) {
            return BLOCKED
        }
        return if (enabled) ON else OFF
    }
}
