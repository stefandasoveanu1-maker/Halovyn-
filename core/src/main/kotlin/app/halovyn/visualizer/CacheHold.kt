package app.halovyn.visualizer

object CacheHold {
    @JvmStatic fun drop(miui: Boolean, level: Int): Boolean {
        if (level >= 15) {
            return true
        }
        return miui && level >= 5
    }
    @JvmStatic fun forget() {
        HeapMark.forget()
        BatWatch.forget()
        TextBuf.forget()
    }
}
