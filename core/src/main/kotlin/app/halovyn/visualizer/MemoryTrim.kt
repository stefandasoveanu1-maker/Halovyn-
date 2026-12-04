package app.halovyn.visualizer

object MemoryTrim {
    @JvmStatic fun dropUndo(level: Int): Boolean {
        return level >= 10
    }
    @JvmStatic fun dropCache(level: Int): Boolean {
        return level >= 15
    }
    @JvmStatic fun dropIdleBuffers(level: Int, playing: Boolean): Boolean {
        return level >= 15 && !playing
    }
    @JvmStatic fun dropVisualizer(level: Int, playing: Boolean): Boolean {
        return level >= 20 && !playing
    }
    @JvmStatic fun historyKeep(level: Int, size: Int): Int {
        if (level >= 40 && size > 12) {
            return 12
        }
        return size
    }
}
