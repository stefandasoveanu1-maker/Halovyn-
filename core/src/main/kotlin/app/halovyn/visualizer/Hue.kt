package app.halovyn.visualizer

object Hue {
    @JvmStatic fun degrees(color: Int): Int {
        var hue: Int = (Math.round(wheel(color)[0] * (360).toDouble())).toInt()
        return if (hue == 360) 0 else hue
    }
    @JvmStatic fun complement(color: Int): Int {
        var hsl: DoubleArray = wheel(color)
        return pack(hsl[0] + 0.5, hsl[1], hsl[2])
    }
    @JvmStatic fun apart(first: Int, second: Int): Int {
        var delta: Double = Math.abs(wheel(first)[0] - wheel(second)[0]) * (360).toDouble()
        delta = Math.min(delta, (360).toDouble() - delta)
        return (Math.round(delta)).toInt()
    }
    @JvmStatic fun hex(color: Int): String {
        return String.format(java.util.Locale.ROOT, "#%06X", (color and 0xFFFFFF))
    }
    @JvmStatic private fun wheel(color: Int): DoubleArray {
        var red: Double = (((((color shr 16)) and 255))).toDouble() / 255.0
        var green: Double = (((((color shr 8)) and 255))).toDouble() / 255.0
        var blue: Double = (((color and 255))).toDouble() / 255.0
        var max: Double = Math.max(red, Math.max(green, blue))
        var min: Double = Math.min(red, Math.min(green, blue))
        var light: Double = (max + min) / (2).toDouble()
        if (max == min) {
            return doubleArrayOf((0).toDouble(), (0).toDouble(), light)
        }
        var delta: Double = max - min
        var sat: Double = if (light > 0.5) delta / ((2).toDouble() - max - min) else delta / (max + min)
        var hue: Double = 0.0
        if (max == red) {
            hue = (green - blue) / delta + ((if (green < blue) 6 else 0)).toDouble()
        } else if (max == green) {
    hue = (blue - red) / delta + (2).toDouble()
} else {
    hue = (red - green) / delta + (4).toDouble()
}
        return doubleArrayOf(hue / (6).toDouble(), sat, light)
    }
    @JvmStatic private fun pack(hue: Double, sat: Double, light: Double): Int {
        var wrapped: Double = hue % (1).toDouble()
        if (wrapped < (0).toDouble()) {
            wrapped += (1).toDouble()
        }
        var turn: Double = wrapped * (6).toDouble()
        var chroma: Double = ((1).toDouble() - Math.abs((2).toDouble() * light - (1).toDouble())) * sat
        var mix: Double = chroma * ((1).toDouble() - Math.abs(turn % (2).toDouble() - (1).toDouble()))
        var match: Double = light - chroma / (2).toDouble()
        var red: Double = 0.0
        var green: Double = 0.0
        var blue: Double = 0.0
        if (turn < (1).toDouble()) {
            red = chroma
            green = mix
            blue = (0).toDouble()
        } else if (turn < (2).toDouble()) {
    red = mix
    green = chroma
    blue = (0).toDouble()
} else if (turn < (3).toDouble()) {
    red = (0).toDouble()
    green = chroma
    blue = mix
} else if (turn < (4).toDouble()) {
    red = (0).toDouble()
    green = mix
    blue = chroma
} else if (turn < (5).toDouble()) {
    red = mix
    green = (0).toDouble()
    blue = chroma
} else {
    red = chroma
    green = (0).toDouble()
    blue = mix
}
        return ((((byte8(red + match) shl 16)) or ((byte8(green + match) shl 8))) or byte8(blue + match))
    }
    @JvmStatic private fun byte8(channel: Double): Int {
        var value: Int = (Math.round(channel * (255).toDouble())).toInt()
        if (value < 0) {
            return 0
        }
        return Math.min(value, 255)
    }
}
