package app.halovyn.visualizer

object PerfMark {
    @JvmStatic fun cpu(percent: Int): String {
        if (percent < 0) {
            return ""
        }
        return "cpu " + (percent).toString() + "%"
    }
    @JvmStatic fun line(ram: String?, cpu: String?): String {
        if (ram == null || ram.isEmpty()) {
            return if (cpu == null) "" else cpu
        }
        if (cpu == null || cpu.isEmpty()) {
            return ram!!
        }
        return ram + " \u00b7 " + cpu
    }
}
