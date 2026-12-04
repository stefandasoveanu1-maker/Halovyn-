package app.halovyn.visualizer

object NativeMix {
    private val LIVE: Boolean
    private val PAIR = FloatArray(2)
    init {
        var ok: Boolean = false
        try {
            System.loadLibrary("halovyn")
            ok = true
        } catch (ignored: Throwable) {
        }
        LIVE = ok
    }
    @JvmStatic fun fill(t: Float, out: FloatArray?): Boolean {
        if (!LIVE || out == null || out.size < 2) {
            return false
        }
        try {
            var packed: Long = gainsPacked(t)
            out[0] = java.lang.Float.intBitsToFloat((packed).toInt())
            out[1] = java.lang.Float.intBitsToFloat((((packed ushr 32))).toInt())
            return out[0] >= 0f && out[1] >= 0f
        } catch (ignored: Throwable) {
            return false
        }
    }
    @JvmStatic fun pair(): FloatArray {
        return PAIR
    }
    @JvmStatic external fun gainsPacked(t: Float): Long
}
