package app.halovyn.visualizer

/**
 * Decide când starea sesiunii media (PlaybackState) trebuie trimisă din nou sistemului.
 *
 * Interfața de sistem (cardul media din HyperOS/MIUI, One UI, ColorOS, ecranul de blocare),
 * căștile Bluetooth (AVRCP) și ceasurile calculează singure poziția din ultima stare trimisă:
 * poziție + (acum − ora trimiterii) × viteză. De aceea nu trebuie retrimisă la fiecare tic al redării,
 * ci doar când se schimbă starea (redare, pauză, încărcare), acțiunile sau viteza, ori când poziția
 * reală se depărtează de cea calculată de sistem (derulare, piesă nouă, sacadare a decodorului).
 */
object SessionPace {
    /** Cât se poate depărta poziția reală de cea calculată de sistem până o trimitem din nou (ms). */
    const val DRIFT_MS: Long = 1500L

    /**
     * @param sentAt ora (elapsedRealtime) ultimei trimiteri, sau un număr negativ dacă nu s-a trimis încă.
     * @param playing dacă ultima stare trimisă avansa poziția (redare cu viteză > 0).
     */
    @JvmStatic fun resend(
        state: Int,
        actions: Long,
        speed: Float,
        pos: Long,
        now: Long,
        sentState: Int,
        sentActions: Long,
        sentSpeed: Float,
        sentPos: Long,
        sentAt: Long,
        playing: Boolean,
    ): Boolean {
        if (sentAt < 0L || now < sentAt) {
            return true
        }
        if (state != sentState || actions != sentActions || speed != sentSpeed) {
            return true
        }
        return Math.abs(pos - expected(sentPos, sentAt, sentSpeed, now, playing)) > DRIFT_MS
    }

    /** Poziția pe care o arată sistemul acum, calculată din ultima stare trimisă. */
    @JvmStatic fun expected(sentPos: Long, sentAt: Long, sentSpeed: Float, now: Long, playing: Boolean): Long {
        if (!playing || sentSpeed <= 0f || now <= sentAt) {
            return sentPos
        }
        return sentPos + ((now - sentAt).toDouble() * sentSpeed.toDouble()).toLong()
    }
}
