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
    }

    @JvmStatic private fun check(ok: Boolean, what: String) {
        if (!ok) {
            throw IllegalStateException(what)
        }
    }
}
