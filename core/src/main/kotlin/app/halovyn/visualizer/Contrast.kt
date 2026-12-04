package app.halovyn.visualizer

object Contrast {
    @JvmStatic fun ratio(foreground: Int, background: Int): Double {
        var lighter: Double = Math.max(luminance(foreground), luminance(background))
        var darker: Double = Math.min(luminance(foreground), luminance(background))
        return (lighter + 0.05) / (darker + 0.05)
    }
    @JvmStatic fun grade(ratio: Double): String {
        if (ratio >= (7).toDouble()) {
            return "AAA"
        }
        if (ratio >= 4.5) {
            return "AA"
        }
        if (ratio >= (3).toDouble()) {
            return "UI"
        }
        return "sub"
    }
    @JvmStatic fun text(ratio: Double): Boolean {
        return ratio >= 4.5
    }
    @JvmStatic fun component(ratio: Double): Boolean {
        return ratio >= (3).toDouble()
    }
    @JvmStatic fun ink(background: Int): Int {
        var dark: Double = ratio(0x111113, background)
        var light: Double = ratio(0xF4F4F5, background)
        if (dark >= 4.5 && (dark >= light || light < 4.5)) {
            return 0xFF111113.toInt()
        }
        if (light >= 4.5) {
            return 0xFFF4F4F5.toInt()
        }
        return if (dark >= light) 0xFF111113.toInt() else 0xFFF4F4F5.toInt()
    }
    @JvmStatic private fun luminance(color: Int): Double {
        return 0.2126 * channel((((color shr 16)) and 255)) + 0.7152 * channel((((color shr 8)) and 255)) + 0.0722 * channel((color and 255))
    }
    @JvmStatic private fun channel(value: Int): Double {
        var channel: Double = (value).toDouble() / 255.0
        if (channel <= 0.04045) {
            return channel / 12.92
        }
        return Math.pow((channel + 0.055) / 1.055, 2.4)
    }
}
