package app.halovyn.visualizer

object MotionPace {
    const val SLIDE = 0
    const val FADE = 1
    const val RISE = 2
    val LINEAR = floatArrayOf(0f, 0f, 1f, 1f)
    val STANDARD = floatArrayOf(0.2f, 0f, 0f, 1f)
    val ENTER = floatArrayOf(0f, 0f, 0f, 1f)
    val EXIT = floatArrayOf(0.3f, 0f, 1f, 1f)
    val EMPH_ENTER = floatArrayOf(0.05f, 0.7f, 0.1f, 1f)
    val EMPH_EXIT = floatArrayOf(0.3f, 0f, 0.8f, 0.15f)
    val LEGACY = floatArrayOf(0.4f, 0f, 0.2f, 1f)
    @JvmStatic fun kind(stored: Int): Int {
        return if (stored < SLIDE || stored > RISE) SLIDE else stored
    }
    @JvmStatic fun enterMs(kind: Int): Int {
        var safe: Int = kind(kind)
        if (safe == FADE) {
            return 200
        }
        if (safe == RISE) {
            return 300
        }
        return 250
    }
    @JvmStatic fun exitMs(kind: Int): Int {
        var safe: Int = kind(kind)
        if (safe == FADE) {
            return 200
        }
        if (safe == RISE) {
            return 300
        }
        return 200
    }
    @JvmStatic fun curve(kind: Int, enter: Boolean): FloatArray {
        var safe: Int = kind(kind)
        var source: FloatArray = LINEAR
        if (safe == RISE) {
            source = STANDARD
        } else if (safe != FADE) {
    source = if (enter) ENTER else EXIT
}
        return floatArrayOf(source[0], source[1], source[2], source[3])
    }
    @JvmStatic fun token(kind: Int, enter: Boolean): String {
        var safe: Int = kind(kind)
        if (safe == FADE) {
            return "linear"
        }
        if (safe == RISE) {
            return "standard"
        }
        return if (enter) "standard.decelerate" else "standard.accelerate"
    }
    @JvmStatic fun css(curve: FloatArray?): String {
        var safe: FloatArray = four(curve)
        return "cubic-bezier(" + num(safe[0]) + ", " + num(safe[1]) + ", " + num(safe[2]) + ", " + num(safe[3]) + ")"
    }
    @JvmStatic fun at(curve: FloatArray?, x: Float): Float {
        var safe: FloatArray = four(curve)
        if (x <= 0f) {
            return 0f
        }
        if (x >= 1f) {
            return 1f
        }
        var t: Float = x
        for (i in 0 until 8) {
            var guess: Float = axis(t, safe[0], safe[2])
            var slope: Float = slope(t, safe[0], safe[2])
            if (Math.abs(slope) < 0.00001f) {
                break
            }
            t -= (guess - x) / slope
            if (t < 0f) {
                t = 0f
            }
            if (t > 1f) {
                t = 1f
            }
        }
        return axis(t, safe[1], safe[3])
    }
    @JvmStatic fun percent(curve: FloatArray?): Int {
        return Math.round(at(curve, 0.5f) * 100f)
    }
    @JvmStatic private fun four(curve: FloatArray?): FloatArray {
        if (curve != null && curve.size >= 4) {
            return curve
        }
        return LINEAR
    }
    @JvmStatic private fun axis(t: Float, c1: Float, c2: Float): Float {
        var u: Float = 1f - t
        return 3f * u * u * t * c1 + 3f * u * t * t * c2 + t * t * t
    }
    @JvmStatic private fun slope(t: Float, c1: Float, c2: Float): Float {
        var u: Float = 1f - t
        return 3f * u * u * c1 + 6f * u * t * (c2 - c1) + 3f * t * t * (1f - c2)
    }
    @JvmStatic private fun num(value: Float): String {
        if (value == 0f || value == 1f) {
            return if (value == 0f) "0" else "1"
        }
        return java.lang.Float.toString(Math.round(value * 100f) / 100f)
    }
}
