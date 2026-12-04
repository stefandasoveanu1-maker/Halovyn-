package app.halovyn.visualizer

object BatteryPace {
    @JvmStatic fun percent(level: Int, scale: Int): Int {
        if (level < 0 || scale <= 0) {
            return 100
        }
        return Math.max(0, Math.min(100, level * 100 / scale))
    }
    @JvmStatic fun stride(percent: Int, charging: Boolean): Int {
        if (charging || percent >= 40) {
            return 8
        }
        if (percent <= 20) {
            return 16
        }
        return 12
    }
    @JvmStatic fun rest(percent: Int, charging: Boolean, saver: Boolean): Boolean {
        return saver && !charging && percent <= 15
    }
    @JvmStatic fun voiceSleepMs(saver: Boolean, percent: Int, charging: Boolean): Int {
        return micGapMs(false, percent, charging, saver)
    }
    @JvmStatic fun micGapMs(live: Boolean, percent: Int, charging: Boolean, saver: Boolean): Int {
        if (charging) {
            return if (!live && saver) 40 else 0
        }
        if (percent >= 0 && percent <= 20) {
            return if (live) 40 else 80
        }
        if (!live && saver) {
            return if (percent > 30) 40 else 80
        }
        return 0
    }
    @JvmStatic fun drawMs(active: Boolean, saver: Boolean): Int {
        if (!active) {
            return 800
        }
        return if (saver) 100 else 32
    }
    @JvmStatic fun pollMs(miui: Boolean, percent: Int, charging: Boolean): Int {
        if (charging) {
            return if (miui) 120000 else 60000
        }
        if (percent <= 15) {
            return if (miui) 90000 else 20000
        }
        return if (miui) 45000 else 60000
    }
    @JvmStatic fun spare(miui: Boolean, percent: Int, charging: Boolean): Boolean {
        return miui && !charging && percent >= 0 && percent <= 20
    }
    @JvmStatic fun leanCapture(pref: Boolean, percent: Int, charging: Boolean): Boolean {
        return pref || (!charging && percent >= 0 && percent <= 20)
    }
    @JvmStatic fun captureDiv(lean: Boolean): Int {
        return if (lean) 4 else 2
    }
    @JvmStatic fun readsPerHour(pollMs: Int): Int {
        if (pollMs <= 0) {
            return 0
        }
        return 3600000 / pollMs
    }
    @JvmStatic fun load(miui: Boolean, percent: Int, charging: Boolean): String {
        var poll: Int = pollMs(miui, percent, charging)
        var `when`: String = if (charging) "încărcare" else (if (percent <= 15) "mică" else "normal")
        return `when` + ", " + (readsPerHour(poll)).toString() + " citiri/oră"
    }
    @JvmStatic fun miui(percent: Int, charging: Boolean, milliAmps: Int): String {
        var current: String = if (milliAmps > 0) (milliAmps).toString() + " mA" else "fără curent"
        var draw: String = if (spare(true, percent, charging)) "desen rar" else "desen normal"
        return load(true, percent, charging) + ", " + current + ", " + draw
    }
    @JvmStatic fun milliAmpHours(milliAmps: Int): Int {
        if (milliAmps <= 0) {
            return 0
        }
        return milliAmps
    }
    @JvmStatic fun energy(percent: Int, charging: Boolean, milliAmps: Int): String {
        var used: Int = milliAmpHours(milliAmps)
        var amount: String = if (used > 0) (used).toString() + " mAh/oră" else "fără curent"
        return amount + ", " + miui(percent, charging, milliAmps)
    }
    @JvmStatic fun sample(percent: Int, charging: Boolean, milliAmps: Int): String {
        return "exemplu nemăsurat, " + energy(percent, charging, milliAmps)
    }
}
