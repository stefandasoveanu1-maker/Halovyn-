package app.halovyn.visualizer

object PipFit {
    @JvmStatic fun legal(width: Int, height: Int): Boolean {
        if (width < 1 || height < 1) {
            return false
        }
        var ratio: Float = (width).toFloat() / (height).toFloat()
        return ratio >= 0.4184f && ratio <= 2.39f
    }
    @JvmStatic fun width(smallestDp: Int): Int {
        return if (smallestDp >= 600) 4 else 16
    }
    @JvmStatic fun height(smallestDp: Int): Int {
        return if (smallestDp >= 600) 3 else 9
    }
}
