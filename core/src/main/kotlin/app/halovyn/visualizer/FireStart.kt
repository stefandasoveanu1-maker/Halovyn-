package app.halovyn.visualizer

/**
 * Pornirea protejată a unui fir de fundal.
 *
 * Thread.start() poate arunca OutOfMemoryError („pthread_create failed: Try again”) când procesul nu
 * mai are memorie pentru stiva unui fir nou: pe telefoanele doar pe 32 de biți, cu 1-2 GB RAM sau
 * Android Go, mai ales după ore de redare, cu multe aplicații deschise. Eroarea nu e o Exception,
 * iar pe firul principal închidea aplicația. Aici o prindem și întoarcem false, ca apelantul să
 * meargă mai departe pe o cale fără fir nou (piesa trece la eroare, lista rămâne neschimbată etc.).
 */
object FireStart {
    /** true dacă firul a pornit; false dacă sistemul a refuzat să-l pornească. */
    fun go(thread: Thread): Boolean {
        return try {
            thread.isDaemon = true
            thread.start()
            true
        } catch (failed: Throwable) {
            false
        }
    }

    /** Creează și pornește un fir de fundal; null dacă sistemul nu l-a putut crea sau porni. */
    fun spawn(name: String, body: Runnable): Thread? {
        return try {
            val thread = Thread(body, name)
            if (go(thread)) thread else null
        } catch (failed: Throwable) {
            null
        }
    }
}
