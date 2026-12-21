package app.halovyn.visualizer

/**
 * Temele de culori ale vizualizatorului: câte o pereche de culori (început și sfârșit) desenată
 * în degrade peste bare, cerc și inele. Tema 0 („simplă”) înseamnă culoarea aleasă din rândul
 * „Culoare”, ca înainte. Se ține în setarea [KEY]; o valoare necunoscută (setare stricată sau
 * venită dintr-o versiune viitoare, prin backup) se citește ca tema simplă, fără cădere.
 * Toate culorile au contrast de cel puțin 4,5:1 pe fundalul desenului (0x050506).
 */
object WaveTheme {
    const val KEY: String = "waveTheme"
    const val NONE: Int = 0

    // Apus (chihlimbar → trandafir), Ocean (turcoaz → albastru), Aurora (verde → lavandă), Jar (auriu → roșu).
    private val STARTS: IntArray = intArrayOf(0, 0xFFE0904E.toInt(), 0xFF38BAAE.toInt(), 0xFF7DDE92.toInt(), 0xFFE7C56A.toInt())
    private val ENDS: IntArray = intArrayOf(0, 0xFFE06A8A.toInt(), 0xFF6A93E0.toInt(), 0xFFC4B5FD.toInt(), 0xFFE8604A.toInt())

    /** Numărul temelor în degrade (fără tema simplă); temele sunt 1..COUNT. */
    const val COUNT: Int = 4

    @JvmStatic fun valid(theme: Int): Int {
        return if (theme in 1..COUNT) theme else NONE
    }
    @JvmStatic fun on(theme: Int): Boolean {
        return valid(theme) != NONE
    }
    @JvmStatic fun start(theme: Int, fallback: Int): Int {
        return if (on(theme)) STARTS[theme] else fallback
    }
    @JvmStatic fun end(theme: Int, fallback: Int): Int {
        return if (on(theme)) ENDS[theme] else fallback
    }
    /** Culoarea din mijlocul degradeului (pentru textul de pe butonul temei). */
    @JvmStatic fun mid(theme: Int, fallback: Int): Int {
        return mix(start(theme, fallback), end(theme, fallback), 0.5f)
    }
    @JvmStatic fun mix(first: Int, second: Int, t: Float): Int {
        var k: Float = if (t.isNaN()) 0f else Math.max(0f, Math.min(1f, t))
        var out: Int = 0
        for (shift in intArrayOf(24, 16, 8, 0)) {
            var a: Int = (first ushr shift) and 255
            var b: Int = (second ushr shift) and 255
            out = out or (Math.round(a + (b - a) * k) shl shift)
        }
        return out
    }
}
