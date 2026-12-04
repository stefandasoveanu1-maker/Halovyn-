package app.halovyn.visualizer

class PaceMark {
    private var start: Long = 0L
    private var worst: Long = 0L
    private var total: Long = 0L
    private var count: Int = 0
    fun begin(watch: Boolean) {
        start = if (watch) System.nanoTime() else 0L
    }
    fun end(watch: Boolean) {
        if (!watch || start == 0L) {
            return
        }
        var span: Long = System.nanoTime() - start
        if (span < 0L) {
            span = 0L
        }
        if (span > worst) {
            worst = span
        }
        total += span
        count++
        start = 0L
    }
    fun count(): Int {
        return count
    }
    fun avgMs(): Int {
        if (count == 0) {
            return 0
        }
        return ((total / (count).toLong() / 1000000L)).toInt()
    }
    fun worstMs(): Int {
        return ((worst / 1000000L)).toInt()
    }
    fun label(): String {
        if (count == 0) {
            return ""
        }
        return (avgMs()).toString() + "/" + (worstMs()).toString() + " ms"
    }
}
