package app.halovyn.visualizer

/**
 * Ceasul „respirației” barelor din vizualizator (unda lentă care le mișcă atunci când sunetul e
 * slab sau când vizualizatorul de sistem nu are date, de exemplu fără permisiunea de microfon).
 *
 * Înainte timpul se relua de la zero la fiecare 2 secunde, dar unda se repetă la 2π / 5,2 ≈ 1,208 s.
 * Cele două nu se potriveau, așa că toate barele săreau brusc la fiecare 2 secunde.
 * Acum timpul se reia exact după o perioadă întreagă a undei, deci mișcarea e continuă.
 * Funcții pure, fără API Android, ca să poată fi testate pe JVM.
 */
object Breath {
    /** Viteza undei (radiani pe secundă), aceeași ca până acum. */
    const val SPEED: Double = 5.2

    /** O perioadă a undei, în nanosecunde: 2π / 5,2 s. */
    const val PERIOD_NS: Long = 1_208_304_867L

    /**
     * Timpul undei, în secunde, din [nanos] (System.nanoTime(), care poate fi și negativ):
     * mereu în [0, perioadă), ca precizia lui Float să rămână bună și după zile de funcționare.
     */
    @JvmStatic fun seconds(nanos: Long): Float {
        return (Math.floorMod(nanos, PERIOD_NS).toDouble() / 1_000_000_000.0).toFloat()
    }

    /** Valoarea undei pentru bara [index] la timpul [seconds], între -1 și 1. */
    @JvmStatic fun wave(seconds: Float, index: Int): Float {
        return Math.sin(seconds.toDouble() * SPEED + index.toDouble() * 0.55).toFloat()
    }
}
