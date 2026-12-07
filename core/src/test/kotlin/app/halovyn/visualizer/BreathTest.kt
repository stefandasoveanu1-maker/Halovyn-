package app.halovyn.visualizer

object BreathTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        val period = Breath.PERIOD_NS
        // Perioada în nanosecunde corespunde exact unei rotații complete a undei.
        check(Math.abs(period.toDouble() / 1e9 * Breath.SPEED - 2.0 * Math.PI) < 1e-8, "perioada = 2π / viteza")

        // Timpul rămâne în [0, perioadă), și pentru nanoTime negativ sau foarte mare.
        for (n in longArrayOf(0L, 1L, period - 1L, period, -1L, -period * 3L - 7L, Long.MAX_VALUE, Long.MIN_VALUE, 86_400_000_000_000L * 30L)) {
            val s = Breath.seconds(n)
            check(s >= 0f && s < period.toFloat() / 1e9f + 1e-6f, "interval pentru $n")
        }

        // La reluarea timpului nu mai e niciun salt: unda chiar înainte și chiar după sunt aproape egale.
        for (bar in 0 until 40) {
            for (k in longArrayOf(1L, 2L, 1000L, -5L)) {
                val before = Breath.wave(Breath.seconds(period * k - 1_000_000L), bar)
                val after = Breath.wave(Breath.seconds(period * k + 1_000_000L), bar)
                check(Math.abs(before - after) < 0.02f, "fara salt la reluare, bara $bar, k $k")
            }
        }

        // Pe parcurs, unda se mișcă lin: între două cadre la 60 Hz se schimbă puțin.
        var t = 0L
        var prev = Breath.wave(Breath.seconds(t), 3)
        var worst = 0f
        while (t < 5_000_000_000L) {
            t += 16_666_667L
            val now = Breath.wave(Breath.seconds(t), 3)
            worst = Math.max(worst, Math.abs(now - prev))
            prev = now
        }
        check(worst < 0.1f, "mișcare lină între cadre ($worst)")

        // Același timp dă aceeași undă (fără stare ascunsă).
        check(Breath.wave(Breath.seconds(123_456_789L), 5) == Breath.wave(Breath.seconds(123_456_789L + period), 5), "periodicitate")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("respiratie ok")
    }
}
