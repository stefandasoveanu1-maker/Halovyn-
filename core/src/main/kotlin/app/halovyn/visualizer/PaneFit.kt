package app.halovyn.visualizer

object PaneFit {
    @JvmStatic fun column(widthDp: Int, heightDp: Int): Boolean {
        return widthDp >= 600 && widthDp > heightDp * 12 / 10
    }
    @JvmStatic fun columnDp(): Int {
        return 480
    }
    @JvmStatic fun widthPx(windowPx: Int, density: Float, column: Boolean): Int {
        if (!column || windowPx <= 0) {
            return Math.max(0, windowPx)
        }
        var cap: Int = Math.round((columnDp()).toFloat() * Math.max(density, 1f))
        return Math.min(windowPx, Math.max(1, cap))
    }
}
