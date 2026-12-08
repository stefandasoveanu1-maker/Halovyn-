package app.halovyn.visualizer

// Spațiul lăsat jos sub butoane, ca rândul de jos să nu stea sub bara de navigație.
// Pe Android 15+ (fereastra e mereu sub bare) păstrăm măcar înălțimea barei clasice, pentru că bara
// de gesturi raportează doar câțiva dp. Nu adăugăm spațiu gol când bara nu e de fapt dedesubt:
// pe Android 7–14 sistemul pune deja conținutul deasupra barei, în peisaj bara stă pe lateral,
// iar în ferestre multiple fereastra de sus nu atinge marginea de jos.
object BarPad {
    @JvmStatic fun bottom(sdk: Int, barBottom: Int, barLeft: Int, barRight: Int, navPx: Int, multiWindow: Boolean): Int {
        val under: Int = Math.max(0, barBottom)
        val nav: Int = Math.max(0, navPx)
        if (under > 0) {
            return Math.max(under, nav)
        }
        if (sdk < 35 || multiWindow || barLeft > 0 || barRight > 0) {
            return 0
        }
        return nav
    }

    // Spațiul de jos cu tastatura deschisă. Doar pe Android 15+: acolo fereastra rămâne sub tastatură,
    // iar pe Android 7–14 adjustResize o micșorează deja (un spațiu în plus ar lăsa o gaură goală).
    @JvmStatic fun keyboard(sdk: Int, bottom: Int, imeBottom: Int): Int {
        if (sdk < 35) {
            return bottom
        }
        return Math.max(bottom, imeBottom)
    }
}
