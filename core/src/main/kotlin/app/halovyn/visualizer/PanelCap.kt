package app.halovyn.visualizer

/**
 * Cât loc pot lua butoanele de sub vizualizator.
 *
 * Pe telefoanele înalte cu font sau „Mărimea afișării” mari (ex. Xiaomi/Redmi cu HyperOS),
 * butoanele ocupau aproape tot ecranul, iar vizualizatorul rămânea o fâșie subțire.
 * Vizualizatorul păstrează acum cel puțin [minWave] și un sfert din înălțime, dar butoanele
 * primesc mereu măcar jumătate (în ferestre multiple foarte mici), iar restul se derulează.
 */
object PanelCap {
    @JvmStatic fun height(available: Int, minWave: Int): Int {
        if (available <= 0) {
            return 0
        }
        val keep: Int = Math.max(Math.max(0, minWave), available / 4)
        val half: Int = available / 2
        return Math.max(half, available - keep)
    }
}
