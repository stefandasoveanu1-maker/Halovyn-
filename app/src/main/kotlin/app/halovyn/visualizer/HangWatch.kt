package app.halovyn.visualizer

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Prinde blocările firului principal („Aplicația nu răspunde”), mai ales la prima pornire
 * după instalarea sau actualizarea din Google Play, unde Play Console nu arată mereu raportul.
 *
 * - Un fir de pază verifică, doar o perioadă scurtă după pornire, dacă firul principal răspunde.
 *   Dacă stă pe loc peste [STALL_MS], îi scrie stiva în hang.txt (doar local, pe telefon).
 * - Pe Android 11+ citește și motivul oficial al ultimei opriri (ANR sau cădere nativă).
 * La următoarea deschidere, raportul apare pe ecranul de eroare (Copiază / Trimite).
 */
object HangWatch {
    const val FILE = "hang.txt"
    private const val STALL_MS = 5000L
    private const val STEP_MS = 500L
    private const val PREFS = "halovyn_hang"
    private const val SEEN = "exitSeen"

    @Volatile private var until: Long = 0L
    @Volatile private var running: Boolean = false
    @Volatile private var beat: Long = 0L
    private val lock = Any()

    /** Păzește firul principal încă [seconds] secunde (prelungește paza dacă rulează deja). */
    @JvmStatic fun arm(context: Context, seconds: Int) {
        val app: Context = context.applicationContext ?: context
        val end: Long = SystemClock.uptimeMillis() + seconds * 1000L
        synchronized(lock) {
            if (end > until) {
                until = end
            }
            if (running) {
                return
            }
            running = true
        }
        try {
            val guard = Thread({ watch(app) }, "halovyn-paza")
            guard.isDaemon = true
            guard.priority = Thread.MIN_PRIORITY
            guard.start()
        } catch (ignored: Throwable) {
            synchronized(lock) {
                running = false
            }
        }
    }

    private fun watch(app: Context) {
        val main = Handler(Looper.getMainLooper())
        val ping = Runnable { beat = SystemClock.uptimeMillis() }
        var written = false
        try {
            while (true) {
                synchronized(lock) {
                    if (SystemClock.uptimeMillis() > until) {
                        running = false
                        return
                    }
                }
                val sent: Long = SystemClock.uptimeMillis()
                beat = 0L
                main.post(ping)
                Thread.sleep(STEP_MS)
                var waited: Long = SystemClock.uptimeMillis() - sent
                while (beat == 0L && waited < STALL_MS) {
                    Thread.sleep(STEP_MS)
                    waited = SystemClock.uptimeMillis() - sent
                }
                if (beat == 0L && !written) {
                    written = save(app, "Firul principal nu a răspuns " + (waited / 1000L) + " s", Looper.getMainLooper().thread)
                    // Așteptăm să-și revină, ca să notăm cât a durat blocarea.
                    while (beat == 0L && SystemClock.uptimeMillis() - sent < 60000L) {
                        Thread.sleep(STEP_MS)
                    }
                    val total: Long = SystemClock.uptimeMillis() - sent
                    append(app, if (beat == 0L) "Blocarea a durat peste 60 s." else "Și-a revenit după " + (total / 1000L) + " s.")
                }
                Thread.sleep(STEP_MS)
            }
        } catch (ignored: InterruptedException) {
        } catch (ignored: Throwable) {
        }
        synchronized(lock) {
            running = false
        }
    }

    private fun save(app: Context, what: String, thread: Thread): Boolean {
        try {
            val text = StringBuilder()
            text.append(head(app)).append(what).append("\n\n")
            for (frame in thread.stackTrace) {
                text.append("    at ").append(frame.toString()).append('\n')
            }
            File(app.filesDir, FILE).writeText(text.toString())
            return true
        } catch (ignored: Throwable) {
            return false
        }
    }

    private fun append(app: Context, line: String) {
        try {
            File(app.filesDir, FILE).appendText("\n" + line + "\n")
        } catch (ignored: Throwable) {
        }
    }

