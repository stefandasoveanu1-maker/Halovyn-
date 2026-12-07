package app.halovyn.visualizer

object FocusSideTest {
    @JvmStatic fun main(args: Array<String>) {
        check(FocusSide.left(1, 3, false) == 1, "ltr: stanga duce la butonul dinainte")
        check(FocusSide.right(1, 3, false) == 3, "ltr: dreapta duce la butonul de dupa")
        check(FocusSide.left(1, 3, true) == 3, "rtl: stanga duce la butonul de dupa (oglindit)")
        check(FocusSide.right(1, 3, true) == 1, "rtl: dreapta duce la butonul dinainte (oglindit)")
        // Fără vecin (-1 = View.NO_ID): primul buton din rând nu primește vecin în partea lui.
        check(FocusSide.left(-1, 3, false) == -1, "ltr: primul buton nu are vecin in stanga")
        check(FocusSide.right(-1, 3, true) == -1, "rtl: primul buton nu are vecin in dreapta")
        check(FocusSide.left(1, -1, true) == -1, "rtl: ultimul buton nu are vecin in stanga")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
