package app.halovyn.visualizer

object DopMark {
    @JvmStatic fun rate(dsd: Int): Int {
        if (dsd <= 0 || ((dsd and 15)) != 0) {
            return 0
        }
        return dsd / 16
    }
    @JvmStatic fun marker(frame: Int): Int {
        return if (((frame and 1)) == 0) 0x05 else 0xFA
    }
    @JvmStatic fun pack(mark: Int, bits: Int): Int {
        return (((((mark and 255)) shl 16)) or ((bits and 0xFFFF)))
    }
    @JvmStatic fun sent(): Boolean {
        return false
    }
}
