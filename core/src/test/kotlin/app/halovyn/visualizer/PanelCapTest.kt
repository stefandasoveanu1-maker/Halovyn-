package app.halovyn.visualizer

object PanelCapTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        // Redmi Note 13 (≈2100 px liberi, 120 dp ≈ 330 px): vizualizatorul păstrează un sfert.
        check(PanelCap.height(2100, 330) == 2100 - 525, "telefon inalt")
        // Ecran scund în peisaj: vizualizatorul păstrează minimul de 120 dp.
        check(PanelCap.height(900, 330) == 570, "peisaj")
        // Fereastră multiplă foarte mică: butoanele primesc măcar jumătate.
        check(PanelCap.height(400, 330) == 200, "fereastra mica")
        check(PanelCap.height(0, 330) == 0, "fara loc")
        check(PanelCap.height(1000, -5) == 750, "minim negativ")
        // Tastele care mută focusul; volumul, pornirea și Enter nu.
        check(KeyNav.moves(19) && KeyNav.moves(22) && KeyNav.moves(61), "sageti si tab")
        check(!KeyNav.moves(24) && !KeyNav.moves(25) && !KeyNav.moves(26), "volum si pornire")
        check(!KeyNav.moves(66) && !KeyNav.moves(23) && !KeyNav.moves(4), "enter, centru, inapoi")
        // Câmpurile de text: „Caută”/„Gata” de pe ecran și Enter apăsat trimit; „Următorul” și ridicarea lui Enter nu.
        check(KeyNav.enter(3, -1, -1) && KeyNav.enter(6, -1, -1) && KeyNav.enter(0, -1, -1), "actiuni ime")
        check(!KeyNav.enter(5, -1, -1) && !KeyNav.enter(7, -1, -1), "urmatorul si anteriorul")
        check(KeyNav.enter(0, 66, 0) && KeyNav.enter(0, 160, 0), "enter apasat")
        check(!KeyNav.enter(0, 66, 1) && !KeyNav.enter(0, 62, 0), "enter ridicat si spatiu")
        check(KeyNav.isEnter(66) && KeyNav.isEnter(160) && !KeyNav.isEnter(23), "taste enter")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("panou si taste ok")
    }
}
