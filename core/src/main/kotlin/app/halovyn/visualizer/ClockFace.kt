package app.halovyn.visualizer

/**
 * Formatul ceasului din vizualizator. Respectă setarea telefonului de 12 sau 24 de ore
 * (înainte era mereu „HH:mm”, și pe telefoanele setate pe 12 ore, frecvente în SUA, India,
 * Filipine). Scheletul („Hm”/„hm”) îl transformă sistemul în modelul potrivit limbii.
 */
object ClockFace {
    @JvmStatic fun skeleton(is24: Boolean): String {
        return if (is24) "Hm" else "hm"
    }

    /** Model de rezervă dacă sistemul nu poate da modelul limbii (ROM-uri cu ICU incomplet). */
    @JvmStatic fun fallback(is24: Boolean): String {
        return if (is24) "HH:mm" else "h:mm a"
    }

    /** Un model gol sau fără ore nu e folosit: altfel ceasul ar rămâne gol. */
    @JvmStatic fun usable(pattern: String?): Boolean {
        if (pattern == null || pattern.isBlank()) {
            return false
        }
        return pattern.indexOf('H') >= 0 || pattern.indexOf('h') >= 0 || pattern.indexOf('k') >= 0 || pattern.indexOf('K') >= 0
    }
}
