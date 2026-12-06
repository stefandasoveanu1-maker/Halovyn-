package app.halovyn.visualizer

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

// Copierea unei piese în memoria cache, care se oprește imediat dacă piesa nu mai e cea cerută
// (utilizatorul a sărit deja la alta). Fără oprire, la sărituri rapide prin piese din Google Drive
// sau de pe cardul SD fiecare piesă sărită era copiată întreagă, iar piesa aleasă aștepta după ele.
object SongPump {
    const val CHUNK: Int = 65536

    class Stale : IOException("stale")

    // Întoarce câți octeți s-au copiat; aruncă Stale dacă `stale` spune că nu mai e nevoie de copie
    // și IOException dacă sursa e goală.
    @JvmStatic fun copy(source: InputStream, target: OutputStream, stale: () -> Boolean): Long {
        val buf = ByteArray(CHUNK)
        var total = 0L
        while (true) {
            if (stale()) {
                throw Stale()
            }
            val n = source.read(buf)
            if (n < 0) {
                break
            }
            if (n > 0) {
                target.write(buf, 0, n)
                total += n.toLong()
            }
        }
        if (total <= 0L) {
            throw IOException("empty")
        }
        return total
    }
}
