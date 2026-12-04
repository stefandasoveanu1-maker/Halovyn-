package app.halovyn.visualizer

object OemPace {
    const val STOCK = 0
    const val MIUI = 1
    const val ONE_UI = 2
    const val EMUI = 3
    const val COLOR = 4
    const val FUNTOUCH = 5
    const val TRANS = 6
    @JvmStatic fun skin(manufacturer: String?, brand: String?): Int {
        var text: String = ((if (manufacturer == null) "" else manufacturer) + " " + (if (brand == null) "" else brand)).lowercase(java.util.Locale.US)
        if (text.contains("xiaomi") || text.contains("redmi") || text.contains("poco") || text.contains("blackshark")) {
            return MIUI
        }
        if (text.contains("samsung")) {
            return ONE_UI
        }
        if (text.contains("huawei") || text.contains("honor")) {
            return EMUI
        }
        if (text.contains("oppo") || text.contains("realme") || text.contains("oneplus")) {
            return COLOR
        }
        if (text.contains("vivo") || text.contains("iqoo")) {
            return FUNTOUCH
        }
        if (text.contains("infinix") || text.contains("tecno") || text.contains("itel")) {
            return TRANS
        }
        return STOCK
    }
    @JvmStatic fun heavy(skin: Int): Boolean {
        return skin >= STOCK
    }
    @JvmStatic fun openMs(skin: Int): Int {
        return 80
    }
    @JvmStatic fun walkBudget(skin: Int): Int {
        return 12
    }
    @JvmStatic fun explainBudget(skin: Int): Int {
        return 4
    }
    @JvmStatic fun earlyTrim(skin: Int, level: Int): Boolean {
        if (skin == MIUI) {
            return level >= 5
        }
        return level >= 10
    }
    @JvmStatic fun drawMs(base: Int, active: Boolean, skin: Int): Int {
        if (active || !heavy(skin)) {
            return base
        }
        return Math.max(base, if (skin == MIUI) 1200 else 1000)
    }
    @JvmStatic fun watch(): String {
        var play: Int = drawMs(32, true, MIUI)
        var idle: Int = drawMs(800, false, MIUI)
        return "redare " + (play).toString() + " ms, pauză " + (idle).toString() + " ms, deschidere " + (openMs(MIUI)).toString() + " ms, listă " + (walkBudget(MIUI)).toString()
    }
}
