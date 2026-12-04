package app.halovyn.visualizer

object EndQueue {
    const val STAY = 0
    const val REWIND = 1
    const val AGAIN = 2
    @JvmStatic fun action(again: Boolean, rewind: Boolean, count: Int): Int {
        if (again && count > 1) {
            return AGAIN
        }
        if (rewind && count > 0) {
            return REWIND
        }
        return STAY
    }
}
