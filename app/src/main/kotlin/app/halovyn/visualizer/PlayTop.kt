package app.halovyn.visualizer

import android.content.Context
import java.io.File

/**
 * Fișierul statisticilor de ascultare (files/plays-top.txt, vezi PlayTally). Toate funcțiile citesc
 * sau scriu discul, deci se cheamă DOAR pe fire de fundal (firul saveWork al serviciului sau un fir
 * al ecranului), niciodată pe firul principal. Serviciul și ecranul trăiesc în același proces, iar
 * încuietoarea comună împiedică o numărare și o golire să se calce una pe alta.
 * Fișierul e mic (cel mult PlayTally.CAP rânduri) și se scrie prin .tmp + redenumire, ca o oprire
 * bruscă (baterie descărcată, oprirea forțată a producătorului) să lase lista veche sau cea nouă.
 */
object PlayTop {
    private val lock = Any()

    private fun file(context: Context): File {
        return File(context.getFilesDir(), PlayTally.FILE)
    }

    private fun load(context: Context): ArrayList<PlayTally.Entry> {
        try {
            val f = file(context)
            if (!f.isFile() || f.length() <= 0L || f.length() > PlayTally.MAX_BYTES) {
                return ArrayList()
            }
            return PlayTally.parse(String(f.readBytes(), java.nio.charset.StandardCharsets.UTF_8))
        } catch (ignored: Exception) {
            return ArrayList()
        } catch (ignored: OutOfMemoryError) {
            return ArrayList()
        }
    }

    /** O piesă a pornit (sau s-a terminat, după setarea „numără la capăt”): numărul ei crește. */
    fun count(context: Context, key: String?, name: String?) {
        synchronized(lock) {
            save(context, PlayTally.bump(load(context), key, name))
        }
    }

    /** Secundele ascultate de fapt din piesa [key] (strânse de serviciu în memorie) se adaugă în fișier. */
    fun listen(context: Context, key: String?, name: String?, seconds: Int) {
        if (seconds <= 0) {
            return
        }
        synchronized(lock) {
            save(context, PlayTally.addSeconds(load(context), key, name, seconds))
        }
    }

    // Se cheamă doar sub încuietoare.
    private fun save(context: Context, next: List<PlayTally.Entry>) {
        if (next.isEmpty()) {
            return
        }
        run {
            val f = file(context)
            val tmp = File(f.getPath() + ".tmp")
            try {
                val raw = PlayTally.write(next).toByteArray(java.nio.charset.StandardCharsets.UTF_8)
                java.io.FileOutputStream(tmp, false).use { out ->
                    out.write(raw)
                    try {
                        out.getFD().sync()
                    } catch (ignored: Exception) {
                    }
                }
                if (!tmp.renameTo(f)) {
                    java.io.FileOutputStream(f, false).use { out -> out.write(raw) }
                    tmp.delete()
                }
            } catch (ignored: Exception) {
                tmp.delete()
            } catch (ignored: OutOfMemoryError) {
                tmp.delete()
            }
        }
    }

    fun top(context: Context, n: Int): List<PlayTally.Entry> {
        synchronized(lock) {
            return PlayTally.top(load(context), n)
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            try {
                file(context).delete()
                File(file(context).getPath() + ".tmp").delete()
            } catch (ignored: Exception) {
            }
        }
    }
}
