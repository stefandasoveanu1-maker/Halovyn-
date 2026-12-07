package app.halovyn.visualizer

/**
 * Drumul spre setările de baterie ale telefonului pentru Halovyn („Lasă muzica să meargă în fundal”).
 *
 * Pe multe telefoane (Xiaomi/Redmi/POCO cu HyperOS/MIUI, Tecno/Infinix/itel, OPPO/realme, vivo,
 * Huawei/Honor, Samsung cu „Aplicații în repaus”) sistemul poate opri redarea din fundal, cu ecranul
 * stins, chiar dacă serviciul e în prim-plan. Aplicația nu cere permisiunea sensibilă
 * REQUEST_IGNORE_BATTERY_OPTIMIZATIONS: doar deschide pagina potrivită, iar omul alege singur.
 *
 * Ordinea paginilor încercate (o pagină lipsă sau ascunsă de ROM trece la următoarea):
 * - Android 12+: pagina aplicației (are „Baterie” → „Fără restricții”), apoi lista de optimizare.
 * - Android 7.0–11, încă optimizată: lista „Optimizarea bateriei”, apoi pagina aplicației.
 * - Deja scoasă din optimizare: pagina aplicației (pe Xiaomi și alții are „Pornire automată”
 *   și economisirea proprie a producătorului).
 * La urmă, mereu Setările generale.
 */
object BatteryRoom {
    const val DETAILS = 0
    const val OPTIMIZE = 1
    const val SETTINGS = 2

    @JvmStatic fun order(sdk: Int, ignoring: Boolean): IntArray {
        if (ignoring) {
            return intArrayOf(DETAILS, SETTINGS)
        }
        if (sdk >= 31) {
            return intArrayOf(DETAILS, OPTIMIZE, SETTINGS)
        }
        return intArrayOf(OPTIMIZE, DETAILS, SETTINGS)
    }
}
