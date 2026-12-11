package app.halovyn.visualizer

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Ecranul care arată eroarea după o cădere. Rulează în procesul :crash. */
class CrashActivity : Activity() {
    // Aceeași limbă ca în restul aplicației (cea aleasă sau, până la alegere, a telefonului).
    override fun attachBaseContext(newBase: Context) {
        try {
            val code = Langs.current(newBase.getSharedPreferences("halovyn", Context.MODE_PRIVATE).getString("lang", ""))
            val config = android.content.res.Configuration(newBase.resources.configuration)
            config.setLocale(java.util.Locale.forLanguageTag(code))
            super.attachBaseContext(newBase.createConfigurationContext(config))
        } catch (ignored: Throwable) {
            super.attachBaseContext(newBase)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        var report: String = intent?.getStringExtra(CrashCatch.EXTRA) ?: ""
        val hang: Boolean = CrashCatch.HANG == intent?.getStringExtra(CrashCatch.KIND)
        if (report.isEmpty()) {
            report = CrashCatch.last(this)
        }
        CrashCatch.clear(this)
        HangWatch.clear(this)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(pad, pad * 2, pad, pad)
        column.setBackgroundColor(0xFF07070B.toInt())

        val head = TextView(this)
        head.setText(if (hang) R.string.hang_title else R.string.crash_title)
        head.textSize = 20f
        head.setTextColor(0xFFF4F4F5.toInt())
        column.addView(head)

        val hint = TextView(this)
        hint.setText(if (hang) R.string.hang_body else R.string.crash_body)
        hint.setTextColor(0xFFB4B4BB.toInt())
        hint.setPadding(0, pad / 2, 0, pad / 2)
        column.addView(hint)

        val text = TextView(this)
        text.text = report
        text.typeface = Typeface.MONOSPACE
        text.textSize = 11f
        text.setTextColor(0xFFE4E4E7.toInt())
        text.setTextIsSelectable(true)
        val scroll = ScrollView(this)
        scroll.addView(text)
        column.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Trei butoane pe un rând încap doar pe un ecran destul de lat pentru mărimea fontului aleasă:
        // pe telefoanele înguste (320–360 dp) sau cu fonturi mari (până la 200% pe Android 14+, Samsung,
        // Xiaomi), „Repornește” și „Trimite” se rupeau în mijlocul cuvântului. Atunci stau unul sub altul.
        val config = resources.configuration
        val wide: Boolean = config.screenWidthDp >= (360f * Math.max(1f, config.fontScale)).toInt()
        val row = LinearLayout(this)
        row.orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        val copy = Button(this)
        copy.setText(R.string.crash_copy)
        copy.setOnClickListener {
            // Samsung cu Android 9/10, profilurile de lucru (SecurityException) și rapoartele foarte mari
            // (peste limita binder) aruncă aici. Procesul :crash nu are CrashCatch, deci o excepție
            // neprinsă ar închide chiar ecranul care arată raportul.
            try {
                val clips = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (clips != null) {
                    clips.setPrimaryClip(ClipData.newPlainText("Halovyn", report))
                    Toast.makeText(this, R.string.crash_copied, Toast.LENGTH_SHORT).show()
                }
            } catch (ignored: RuntimeException) {
            }
        }
        val share = Button(this)
        share.setText(R.string.crash_share)
        share.setOnClickListener {
            val send = Intent(Intent.ACTION_SEND)
            send.type = "text/plain"
            send.putExtra(Intent.EXTRA_SUBJECT, "Halovyn")
            send.putExtra(Intent.EXTRA_TEXT, report)
            try {
                startActivity(Intent.createChooser(send, getString(R.string.crash_share)))
            } catch (ignored: RuntimeException) {
            }
        }
        val again = Button(this)
        again.setText(R.string.crash_restart)
        again.setOnClickListener {
            val open = Intent(this, MainActivity::class.java)
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            startActivity(open)
            finish()
            android.os.Process.killProcess(android.os.Process.myPid())
        }
        val weight = if (wide) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        row.addView(copy, weight)
        row.addView(share, LinearLayout.LayoutParams(weight))
        row.addView(again, LinearLayout.LayoutParams(weight))
        column.addView(row)
        setContentView(column)
        fitBars(column, pad)
    }
    // Pe Android 15+ (targetSdk 35+) fereastra stă mereu sub bara de stare și sub bara de navigare.
    // Fără asta, decupajul camerei acoperea titlul, iar bara cu 3 butoane acoperea Copiază / Trimite /
    // Repornește. Aceeași regulă ca pe ecranul principal (BarPad): pe Android 7–14 sistemul pune deja
    // conținutul între bare, deci nu se adaugă spațiu gol; în peisaj se ține cont de bara de pe lateral.
    private fun fitBars(column: LinearLayout, pad: Int) {
        try {
            ViewCompat.setOnApplyWindowInsetsListener(column) { view, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                val navId: Int = resources.getIdentifier("navigation_bar_height", "dimen", "android")
                val nav: Int = if (navId > 0) resources.getDimensionPixelSize(navId) else pad * 3
                val split: Boolean = isInMultiWindowMode
                val bottom: Int = BarPad.bottom(Build.VERSION.SDK_INT, bars.bottom, bars.left, bars.right, nav, split)
                view.setPadding(pad + Math.max(0, bars.left), pad * 2 + Math.max(0, bars.top), pad + Math.max(0, bars.right), pad + bottom)
                insets
            }
            ViewCompat.requestApplyInsets(column)
        } catch (ignored: RuntimeException) {
            // Un ROM care aruncă din insets nu trebuie să închidă chiar ecranul care arată eroarea.
        }
    }
}
