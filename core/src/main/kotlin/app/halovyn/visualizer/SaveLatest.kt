package app.halovyn.visualizer

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

// Păstrează doar ultima versiune care trebuie scrisă pe disc. Firul principal doar o predă,
// iar firul de scriere o ia; versiunile intermediare (ex. salturi rapide între piese) se sar.
class SaveLatest<T : Any> {
    private val pending = AtomicReference<T?>(null)
    private val queued = AtomicBoolean(false)

    // Întoarce true când apelantul trebuie să programeze o scriere (nu e deja una în așteptare).
    fun offer(value: T): Boolean {
        pending.set(value)
        return queued.compareAndSet(false, true)
    }

    // Ia ultima versiune și permite programarea unei scrieri noi; null dacă nu e nimic de scris.
    fun take(): T? {
        queued.set(false)
        return pending.getAndSet(null)
    }

    // Scrierea programată n-a mai putut porni (firul de scriere refuzat de sistem la memorie puțină):
    // următoarea predare o programează din nou, iar ultima versiune rămâne de scris.
    fun unqueue() {
        queued.set(false)
    }

    fun waiting(): Boolean {
        return pending.get() != null
    }
}
