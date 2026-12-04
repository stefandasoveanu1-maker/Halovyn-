package app.halovyn.visualizer

object ChannelMix {
    @JvmStatic fun write(left: Float, right: Float, mono: Boolean, out: FloatArray?) {
        if (out == null || out.size < 2) {
            return
        }
        if (!mono) {
            out[0] = left
            out[1] = right
            return
        }
        var mid: Float = (left + right) * 0.5f
        out[0] = mid
        out[1] = mid
    }
    @JvmStatic fun pair(left: Float, right: Float, mono: Boolean): FloatArray {
        var out: FloatArray = FloatArray(2)
        write(left, right, mono, out)
        return out
    }
}
