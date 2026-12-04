package app.halovyn.visualizer

object GestureRead {
    const val NONE = 0
    const val NEXT = 1
    const val PREV = 2
    const val UP = 3
    const val DOWN = 4
    @JvmStatic fun fling(dx: Float, dy: Float, min: Float): Int {
        if (Math.abs(dx) < min && Math.abs(dy) < min) {
            return NONE
        }
        if (Math.abs(dx) >= Math.abs(dy)) {
            if (Math.abs(dx) < min) {
                return NONE
            }
            return if (dx < (0).toFloat()) NEXT else PREV
        }
        if (Math.abs(dy) < min) {
            return NONE
        }
        return if (dy < (0).toFloat()) UP else DOWN
    }
    @JvmStatic fun early(dx: Float, dy: Float, min: Float, speed: Float): Int {
        var full: Int = fling(dx, dy, min)
        if (full != NONE) {
            return full
        }
        if (speed < 900f) {
            return NONE
        }
        return fling(dx, dy, min * 0.45f)
    }
}
