package app.halovyn.visualizer

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Prinde orice cădere a aplicației, scrie eroarea în crash.txt și deschide
 * CrashActivity într-un proces separat, ca omul să poată copia raportul.
 */
object CrashCatch {
    const val FILE = "crash.txt"
    const val EXTRA = "report"
    const val KIND = "kind"
    const val HANG = "hang"

    @JvmStatic fun install(app: Application) {
        if (isCrashProcess()) {
            return
        }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val report = build(app, thread, error)
                android.util.Log.e("HalovynCrash", report)
                save(app, report)
                val open = Intent(app, CrashActivity::class.java)
                open.putExtra(EXTRA, report)
                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                app.startActivity(open)
            } catch (ignored: Throwable) {
                previous?.uncaughtException(thread, error)
                return@setDefaultUncaughtExceptionHandler
            }
            android.os.Process.killProcess(android.os.Process.myPid())
            System.exit(10)
        }
    }

    @JvmStatic fun build(context: Context, thread: Thread, error: Throwable): String {
        val trace = StringWriter()
        error.printStackTrace(PrintWriter(trace))
        var version = "?"
        try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            version = info.versionName + " cod " + code
        } catch (ignored: Exception) {
        }
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
        return "Halovyn " + version + "\n" +
            "Data: " + time + "\n" +
            "Telefon: " + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n" +
            "Fir: " + thread.name + "\n\n" +
            trace.toString()
    }

    @JvmStatic fun save(context: Context, report: String) {
        try {
            File(context.filesDir, FILE).writeText(report)
        } catch (ignored: Exception) {
        }
    }

    @JvmStatic fun last(context: Context): String {
        try {
            val file = File(context.filesDir, FILE)
            if (file.isFile) {
                val report = file.readText()
                // Raport adus din backup de pe alt telefon sau rămas din versiunea dinainte de
                // actualizare: nu-l arătăm aici, îl ștergem.
                if (!RestoreGuard.sameDevice(report, Build.MANUFACTURER, Build.MODEL) || !ReportAge.fresh(file.lastModified(), HangWatch.updatedAt(context))) {
                    file.delete()
                    return ""
                }
                return report
            }
        } catch (ignored: Exception) {
        }
        return ""
    }

    @JvmStatic fun clear(context: Context) {
        try {
            File(context.filesDir, FILE).delete()
        } catch (ignored: Exception) {
        }
    }

    @JvmStatic fun isCrashProcess(): Boolean {
        if (Build.VERSION.SDK_INT >= 28) {
            return Application.getProcessName().endsWith(":crash")
        }
        try {
            val name = File("/proc/self/cmdline").readText().trim { it <= ' ' || it == '\u0000' }
            return name.endsWith(":crash")
        } catch (ignored: Exception) {
            return false
        }
    }
}
