package app.halovyn.visualizer

object DacPath {
    const val PHONE = 0
    const val USB = 1
    const val BT = 2
    @JvmStatic fun kind(type: Int): Int {
        if (type == 8 || type == 7 || type == 26 || type == 27) {
            return BT
        }
        if (type == 11 || type == 22) {
            return USB
        }
        return PHONE
    }
}
