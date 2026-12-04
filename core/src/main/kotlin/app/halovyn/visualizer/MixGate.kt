package app.halovyn.visualizer

object MixGate {
    @JvmStatic fun start(leftMs: Int, windowMs: Int): Boolean {
        if (windowMs < 500 || leftMs < 250) {
            return false
        }
        return leftMs <= windowMs
    }
    @JvmStatic fun next(index: Int, count: Int, repeat: Int): Int {
        if (count <= 0 || index < 0 || index >= count) {
            return -1
        }
        if (repeat == 2) {
            return index
        }
        if (count == 1) {
            return if (repeat == 0) -1 else 0
        }
        var next: Int = index + 1
        if (next < count) {
            return next
        }
        if (repeat == 1) {
            return 0
        }
        return -1
    }
}
