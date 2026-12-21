package app.halovyn.visualizer

object PauseFadeTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        // Setarea: doar duratele din listă; restul (backup dintr-o versiune viitoare, valori stricate) = oprită.
        for (c in PauseFade.CHOICES) {
            check(PauseFade.valid(c) == c, "durata $c e validă")
        }
        for (bad in intArrayOf(-1, 1, 500, 3000, Int.MAX_VALUE, Int.MIN_VALUE)) {
            check(PauseFade.valid(bad) == PauseFade.OFF, "durata necunoscută $bad")
        }
        check(PauseFade.CHOICES[0] == PauseFade.OFF, "prima alegere e „Fără”")

        // Nivelul: capetele, mijlocul și tăierea în [0, 1].
        check(PauseFade.level(1f, 0L, 1000, false) == 1f, "stingerea pornește de la 1")
        check(Math.abs(PauseFade.level(1f, 500L, 1000, false) - 0.5f) < 1e-6f, "stingerea la jumătate")
        check(PauseFade.level(1f, 5000L, 1000, false) == 0f, "stingerea se oprește la 0")
        check(PauseFade.level(0f, 2000L, 2000, true) == 1f, "aprinderea ajunge la 1")
        check(PauseFade.level(0f, -50L, 1000, true) == 0f, "ceasul dat înapoi nu sare")
        check(PauseFade.level(0.3f, 0L, 0, true) == 1f && PauseFade.level(0.3f, 0L, 0, false) == 0f, "fără durată = pe loc")
        check(PauseFade.level(Float.NaN, 0L, 1000, true) == 0f && PauseFade.level(Float.NaN, 0L, 1000, false) == 1f, "NaN")
        check(PauseFade.level(7f, 0L, 1000, false) == 1f && PauseFade.level(-2f, 0L, 1000, true) == 0f, "nivel tăiat")

        // Câștigul: crescător, capetele exacte, și întoarcerea fără salt (levelOf inversul lui gain).
        check(PauseFade.gain(0f) == 0f && PauseFade.gain(1f) == 1f, "capetele câștigului")
        check(PauseFade.gain(Float.NaN) == 0f && PauseFade.gain(-1f) == 0f && PauseFade.gain(3f) == 1f, "câștig tăiat")
        var last = -1f
        var l = 0f
        while (l <= 1f) {
            val g = PauseFade.gain(l)
            check(g >= last, "câștig crescător la $l")
            check(Math.abs(PauseFade.gain(PauseFade.levelOf(g)) - g) < 1e-4f, "întoarcere fără salt la $l")
            last = g
            l += 0.05f
        }
        check(PauseFade.done(0f, false) && !PauseFade.done(0.01f, false), "stingere gata")
        check(PauseFade.done(1f, true) && !PauseFade.done(0.99f, true), "aprindere gata")

        // Aproape de sfârșitul piesei pauza se face pe loc (altfel ar porni piesa următoare).
        check(PauseFade.fits(180000, 10000, 2000, 1f), "loc destul")
        check(!PauseFade.fits(180000, 178000, 2000, 1f), "prea aproape de final")
        check(!PauseFade.fits(180000, 177000, 2000, 2f), "la viteză dublă piesa se termină mai repede")
        check(PauseFade.fits(180000, 177000, 2000, 0.5f), "la viteză mică e loc")
        check(PauseFade.fits(0, 5000, 2000, 1f), "durată necunoscută")
        check(!PauseFade.fits(1000, 5000, 1000, Float.NaN), "poziție după final")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("stingere la pauză ok")
    }
}
