package app.halovyn.visualizer

object BatWatch {
    @JvmStatic fun percent(levelIn: Int, scale: Int): Int {
        var level = levelIn
        if (level < 0 || scale <= 0) {
            return -1
        }
        if (level > scale) {
            level = scale
        }
        return level * 100 / scale
    }
    @JvmStatic fun note(percent: Int, charging: Boolean): String {
        if (percent < 0) {
            return ""
        }
        return if (charging) "bat " + (percent).toString() + "% \u00b7 \u00eenc\u0103rcare" else "bat " + (percent).toString() + "%"
    }
    @JvmStatic fun milliAmps(microAmps: Int): Int {
        if (microAmps == Int.MIN_VALUE || microAmps == 0) {
            return 0
        }
        var abs: Int = if (microAmps < 0) -microAmps else microAmps
        return abs / 1000
    }
    @JvmStatic fun tail(percent: Int, charging: Boolean, milliAmps: Int): String {
        return tail(percent, charging, milliAmps, 0)
    }
    @JvmStatic fun perHour(from: Int, to: Int, elapsedMs: Long): Int {
        if (elapsedMs < 60000L || from < 0 || to < 0 || to > from) {
            return 0
        }
        return ((((from - to)).toLong() * 3600000L / elapsedMs)).toInt()
    }
    @JvmStatic fun tail(percent: Int, charging: Boolean, milliAmps: Int, perHour: Int): String {
        return tail(percent, charging, milliAmps, perHour, 0)
    }
    @JvmStatic fun celsius(tenths: Int): Int {
        if (tenths <= 0 || tenths > 800) {
            return 0
        }
        return tenths / 10
    }
    private var seenPercent = Int.MIN_VALUE
    private var seenCharge: Boolean = false
    private var seenMa: Int = 0
    private var seenHour: Int = 0
    private var seenHot: Int = 0
    private var seenTail: String? = null
    @JvmStatic fun forget() {
        seenPercent = Int.MIN_VALUE
        seenTail = null
    }
    @JvmStatic fun tail(percent: Int, charging: Boolean, milliAmps: Int, perHour: Int, celsius: Int): String {
        if (percent < 0) {
            return ""
        }
        if (seenTail != null && percent == seenPercent && charging == seenCharge && milliAmps == seenMa && perHour == seenHour && celsius == seenHot) {
            return seenTail!!
        }
        var buf: StringBuilder = TextBuf.clear()
        TextBuf.put(buf, (percent).toLong())
        buf.append(if (charging) "% +" else "%")
        if (milliAmps > 0) {
            buf.append(" \u00b7 ")
            TextBuf.put(buf, (milliAmps).toLong())
            buf.append(" mA")
        }
        if (!charging && perHour > 0) {
            buf.append(" \u00b7 ")
            TextBuf.put(buf, (perHour).toLong())
            buf.append("%/h")
        }
        if (celsius > 0) {
            buf.append(" \u00b7 ")
            TextBuf.put(buf, (celsius).toLong())
            buf.append("\u00b0C")
        }
        seenPercent = percent
        seenCharge = charging
        seenMa = milliAmps
        seenHour = perHour
        seenHot = celsius
        seenTail = buf.toString()
        return seenTail!!
    }
}
