package app.halovyn.visualizer

object NativePace {
    @JvmStatic fun captureSize(small: Int, large: Int): Int {
        if (small <= 0) {
            return Math.max(0, large)
        }
        if (large <= 0) {
            return small
        }
        return Math.min(small, large)
    }
    @JvmStatic fun line(): String {
        return "captura nativă mereu mărimea mică; heap-ul Java ține numele doar cu ecranul deschis"
    }
}
