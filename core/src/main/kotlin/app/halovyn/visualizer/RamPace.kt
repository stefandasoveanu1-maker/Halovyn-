package app.halovyn.visualizer

object RamPace {
    @JvmStatic fun budget(memoryClassMb: Int): Int {
        return if (memoryClassMb <= 0) 256 else memoryClassMb
    }
    @JvmStatic fun detail(stored: Int, memoryClassMb: Int, miui: Boolean): Int {
        var safe: Int = if (stored < 0 || stored > 2) 1 else stored
        var heap: Int = budget(memoryClassMb)
        if (heap < 192) {
            return Math.min(safe, 0)
        }
        if (miui && heap <= 256 && safe == 2) {
            return 1
        }
        return safe
    }
    @JvmStatic fun drawMs(active: Boolean, saver: Boolean, miui: Boolean, memoryClassMb: Int): Int {
        return drawMs(active, saver, miui, memoryClassMb, 100, true)
    }
    @JvmStatic fun drawMs(active: Boolean, saver: Boolean, miui: Boolean, memoryClassMb: Int, percent: Int, charging: Boolean): Int {
        var base: Int = MiuiGuard.drawMs(active, saver, miui)
        if (active && budget(memoryClassMb) <= 192) {
            base = Math.max(base, 48)
        }
        if (BatteryPace.spare(miui, percent, charging) && active) {
            base = Math.max(base, 48)
        }
        return base
    }
    @JvmStatic fun leanCache(memoryClassMb: Int, miui: Boolean): Boolean {
        return miui || budget(memoryClassMb) <= 256
    }
    @JvmStatic fun keepNames(visible: Boolean): Boolean {
        return visible
    }
    @JvmStatic fun note(visible: Boolean): String {
        return if (visible) "ecran deschis, lista ține numele" else "ecran închis, lista eliberată"
    }
}
