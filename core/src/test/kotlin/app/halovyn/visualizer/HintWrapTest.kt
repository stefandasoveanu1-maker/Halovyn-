package app.halovyn.visualizer

object HintWrapTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    // Fiecare caracter are lățimea 10 px (font monospațiat imaginar).
    private val mono: (String) -> Float = { it.length * 10f }

    @JvmStatic fun main(args: Array<String>) {
        check(HintWrap.lines("", 100f, mono).isEmpty(), "text gol")
        check(HintWrap.lines(null, 100f, mono).isEmpty(), "text null")
        check(HintWrap.lines("   \n\t ", 100f, mono).isEmpty(), "doar spatii")
        check(HintWrap.lines("Atinge aici", 200f, mono) == arrayListOf("Atinge aici"), "un rand")
        check(HintWrap.lines("Atinge  ecranul\npentru muzica", 100f, mono) == arrayListOf("Atinge", "ecranul", "pentru", "muzica"), "spatii multiple si rand nou")
        check(HintWrap.lines("ab cd ef", 50f, mono) == arrayListOf("ab cd", "ef"), "rupere dupa spatii")
        // Cuvânt mai lung decât rândul: se rupe pe litere și nimic nu iese din lățime.
        val long = HintWrap.lines("x supercalifragilistic y", 60f, mono)
        check(long.all { mono(it) <= 60f }, "nimic peste latime")
        check(long.joinToString("").replace(" ", "") == "xsupercalifragilisticy", "nu se pierd litere")
        // Lățime absurdă (fereastră minusculă): cel puțin o literă pe rând, fără buclă infinită.
        val tiny = HintWrap.lines("abc", 0f, mono)
        check(tiny == arrayListOf("a", "b", "c"), "latime zero")
        check(HintWrap.lines("abc", Float.NaN, mono).size == 3, "latime NaN")

        check(HintWrap.size(1000f, 40f, 80f) == 70f, "7% din inaltime")
        check(HintWrap.size(100f, 40f, 80f) == 40f, "minim din sp")
        check(HintWrap.size(5000f, 40f, 80f) == 80f, "maxim din sp")
        check(HintWrap.size(0f, 40f, 80f) == 40f, "inaltime zero")
        check(HintWrap.size(Float.NaN, 40f, 80f) == 40f, "inaltime NaN")
        check(HintWrap.size(1000f, 90f, 80f) == 90f, "font mare peste maxim")
        check(HintWrap.size(1000f, 0f, 0f) >= 1f, "densitate zero")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("indiciu ok")
    }
}
