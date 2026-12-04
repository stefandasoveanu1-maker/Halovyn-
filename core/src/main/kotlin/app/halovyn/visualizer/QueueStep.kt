package app.halovyn.visualizer

object QueueStep {
    @JvmStatic fun after(index: Int, count: Int, repeatIn: Int): Int {
        var repeat = repeatIn
        if (count <= 0 || index < 0 || index >= count) {
            return -1
        }
        if (count > 1 && repeat == 2) {
            repeat = 0
        }
        if (repeat == 2) {
            return index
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
    @JvmStatic fun skip(indexIn: Int, count: Int, direction: Int): Int {
        var index = indexIn
        if (count <= 0) {
            return -1
        }
        if (count == 1) {
            return 0
        }
        if (index < 0 || index >= count) {
            index = 0
        }
        var next: Int = index + (if (direction < 0) -1 else 1)
        if (next < 0) {
            return count - 1
        }
        if (next >= count) {
            return 0
        }
        return next
    }
}
