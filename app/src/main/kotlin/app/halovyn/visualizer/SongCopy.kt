package app.halovyn.visualizer

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

// Copiile locale ale pieselor (unele telefoane redau mai sigur dintr-un fișier al aplicației).
// Stau în memoria cache, au o limită de spațiu și se șterg cele folosite cel mai demult.
object SongCopy {
    private val LOCK = Any()
    private val SEQ = java.util.concurrent.atomic.AtomicLong(0L)
    private var oldGone: Boolean = false

    // `stale` spune dacă piesa nu mai e cea cerută (utilizatorul a sărit la alta): atunci copierea
    // se oprește imediat cu SongPump.Stale, ca piesa aleasă să nu aștepte după copii inutile.
    @JvmStatic fun ensure(context: Context, uri: Uri?, name: String, stale: () -> Boolean = { false }): File {
        if (uri == null) {
            throw IOException("empty")
        }
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
            var direct: File = File(uri.getPath())
            if (direct.isFile() && (direct.length()).toLong() > 0L) {
                return direct
            }
        }
        val base: File = context.getCacheDir() ?: throw IOException("cache")
        var dir: File = File(base, "songs")
        var out: File = File(dir, SongName.file(uri.toString()) + SongName.ext(name))
        // Lacătul ține doar operațiile scurte pe director (curățare, verificare, redenumire), nu și
        // aflarea mărimii, deschiderea sursei sau copierea. Acestea pot dura zeci de secunde (Google Drive
        // descarcă tot fișierul, card SD sau stick USB lent, furnizor care nu răspunde). Înainte, cât o piesă
        // sărită încă se deschidea sau se copia, piesa aleasă după ea (chiar una de pe telefon, deja copiată)
        // aștepta după lacăt și rămânea „se încarcă”.
        synchronized(LOCK) {
            if (stale()) {
                throw SongPump.Stale()
            }
            dropOld(context)
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw IOException("dir")
            }
            if (hit(out)) {
                return out
            }
            trim(dir, out.getName())
        }
        if (stale()) {
            throw SongPump.Stale()
        }
        if (!SongTrim.roomFor(dir.getUsableSpace(), sizeOf(context, uri))) {
            // Telefon aproape plin: piesa se redă direct din sursă, fără copie.
            throw IOException("space")
        }
        if (stale()) {
            throw SongPump.Stale()
        }
        var part: File = File(dir, SongTrim.partName(out.getName(), android.os.Process.myPid(), SEQ.incrementAndGet()))
        try {
            val source: InputStream = context.getContentResolver().openInputStream(uri) ?: throw IOException("stream")
            source.use { `in` ->
                FileOutputStream(part, false).use { raw ->
                    SongPump.copy(`in`, raw, stale)
                }
            }
        } catch (failed: IOException) {
            drop(part)
            throw failed
        } catch (failed: RuntimeException) {
            // SecurityException / IllegalArgumentException de la furnizori (Drive, card SD scos).
            drop(part)
            throw IOException(failed)
        }
        synchronized(LOCK) {
            // Aceeași piesă copiată între timp de altă deschidere: o folosim pe aceea.
            if (hit(out)) {
                drop(part)
                return out
            }
            if (out.exists() && !out.delete()) {
                drop(part)
                throw IOException("replace")
            }
            if (!part.renameTo(out)) {
                drop(part)
                throw IOException("rename")
            }
            trim(dir, out.getName())
            return out
        }
    }

    // Copia există deja: marcăm folosirea, ca piesa să nu fie prima ștearsă la curățare.
    // Pe unele sisteme de fișiere (card SD, FUSE vechi) data nu se poate schimba; nu e grav.
    private fun hit(out: File): Boolean {
        if (!out.isFile() || (out.length()).toLong() <= 0L) {
            return false
        }
        if (!out.setLastModified(System.currentTimeMillis())) {
            android.util.Log.d("Halovyn", "copie fără dată nouă")
        }
        return true
    }

    // Mărimea piesei, sau -1 dacă furnizorul nu o spune. Întâi o cerem din coloana SIZE, care nu
    // deschide fișierul: openFileDescriptor face Google Drive și alți furnizori din nor să descarce
    // toată piesa doar ca să-i afle mărimea. Doar dacă furnizorul nu o spune, deschidem fișierul.
    private fun sizeOf(context: Context, uri: Uri): Long {
        try {
            context.getContentResolver().query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { row ->
                if (row.moveToFirst() && row.getColumnCount() > 0 && !row.isNull(0)) {
                    val size = row.getLong(0)
                    if (size > 0L) {
                        return size
                    }
                }
            }
        } catch (ignored: Exception) {
        }
        try {
            context.getContentResolver().openFileDescriptor(uri, "r")?.use { fd ->
                return fd.getStatSize()
            }
        } catch (ignored: Exception) {
        }
        return -1L
    }

    // Șterge resturile copierilor întrerupte și copiile vechi până când totul încape în buget.
    private fun trim(dir: File, keep: String) {
        try {
            val files: Array<File> = dir.listFiles() ?: return
            val names = arrayOfNulls<String>(files.size)
            val sizes = LongArray(files.size)
            val times = LongArray(files.size)
            var used = 0L
            for (i in files.indices) {
                names[i] = files[i].getName()
                sizes[i] = files[i].length()
                times[i] = files[i].lastModified()
                used += sizes[i]
            }
            val budget = SongTrim.budget(dir.getUsableSpace(), used)
            for (i in SongTrim.victims(names, sizes, times, keep, budget, System.currentTimeMillis())) {
                drop(files[i])
            }
        } catch (ignored: RuntimeException) {
        }
    }

    // Șterge un fișier; dacă sistemul refuză acum, rămâne pentru următoarea curățare (trim).
    private fun drop(file: File) {
        try {
            if (file.exists() && !file.delete()) {
                android.util.Log.d("Halovyn", "copie neștearsă: " + file.getName())
            }
        } catch (ignored: SecurityException) {
        }
    }

    // Versiunile vechi țineau copiile în files/songs, fără limită; le ștergem o singură dată.
    private fun dropOld(context: Context) {
        if (oldGone) {
            return
        }
        oldGone = true
        try {
            val old = File(context.getFilesDir(), "songs")
            old.listFiles()?.forEach { it.delete() }
            old.delete()
        } catch (ignored: RuntimeException) {
        }
    }
}
