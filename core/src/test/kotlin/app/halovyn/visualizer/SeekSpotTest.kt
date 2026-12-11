package app.halovyn.visualizer

// Saltul în piesă se arată imediat și se adună corect, chiar și în pauză (AAC/M4A și DSD).
object SeekSpotTest {
    @JvmStatic fun main(args: Array<String>) {
        check(SeekSpot.at(-5000, 180000) == 0, "negativul devine zero")
        check(SeekSpot.at(200000, 180000) == 180000, "nu trece de sfarsitul piesei")
        check(SeekSpot.at(200000, 0) == 200000, "durata necunoscuta nu limiteaza")
        check(SeekSpot.at(42000, 180000) == 42000, "pozitia din piesa ramane")
        // Trei apăsări pe +10 s în pauză: fiecare pleacă de la poziția arătată după precedenta.
        var shown = 30000
        repeat(3) { shown = SeekSpot.at(shown + 10000, 180000) }
        check(shown == 60000, "salturile repetate in pauza se aduna")
        // Bara de derulare nu mai depășește Int la piesele lungi (peste ~36 de minute).
        check(SeekBarPos.of(90000, 180000) == 500, "jumatatea piesei")
        check(SeekBarPos.of(3000000, 6000000) == 500, "jumatatea unei piese de 100 de minute")
        check(SeekBarPos.of(14400000, 14400000) == 1000, "sfarsitul unei piese de 4 ore")
        check(SeekBarPos.of(5000, 0) == 0, "durata necunoscuta")
        check(SeekBarPos.of(-10, 180000) == 0, "pozitia negativa")
        check(SeekBarPos.of(200000, 180000) == 1000, "pozitia dupa sfarsit")
        // Tragerea barei: tastele și TalkBack trimit mereu, prima mișcare din tragere la fel,
        // apoi cel mult o căutare la 250 ms.
        check(SeekDrag.sendNow(false, 1000L, 990L), "fara tragere se trimite imediat")
        check(SeekDrag.sendNow(true, 1000L, -1L), "prima miscare din tragere se trimite")
        check(!SeekDrag.sendNow(true, 1100L, 1000L), "miscarile dese se aduna")
        check(SeekDrag.sendNow(true, 1250L, 1000L), "dupa 250 ms se trimite din nou")
        check(SeekDrag.sendNow(true, 500L, 1000L), "ceasul dat inapoi nu blocheaza")
        var sent = 0
        var last = -1L
        var t = 0L
        while (t < 1000L) {
            if (SeekDrag.sendNow(true, t, last)) {
                sent++
                last = t
            }
            t += 16L
        }
        check(sent in 4..5, "o secunda de tragere la 60 de cadre trimite 4-5 cautari, nu 63")
    }

    @JvmStatic private fun check(ok: Boolean, what: String) {
        if (!ok) {
            throw IllegalStateException(what)
        }
    }
}