    private fun head(app: Context): String {
        var version = "?"
        try {
            val info = app.packageManager.getPackageInfo(app.packageName, 0)
            @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            version = info.versionName + " cod " + code
        } catch (ignored: Exception) {
        }
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
        return "Halovyn " + version + "\n" +
            "Data: " + time + "\n" +
            "Telefon: " + Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + "), Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
    }

    /**
     * Raportul rămas de la o blocare anterioară (sau gol). Rulează pe un fir din fundal:
     * citește fișiere și, pe Android 11+, motivele opririlor din sistem.
     */
    @JvmStatic fun pending(context: Context): String {
        val app: Context = context.applicationContext ?: context
        var report = ""
        try {
            val file = File(app.filesDir, FILE)
            if (file.isFile) {
                report = file.readText()
                // Raport adus din backup de pe alt telefon sau rămas din versiunea dinainte de
                // actualizare: nu-l arătăm aici, îl ștergem.
                if (!RestoreGuard.sameDevice(report, Build.MANUFACTURER, Build.MODEL) || !ReportAge.fresh(file.lastModified(), updatedAt(app))) {
                    file.delete()
                    report = ""
                }
            }
        } catch (ignored: Throwable) {
        }
        if (report.isEmpty() && Build.VERSION.SDK_INT >= 30) {
            report = lastExit(app)
        }
        return report
    }

    /** Ora instalării sau a ultimei actualizări a aplicației (0 dacă sistemul nu o dă). */
    @JvmStatic fun updatedAt(context: Context): Long {
        try {
            return context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        } catch (ignored: Throwable) {
            return 0L
        }
    }

    @JvmStatic fun clear(context: Context) {
        try {
            File(context.filesDir, FILE).delete()
        } catch (ignored: Throwable) {
        }
    }

    private fun lastExit(app: Context): String {
        if (Build.VERSION.SDK_INT < 30) {
            return ""
        }
        try {
            val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return ""
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val seen: Long = prefs.getLong(SEEN, 0L)
            val exits = manager.getHistoricalProcessExitReasons(app.packageName, 0, 8)
            val installed: Long = updatedAt(app)
            var newest: Long = seen
            var found = ""
            for (exit in exits) {
                if (exit.timestamp <= seen) {
                    continue
                }
                if (exit.timestamp > newest) {
                    newest = exit.timestamp
                }
                val reason: Int = exit.reason
                // Opririle versiunii dinainte de actualizare nu se mai arată ca fiind ale celei noi.
                if (found.isEmpty() && ReportAge.fresh(exit.timestamp, installed) && (reason == android.app.ApplicationExitInfo.REASON_ANR || reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE)) {
                    val kind = if (reason == android.app.ApplicationExitInfo.REASON_ANR) "Aplicația nu a răspuns (ANR)" else "Cădere în codul nativ"
                    val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date(exit.timestamp))
                    found = head(app) + kind + " la " + time + "\n" + (exit.description ?: "") + "\n\n" + trace(exit)
                }
            }
            if (newest > seen) {
                prefs.edit().putLong(SEEN, newest).apply()
            }
            return found
        } catch (ignored: Throwable) {
            return ""
        }
    }

    // Din raportul de ANR păstrăm firul principal și începutul celorlalte, ca textul să încapă în ecran și în mesaj.
    private fun trace(exit: android.app.ApplicationExitInfo): String {
        if (Build.VERSION.SDK_INT < 30) {
            return ""
        }
        try {
            val stream = exit.traceInputStream ?: return ""
            val out = StringBuilder()
            stream.bufferedReader().use { reader ->
                var lines = 0
                var inMain = false
                var mainDone = false
                while (lines < 4000) {
                    val line = reader.readLine() ?: break
                    lines++
                    if (line.startsWith("\"main\"")) {
                        inMain = true
                    }
                    if (inMain && !mainDone) {
                        out.append(line).append('\n')
                        if (line.isEmpty()) {
                            mainDone = true
                        }
                    } else if (out.length < 400 && lines < 40) {
                        out.append(line).append('\n')
                    }
                    if (out.length > 12000) {
                        break
                    }
                }
            }
            return out.toString()
        } catch (ignored: Throwable) {
            return ""
        }
    }
}
