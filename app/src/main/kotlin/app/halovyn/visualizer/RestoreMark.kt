package app.halovyn.visualizer

import android.content.Context
import java.io.File

/**
 * „Datele vin dintr-o restaurare din backup?” se decide o singură dată pe proces, la începutul lui
 * HalovynApp.onCreate, înainte ca ceva să scrie în halovyn.xml. Înainte, serviciul de redare decidea
 * abia după primul cadru, când pe Android 13+ sincronizarea limbii (MainActivity.tongueSync) scrisese
 * deja halovyn.xml: restaurarea nu mai era recunoscută, iar lista celuilalt telefon (cu adrese MediaStore
 * care aici arată spre alte piese sau spre nimic) și jurnalul lui de erori rămâneau pentru totdeauna.
 *
 * Pe firul principal se fac doar câteva verificări de existență (fără citiri de fișiere). Dacă e o
 * restaurare, marcajul „în curs” (halovyn.restore) se scrie pe un fir de fundal: dacă procesul e oprit
 * înainte ca lista să fie filtrată, la pornirea următoare restaurarea e recunoscută din nou. Marcajul
 * final (halovyn.local) se scrie abia după filtrare (done). Ambele stau în noBackupFilesDir, deci nu
 * ajung niciodată în backup.
 */
object RestoreMark {
    private const val LOCAL: String = "halovyn.local"
    private const val PENDING: String = "halovyn.restore"

    @Volatile private var decided: Boolean? = null
    // halovyn.xml lipsea la pornirea procesului (instalare nouă, restaurare din backup sau date șterse).
    // PrefCopy readuce atunci setările din copia inclusă în backup, dacă există.
    @Volatile private var prefsGone: Boolean = false
    // done() a rulat: marcajul „în curs” scris întârziat (fir lent pe telefoane cu 1 GB RAM) nu mai are voie
    // să apară după el, altfel la pornirea următoare lista locală ar fi filtrată din nou ca o restaurare.
    private var finished: Boolean = false

    @JvmStatic fun look(context: Context) {
        if (decided != null) {
            return
        }
        synchronized(this) {
            if (decided != null) {
                return
            }
            var restored: Boolean = false
            try {
                val prefsDir: File = File(context.getApplicationInfo().dataDir, "shared_prefs")
                // SharedPreferences redenumește halovyn.xml în halovyn.xml.bak înainte de fiecare
                // scriere; dacă procesul a fost oprit chiar atunci (memorie puțină, oprirea din fundal
                // la Xiaomi, Samsung, OPPO, vivo, Tecno), pe disc rămâne doar .bak, readus la prima
                // citire. Setările există, deci lista e a acestui telefon și nu se filtrează.
                val prefsSaved: Boolean = File(prefsDir, "halovyn.xml").isFile() || File(prefsDir, "halovyn.xml.bak").isFile()
                prefsGone = !prefsSaved
                val safe: File = context.getNoBackupFilesDir()
                if (File(safe, PENDING).isFile()) {
                    restored = true
                } else if (!File(safe, LOCAL).isFile()) {
                    val queue: File = File(context.getFilesDir(), "queue.json")
                    restored = RestoreGuard.fromBackup(false, queue.isFile(), prefsSaved)
                }
            } catch (ignored: Throwable) {
            }
            decided = restored
            if (restored) {
                notePending(context)
            }
        }
    }

    /** halovyn.xml lipsea la pornirea procesului (decis în look(), înainte de orice scriere). */
    @JvmStatic fun prefsWereMissing(): Boolean {
        return prefsGone
    }

    // Folosit de serviciul de redare (pe firul de salvare). Dacă look() n-a rulat (alt proces), decide acum.
    @JvmStatic fun fromBackup(context: Context): Boolean {
        look(context)
        return decided == true
    }

    // Lista a fost filtrată (sau nu era restaurare): marcajul local se scrie, cel „în curs” dispare.
    @JvmStatic fun done(context: Context) {
        synchronized(this) {
            finished = true
            try {
                val safe: File = context.getNoBackupFilesDir()
                java.io.FileOutputStream(File(safe, LOCAL), false).use { out ->
                    out.write(1)
                }
                File(safe, PENDING).delete()
            } catch (ignored: Throwable) {
            }
        }
    }

    private fun notePending(context: Context) {
        val app: Context = context.getApplicationContext() ?: context
        try {
            val write: Thread = Thread({
                synchronized(RestoreMark) {
                    if (!finished) {
                        try {
                            java.io.FileOutputStream(File(app.getNoBackupFilesDir(), PENDING), false).use { out ->
                                out.write(1)
                            }
                        } catch (ignored: Throwable) {
                        }
                    }
                }
            }, "halovyn-restaurare")
            write.isDaemon = true
            write.start()
        } catch (ignored: Throwable) {
            // Fără fir nou (memorie puțină): decizia rămâne valabilă în procesul acesta.
        }
    }
}
