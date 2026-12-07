package app.halovyn.visualizer

object TailWaitTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        // Buffer obișnuit: 0,2 s la 44,1 kHz stereo (rate * canale * 2 / 5 octeți).
        val bytes = 44100 * 2 * 2 / 5
        val frames = TailWait.frames(bytes, 2)
        check(frames == 8820, "cadre din octeti")
        check(TailWait.ms(frames, 0, 44100) == 200 + TailWait.MARGIN_MS, "asteptare 0,2 s")
        // Sistemul nu răspunde: folosim mărimea calculată de aplicație.
        check(TailWait.ms(0, frames, 44100) == 200 + TailWait.MARGIN_MS, "marime calculata")
        check(TailWait.ms(-1, frames, 44100) == 200 + TailWait.MARGIN_MS, "marime negativa")
        // Buffer lung („Pistă lungă”, rate * canale octeți): 0,5 s.
        check(TailWait.ms(TailWait.frames(48000 * 2, 2), 0, 48000) == 500 + TailWait.MARGIN_MS, "pista lunga")
        // Buffer raportat uriaș sau rată ciudată: niciodată mai mult de MAX_MS.
        check(TailWait.ms(Int.MAX_VALUE, 0, 8000) == TailWait.MAX_MS, "limita sus")
        check(TailWait.ms(0, 0, 44100) == TailWait.FALLBACK_MS, "fara marime")
        check(TailWait.ms(4410, 4410, 0) == TailWait.FALLBACK_MS, "rata zero")
        check(TailWait.frames(0, 2) == 0 && TailWait.frames(100, 0) == 50, "cadre la limite")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("sfarsitul piesei ok")
    }
}
