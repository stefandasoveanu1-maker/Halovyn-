package app.halovyn.visualizer

object MiuiGuard {
    @JvmStatic fun skin(manufacturer: String, brand: String): Boolean {
        return mark(manufacturer) || mark(brand)
    }
    @JvmStatic private fun mark(value: String?): Boolean {
        if (value == null) {
            return false
        }
        var text: String = value.lowercase(java.util.Locale.US)
        return text.contains("xiaomi") || text.contains("redmi") || text.contains("poco") || text.contains("blackshark")
    }
    @JvmStatic fun earlyTrim(miui: Boolean, level: Int): Boolean {
        return miui && level >= 5
    }
    @JvmStatic fun drawMs(active: Boolean, saver: Boolean, miui: Boolean): Int {
        var base: Int = BatteryPace.drawMs(active, saver)
        if (miui && !active) {
            return Math.max(base, 1200)
        }
        return base
    }
}
