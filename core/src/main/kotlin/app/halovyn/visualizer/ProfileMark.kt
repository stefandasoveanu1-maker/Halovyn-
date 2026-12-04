package app.halovyn.visualizer

object ProfileMark {
    @JvmStatic fun millis(times: Int, work: Runnable): Long {
        return millis(0, times, work)
    }
    @JvmStatic fun millis(warmup: Int, times: Int, work: Runnable?): Long {
        if (work == null) {
            return 0L
        }
        for (i in 0 until warmup) {
            work.run()
        }
        if (times <= 0) {
            return 0L
        }
        var start: Long = System.nanoTime()
        for (i in 0 until times) {
            work.run()
        }
        var took: Long = (System.nanoTime() - start) / 1000000L
        return if (took < 0L) 0L else took
    }
    @JvmStatic fun within(millis: Long, budget: Long): Boolean {
        return millis >= 0L && millis <= budget
    }
    @JvmStatic fun eachNs(totalMs: Long, times: Int): Long {
        if (times <= 0 || totalMs <= 0L) {
            return 0L
        }
        return totalMs * 1000000L / (times).toLong()
    }
    @JvmStatic fun pace(name: String?, totalMs: Long, times: Int): String {
        var where: String = if (name == null || name.isEmpty()) "necunoscut" else name
        if (totalMs <= 0L) {
            return where + " sub 1 ms la " + (times).toString() + " apeluri"
        }
        return where + " " + (eachNs(totalMs, times)).toString() + " ns/apel"
    }
    @JvmStatic fun slowest(times: LongArray?): Int {
        if (times == null || times.size == 0) {
            return -1
        }
        var at: Int = 0
        for (i in 1 until times.size) {
            if (times[i] > times[at]) {
                at = i
            }
        }
        return at
    }
    @JvmStatic fun verdict(name: String?, millis: Long, budget: Long): String {
        var where: String = if (name == null || name.isEmpty()) "necunoscut" else name
        var state: String = if (within(millis, budget)) "sub limită" else "peste limită"
        return "cel mai lent: " + where + " " + (millis).toString() + " ms, " + state
    }
    @JvmStatic fun drift(now: Long, before: Long): Long {
        if (before < 0L) {
            return 0L
        }
        return now - before
    }
    @JvmStatic fun driftLine(now: LongArray?, before: LongArray?, names: Array<String>?): String {
        if (now == null || before == null || names == null || now.size == 0 || now.size !== before.size || now.size != names.size) {
            return "prima măsură"
        }
        var text: String = ""
        for (i in 0 until now.size) {
            var gap: Long = drift(now[i], before[i])
            var sign: String = if (gap > 0L) "+" else ""
            text = text + (if (i == 0) "" else ", ") + names[i] + " " + sign + (gap).toString() + " ms"
        }
        return text
    }
}
