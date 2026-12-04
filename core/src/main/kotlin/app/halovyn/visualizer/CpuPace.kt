package app.halovyn.visualizer

object CpuPace {
    @JvmStatic fun workMs(atMhz: Int, fromMhz: Int, fromMs: Int): Int {
        if (atMhz <= 0 || fromMhz <= 0 || fromMs <= 0) {
            return 0
        }
        return fromMs * fromMhz / atMhz
    }
    @JvmStatic fun savedMs(atMhz: Int, fromMhz: Int, fromMs: Int): Int {
        return Math.max(0, fromMs - workMs(atMhz, fromMhz, fromMs))
    }
    @JvmStatic fun note(bufferMs: Int, fromMhz: Int, toMhz: Int, fromMs: Int): String {
        return "ceas " + (fromMhz).toString() + "→" + (toMhz).toString() + " · lucru " + (fromMs).toString() + "→" + (workMs(toMhz, fromMhz, fromMs)).toString() + " ms · pistă " + (Math.max(0, bufferMs)).toString() + " ms"
    }
}
