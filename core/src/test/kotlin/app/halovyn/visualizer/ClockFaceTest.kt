package app.halovyn.visualizer

import java.util.Locale

object ClockFaceTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        // Setarea telefonului de 12/24 de ore alege scheletul.
        check(ClockFace.skeleton(true) == "Hm", "schelet 24 de ore")
        check(ClockFace.skeleton(false) == "hm", "schelet 12 ore")
        // Rezerva are mereu ore, ca ceasul să nu rămână gol.
        check(ClockFace.usable(ClockFace.fallback(true)), "rezerva 24 de ore")
        check(ClockFace.usable(ClockFace.fallback(false)), "rezerva 12 ore")
        // Modele goale sau fără ore (ICU incomplet pe unele ROM-uri) nu se folosesc.
        check(!ClockFace.usable(null), "model null")
        check(!ClockFace.usable(""), "model gol")
        check(!ClockFace.usable("  "), "model cu spatii")
        check(!ClockFace.usable("mm"), "model fara ore")
        check(ClockFace.usable("a h:mm"), "model coreean/chinez cu a inainte")
        check(ClockFace.usable("H.mm"), "model cu punct")
        // Culoarea în hex nu depinde de limba telefonului (turcă, arabă, persană, hindi).
        val before = Locale.getDefault()
        try {
            for (tag in arrayOf("tr-TR", "ar-EG", "fa-IR", "hi-IN", "ro-RO")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                check(Hue.hex(0xFFABCDEF.toInt()) == "#ABCDEF", "hex in " + tag)
            }
        } finally {
            Locale.setDefault(before)
        }

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("ceas ok")
    }
}
