package app.halovyn.visualizer

/**
 * Comenzile de redare care sosesc înainte ca serviciul să fi citit lista salvată.
 *
 * Când sistemul închide procesul cât muzica e pe pauză (des pe Xiaomi/HyperOS, Tecno/Infinix/itel,
 * Android Go), notificarea media și cardul din centrul de control rămân pe ecran. Apăsarea pe
 * „Redă”, „Următoarea” sau „Anterioara” (din notificare, din fereastra mică PiP sau de la căștile
 * Bluetooth) repornește serviciul, dar lista se citește în fundal, iar până atunci e goală: comanda
 * se pierdea și nu pornea nimic. Aici păstrăm ultima comandă și o aplicăm după citirea listei.
 */
object RestoreAsk {
    const val NONE: Int = 0
    const val PLAY: Int = 1
    const val NEXT: Int = 2
    const val PREV: Int = 3
    const val PAUSE: Int = 4

    /** Ce rămâne de făcut după citirea listei, când peste comanda [pending] mai sosește [asked]. */
    @JvmStatic fun merge(pending: Int, asked: Int): Int {
        return when (asked) {
            // Pauza anulează tot ce era cerut: după citire nu pornește nimic.
            PAUSE -> NONE
            // „Redă” apăsat de două ori (notificarea veche nu se schimbă) rămâne „Redă”, nu se anulează;
            // după „Următoarea”/„Anterioara” muzica pornește oricum, deci saltul cerut rămâne.
            PLAY -> if (pending == NEXT || pending == PREV) pending else PLAY
            NEXT, PREV -> asked
            else -> pending
        }
    }

    /** Piesa de pornit după citire pentru „Redă”: cea salvată sau, dacă nu era aleasă niciuna, prima. */
    @JvmStatic fun playAt(index: Int, count: Int): Int {
        if (count <= 0) {
            return -1
        }
        return if (index in 0 until count) index else 0
    }
}
