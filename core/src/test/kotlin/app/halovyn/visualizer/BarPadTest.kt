package app.halovyn.visualizer

object BarPadTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        // Android 15+ cu bara de gesturi subțire: păstrăm înălțimea barei clasice.
        check(BarPad.bottom(35, 40, 0, 0, 126, false) == 126, "gesturi pe 35")
        check(BarPad.bottom(37, 200, 0, 0, 126, false) == 200, "bara mai inalta (taskbar tableta)")
        // Android 15+ fără inset raportat, ecran întreg: rămâne siguranța de până acum.
        check(BarPad.bottom(36, 0, 0, 0, 126, false) == 126, "fara inset pe 36")
        // Android 7–14: conținutul e deja deasupra barei, deci fără spațiu gol.
        check(BarPad.bottom(24, 0, 0, 0, 126, false) == 0, "android 7")
        check(BarPad.bottom(34, 0, 0, 0, 126, false) == 0, "android 14")
        // Dacă un telefon vechi raportează totuși bara, o respectăm.
        check(BarPad.bottom(28, 126, 0, 0, 126, false) == 126, "android 9 cu inset")
        // Peisaj cu bara pe lateral.
        check(BarPad.bottom(35, 0, 0, 126, 126, false) == 0, "bara in dreapta")
        check(BarPad.bottom(37, 0, 126, 0, 126, false) == 0, "bara in stanga")
        // Ferestre multiple: fereastra de sus nu are bara dedesubt.
        check(BarPad.bottom(37, 0, 0, 0, 126, true) == 0, "fereastra de sus")
        check(BarPad.bottom(37, 40, 0, 0, 126, true) == 126, "fereastra de jos")
        // Valori ciudate de la unele ROM-uri.
        check(BarPad.bottom(35, -5, 0, 0, -1, false) == 0, "negative")
        // Tastatura deschisă: pe Android 15+ conținutul urcă deasupra ei, pe 7–14 nu se adaugă nimic.
        check(BarPad.keyboard(35, 126, 900) == 900, "tastatura pe 35")
        check(BarPad.keyboard(37, 126, 0) == 126, "fara tastatura pe 37")
        check(BarPad.keyboard(34, 0, 900) == 0, "tastatura pe 14")
        check(BarPad.keyboard(24, 0, 900) == 0, "tastatura pe 7")
        check(BarPad.bottom(35, 30, 0, 0, 0, false) == 30, "fara dimensiune de sistem")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("bara de jos ok")
    }
}
