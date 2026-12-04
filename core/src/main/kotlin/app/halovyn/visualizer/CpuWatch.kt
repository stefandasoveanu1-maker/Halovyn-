package app.halovyn.visualizer

object CpuWatch {
    @JvmStatic fun percent(cpuMs: Long, wallMs: Long, prevCpu: Long, prevWall: Long): Int {
        if (prevWall <= (0).toLong()) {
            return -1
        }
        var wall: Long = wallMs - prevWall
        if (wall < (500).toLong()) {
            return -2
        }
        var cpu: Long = cpuMs - prevCpu
        if (cpu <= (0).toLong()) {
            return 0
        }
        var pct: Long = cpu * 100L / wall
        if (pct > (400).toLong()) {
            pct = (400).toLong()
        }
        return (pct).toInt()
    }
}
