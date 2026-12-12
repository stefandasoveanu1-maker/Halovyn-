package app.halovyn.visualizer

import java.text.NumberFormat
import java.util.Locale

/**
 * Treptele vitezei de redare din Setări: de la 0,5× la 2× din 0,05 în 0,05 (31 de trepte).
 * Înainte erau doar 0,75×, 1×, 1,25× și 1,5×, iar eticheta folosea punctul („1.25×”) în orice limbă.
 * ExoPlayer și MediaPlayer păstrează tonul la orice viteză, deci vocea nu se subțiază și nu se îngroașă.
 */
object SpeedSteps {
    private const val LOW: Int = 50
    private const val HIGH: Int = 200
    private const val STEP: Int = 5

    /** Toate treptele, crescător; 1× e mereu printre ele. */
    @JvmStatic fun all(): FloatArray {
        val count = (HIGH - LOW) / STEP + 1
        val out = FloatArray(count)
        for (i in 0 until count) {
            out[i] = (LOW + i * STEP) / 100f
        }
        return out
    }

    /**
     * Viteza folosită la redare. O valoare stricată în setări (0, negativă, NaN, infinită — fișier
     * de setări deteriorat sau restaurat) ar face ExoPlayer să arunce IllegalArgumentException;
     * devine 1×. Restul se ține între 0,5× și 2×.
     */
    @JvmStatic fun safe(value: Float): Float {
        if (value.isNaN() || value.isInfinite() || value <= 0f) {
            return 1f
        }
        return Math.max(LOW / 100f, Math.min(HIGH / 100f, value))
    }

    /** Treapta cea mai apropiată de viteza salvată (și pentru valorile vechi sau ciudate). */
    @JvmStatic fun nearest(steps: FloatArray, value: Float): Int {
        if (steps.isEmpty()) {
            return 0
        }
        val want = safe(value)
        var best = 0
        var gap = Float.MAX_VALUE
        for (i in steps.indices) {
            val now = Math.abs(steps[i] - want)
            if (now < gap) {
                gap = now
                best = i
            }
        }
        return best
    }

    /**
     * Treapta după o apăsare pe „−” (step = -1) sau „+” (step = 1), ținută între prima și ultima
     * treaptă. O poziție necunoscută (lista încă fără selecție) pleacă de la viteza salvată.
     */
    @JvmStatic fun nudge(steps: FloatArray, index: Int, saved: Float, step: Int): Int {
        if (steps.isEmpty()) {
            return 0
        }
        val from = if (index < 0 || index >= steps.size) nearest(steps, saved) else index
        return Math.max(0, Math.min(steps.size - 1, from + step))
    }

    /** Vitezele prin care trece butonul de pe ecranul principal, la fiecare atingere. */
    private val QUICK: FloatArray = floatArrayOf(0.75f, 1f, 1.25f, 1.5f, 2f)

    /**
     * Viteza următoare a butonului de pe ecranul principal: prima din 0,75× / 1× / 1,25× / 1,5× / 2×
     * mai mare decât viteza de acum, iar după 2× revine la 0,75×. O viteză aleasă în Setări între
     * trepte (de exemplu 1,1×) trece la următoarea treaptă (1,25×); una stricată pleacă de la 1×.
     */
    @JvmStatic fun cycle(value: Float): Float {
        val now = safe(value)
        for (quick in QUICK) {
            if (quick > now + 0.001f) {
                return quick
            }
        }
        return QUICK[0]
    }

    /** Eticheta treptei în limba aleasă: „1×”, „1,5×”, „0,95×” (cu virgulă sau punct, după limbă). */
    @JvmStatic fun label(value: Float, locale: Locale?): String {
        val format: NumberFormat = try {
            NumberFormat.getNumberInstance(locale ?: Locale.ROOT)
        } catch (ignored: RuntimeException) {
            NumberFormat.getNumberInstance(Locale.ROOT)
        }
        format.minimumFractionDigits = 0
        format.maximumFractionDigits = 2
        format.isGroupingUsed = false
        return format.format(safe(value).toDouble()) + "×"
    }
}
