package app.halovyn.visualizer

object WaveThemeTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        val plain = 0xFFD6D8E0.toInt()
        // Tema simplă și valorile stricate (backup dintr-o versiune viitoare) folosesc culoarea aleasă.
        for (bad in intArrayOf(WaveTheme.NONE, -1, WaveTheme.COUNT + 1, Int.MAX_VALUE, Int.MIN_VALUE)) {
            check(WaveTheme.valid(bad) == WaveTheme.NONE, "valoare necunoscută $bad")
            check(!WaveTheme.on(bad), "fără degrade pentru $bad")
            check(WaveTheme.start(bad, plain) == plain && WaveTheme.end(bad, plain) == plain, "culoarea aleasă pentru $bad")
        }
        for (t in 1..WaveTheme.COUNT) {
            check(WaveTheme.valid(t) == t && WaveTheme.on(t), "tema $t e validă")
            val a = WaveTheme.start(t, plain)
            val b = WaveTheme.end(t, plain)
            check(a != b, "tema $t are două culori")
            check((a ushr 24) == 255 && (b ushr 24) == 255, "tema $t e opacă")
            // Desenul și indiciul se citesc pe fundalul negru, cu tot cu culoarea din mijloc.
            for (c in intArrayOf(a, b, WaveTheme.mid(t, plain))) {
                check(Contrast.ratio(c and 0xFFFFFF, 0x050506) >= 4.5, "contrast tema $t ${Hue.hex(c)}")
            }
        }
        // Amestecul: capetele exacte, mijlocul pe fiecare canal, t în afara [0, 1] și NaN tăiate.
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        check(WaveTheme.mix(black, white, 0f) == black, "mix 0")
        check(WaveTheme.mix(black, white, 1f) == white, "mix 1")
        check(WaveTheme.mix(black, white, 0.5f) == 0xFF808080.toInt(), "mix 0,5")
        check(WaveTheme.mix(black, white, -3f) == black && WaveTheme.mix(black, white, 9f) == white, "mix tăiat")
        check(WaveTheme.mix(black, white, Float.NaN) == black, "mix NaN")
        check(WaveTheme.mix(0x00FF0000, 0xFF0000FF.toInt(), 0.5f) == 0x80800080.toInt(), "mix cu alfa")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("teme vizualizator ok")
    }
}
